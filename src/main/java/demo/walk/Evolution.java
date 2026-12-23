package demo.walk;

import java.util.Comparator;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.IntStream;

import ai.beestream.jitnn.Tensor;
import ai.beestream.jitnn.nn.optim.Adam;
import uk.ac.manchester.tornado.api.GridScheduler;
import uk.ac.manchester.tornado.api.KernelContext;
import uk.ac.manchester.tornado.api.TaskGraph;
import uk.ac.manchester.tornado.api.TornadoExecutionPlan;
import uk.ac.manchester.tornado.api.WorkerGrid1D;
import uk.ac.manchester.tornado.api.enums.DataTransferMode;
import uk.ac.manchester.tornado.api.exceptions.TornadoExecutionPlanException;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;

/** Learns by trying: 2,048 creatures with slightly different brains live at once, and the brain moves towards those that came far. */
final class Evolution implements AutoCloseable {

    static final int CREATURES = 2048;
    static final int PAIRS = CREATURES / 2;
    static final int SECONDS = 6; // of a life
    private static final float SPREAD = 0.08f;
    private static final float RATE = 0.03f;

    final Body body;
    private final int weights;
    private final IntArray shape = new IntArray(6);
    private final FloatArray world = new FloatArray(3);
    private final FloatArray brain;
    private final FloatArray change;
    private final FloatArray distance = new FloatArray(CREATURES);
    private final TornadoExecutionPlan plan;
    private final Tensor learned;
    private final Adam optimizer;
    private final SplittableRandom random = new SplittableRandom(1);
    private int generation;

    Evolution(Body body, float gravity, float hills) {
        this.body = body;
        weights = body.weights();
        brain = new FloatArray(weights);
        change = new FloatArray(weights * PAIRS);
        var state = new FloatArray(4 * body.points * CREATURES);
        var nerves = new FloatArray((body.muscles + 1 + Life.NEURONS) * CREATURES);
        shape(shape, body, CREATURES, PAIRS);
        world(gravity, hills);
        learned = Tensor.parameter(Tensor.of(new float[weights], weights, 1));
        optimizer = new Adam(List.of(learned), RATE);

        var graph = new TaskGraph("walk")
                .transferToDevice(DataTransferMode.FIRST_EXECUTION, shape, body.start, body.ends, body.lengths, state, nerves)
                .transferToDevice(DataTransferMode.EVERY_EXECUTION, world, brain, change)
                .task("live", Life::live, new KernelContext(), shape, world, body.start, body.ends, body.lengths, brain, change, state, nerves, distance)
                .transferToHost(DataTransferMode.EVERY_EXECUTION, distance);
        var grid = new WorkerGrid1D(CREATURES);
        grid.setLocalWork(64, 1, 1);
        plan = new TornadoExecutionPlan(graph.snapshot()).withGridScheduler(new GridScheduler("walk.live", grid));
    }

    static void shape(IntArray shape, Body body, int creatures, int brains) {
        shape.set(Life.POINTS, body.points);
        shape.set(Life.SPRINGS, body.springs);
        shape.set(Life.MUSCLES, body.muscles);
        shape.set(Life.CREATURES, creatures);
        shape.set(Life.BRAINS, brains);
        shape.set(Life.STEPS, SECONDS * Life.SECOND);
    }

    void world(float gravity, float hills) {
        world.set(Life.GRAVITY, gravity);
        world.set(Life.HILLS, hills);
        world.set(Life.SPREAD, SPREAD);
    }

    // tag::evolution[]
    /** One generation: change, live, compare, learn. @return how far each creature came, in metres */
    float[] next() {
        long seed = random.nextLong();
        var changes = new float[weights * PAIRS];
        IntStream.range(0, weights).parallel().forEach(w -> {
            var dice = new SplittableRandom(seed + w * 0x9E3779B97F4A7C15L);
            for (int pair = 0; pair < PAIRS; pair++) {
                float value = (float) dice.nextGaussian();
                changes[w * PAIRS + pair] = value;
                change.set(w * PAIRS + pair, value);
            }
        });
        plan.execute(); // 2,048 lives of six seconds
        float[] far = distance.toHeapArray();
        learn(changes, far);
        generation++;
        return far;
    }

    /** Every pair votes: was it the change that helped, or its opposite? Only the order counts, so that no lucky jump decides alone. */
    private void learn(float[] changes, float[] far) {
        var rank = ranks(far);
        var votes = new float[PAIRS];
        for (int pair = 0; pair < PAIRS; pair++) {
            votes[pair] = (rank[pair] - rank[pair + PAIRS]) / (PAIRS * SPREAD);
        }
        Tensor direction = Tensor.of(changes, weights, PAIRS).matmul(Tensor.of(votes, PAIRS, 1));
        learned.mul(direction).sum().neg().backward(); // the gradient is the direction
        optimizer.step();
        float[] now = learned.toFloatArray(); // now it runs on the GPU
        optimizer.zeroGrad();
        for (int w = 0; w < weights; w++) {
            brain.set(w, now[w]);
        }
    }
    // end::evolution[]

    /** From -0.5 for the last to 0.5 for the first. */
    static float[] ranks(float[] far) {
        var order = IntStream.range(0, far.length).boxed().sorted(Comparator.comparingDouble(i -> far[i])).toList();
        var rank = new float[far.length];
        for (int i = 0; i < far.length; i++) {
            rank[order.get(i)] = i / (far.length - 1f) - 0.5f;
        }
        return rank;
    }

    float[] brain() {
        return brain.toHeapArray();
    }

    int generation() {
        return generation;
    }

    @Override
    public void close() {
        try {
            plan.close();
        } catch (TornadoExecutionPlanException e) {
            throw new IllegalStateException(e);
        }
    }
}
