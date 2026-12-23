package demo.walk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.SplittableRandom;

import ai.beestream.jitnn.Backend;
import ai.beestream.jitnn.JitnnRuntime;
import org.junit.jupiter.api.Test;
import uk.ac.manchester.tornado.api.GridScheduler;
import uk.ac.manchester.tornado.api.KernelContext;
import uk.ac.manchester.tornado.api.TaskGraph;
import uk.ac.manchester.tornado.api.TornadoExecutionPlan;
import uk.ac.manchester.tornado.api.WorkerGrid1D;
import uk.ac.manchester.tornado.api.enums.DataTransferMode;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;

/** Needs a GPU, as the demo does. */
class WalkTest {

    private static final String DOG = "SSSSS/MMMMM/M...M/M...M";

    private static double mean(float[] far) {
        double sum = 0;
        for (float metres : far) {
            sum += metres / far.length;
        }
        return sum;
    }

    private static double after(Evolution evolution, int generations) {
        double mean = 0;
        for (int i = 0; i < generations; i++) {
            mean = mean(evolution.next());
        }
        return mean;
    }

    @Test
    void theDogLearnsToWalk() {
        try (var evolution = new Evolution(new Body(DOG), 10, 0)) {
            double first = after(evolution, 1);
            double later = after(evolution, 39);
            System.out.printf("dog: %.2f m in the first generation, %.2f m in number 40%n", first, later);
            assertTrue(Math.abs(first) < 0.5 && later > 2.5, first + " m, then " + later + " m");
            // what the page shows is the brain without any change, on the CPU
            var race = new Race(evolution.body, List.of(new Race.Runner(40, evolution.brain())), 10, 0);
            float start = middle(race);
            race.run(Evolution.SECONDS * Life.SECOND);
            System.out.printf("dog on the CPU: %.2f m%n", middle(race) - start);
            assertTrue(middle(race) - start > 2.5);
        }
    }

    @Test
    void hillsAndTheWormWorkToo() {
        try (var evolution = new Evolution(new Body(DOG), 10, 0.18f)) {
            double hills = after(evolution, 40);
            System.out.printf("dog in the hills: %.2f m%n", hills);
            assertTrue(hills > 1.5, hills + " m");
        }
        try (var evolution = new Evolution(new Body("MMMMMMM"), 10, 0)) {
            double worm = after(evolution, 40);
            System.out.printf("worm: %.2f m%n", worm);
            assertTrue(worm > 1.5, worm + " m");
        }
    }

    private static float middle(Race race) {
        float sum = 0;
        for (int p = 0; p < race.body.points; p++) {
            sum += race.x(0, p) / race.body.points;
        }
        return sum;
    }

    /** The same method, on both. For a quarter of a second: after that, tiny differences grow, as in every such world. */
    @Test
    void theGpuAgreesWithPlainJava() throws Exception {
        int creatures = 128;
        var body = new Body(DOG);
        var shape = new IntArray(6);
        Evolution.shape(shape, body, creatures, creatures / 2);
        shape.set(Life.STEPS, Life.SECOND / 4);
        var world = FloatArray.fromElements(10, 0.18f, 0.3f);
        var random = new SplittableRandom(3);
        var brain = new FloatArray(body.weights());
        var change = new FloatArray(body.weights() * creatures / 2);
        for (int w = 0; w < brain.getSize(); w++) {
            brain.set(w, (float) random.nextGaussian(0, 0.1));
        }
        for (int w = 0; w < change.getSize(); w++) {
            change.set(w, (float) random.nextGaussian());
        }
        var state = new FloatArray(4 * body.points * creatures);
        var nerves = new FloatArray((body.muscles + 1 + Life.NEURONS) * creatures);
        var distance = new FloatArray(creatures);
        var graph = new TaskGraph("test").transferToDevice(DataTransferMode.EVERY_EXECUTION, shape, world, body.start, body.ends, body.lengths, brain, change, state, nerves)
                .task("live", Life::live, new KernelContext(), shape, world, body.start, body.ends, body.lengths, brain, change, state, nerves, distance)
                .transferToHost(DataTransferMode.EVERY_EXECUTION, state, distance);
        var grid = new WorkerGrid1D(creatures);
        grid.setLocalWork(64, 1, 1);
        try (var plan = new TornadoExecutionPlan(graph.snapshot())) {
            plan.withGridScheduler(new GridScheduler("test.live", grid)).execute();
        }
        float[] there = state.toHeapArray();
        for (int i = 0; i < creatures; i++) {
            Life.begin(i, shape, body.start, state, nerves);
            for (int step = 0; step < shape.get(Life.STEPS); step++) {
                if (step % Life.THINK == 0) {
                    Life.think(i, step, shape, world, brain, change, state, nerves);
                }
                Life.move(i, shape, world, body.ends, body.lengths, state, nerves);
            }
        }
        double moved = 0;
        for (int p = 0; p < body.points; p++) {
            for (int i = 0; i < creatures; i++) {
                for (int k = 0; k < 2; k++) { // x and y
                    int at = (4 * p + k) * creatures + i;
                    assertEquals(state.get(at), there[at], 0.002, "point " + p + " of creature " + i);
                    moved = Math.max(moved, Math.abs(state.get(at) - body.start.get(2 * p + k)));
                }
            }
        }
        assertTrue(moved > 0.1, "nothing happened");
    }

    @Test
    void theLearningAgreesWithPlainJava() {
        double[] here = votes();
        double[] plain = JitnnRuntime.with(Backend.REFERENCE, WalkTest::votes);
        for (int w = 0; w < here.length; w++) {
            assertEquals(plain[w], here[w], 1e-4, "weight " + w);
        }
    }

    /** The brain of a small creature after one generation. */
    private static double[] votes() {
        try (var evolution = new Evolution(new Body("MM"), 10, 0)) {
            evolution.next();
            float[] brain = evolution.brain();
            return java.util.stream.IntStream.range(0, brain.length).mapToDouble(w -> brain[w]).toArray();
        }
    }

    @Test
    void bodies() {
        var body = new Body("MS/M");
        assertEquals(8, body.points);
        assertEquals(16, body.springs); // 3 x 6, less the two that are shared
        assertEquals(2, body.muscles);
        var full = new Body("MMMMMMMM/MMMMMMMM/MMMMMMMM/MMMMMMMM/MMMMMMMM");
        assertEquals(Body.MOST_POINTS, full.points);
        assertEquals(Body.MOST_SPRINGS, full.springs);
        assertThrows(IllegalArgumentException.class, () -> new Body("SSS"));
        assertThrows(IllegalArgumentException.class, () -> new Body("MMMMMMMMM"));
        assertThrows(IllegalArgumentException.class, () -> new Body("M/M/M/M/M/M"));
        assertEquals(0.75f, Evolution.ranks(new float[] {3, 1, 2})[0] + 0.25f, 1e-6f);
    }
}
