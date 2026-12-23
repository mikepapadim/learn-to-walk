package demo.walk;

import java.util.List;

import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;

/** Creatures of some generations side by side, in real time, on the CPU: the methods are those that the GPU runs. */
final class Race {

    /** @param generation that this brain is from */
    record Runner(int generation, float[] brain) {
    }


    final Body body;
    final List<Runner> runners;
    private final IntArray shape = new IntArray(6);
    private final FloatArray world = new FloatArray(3);
    private final FloatArray none;
    private final FloatArray brains;
    private final FloatArray state;
    private final FloatArray nerves;
    private int step;

    Race(Body body, List<Runner> runners, float gravity, float hills) {
        this.body = body;
        this.runners = runners;
        int count = runners.size();
        Evolution.shape(shape, body, count, count);
        world(gravity, hills);
        none = new FloatArray(body.weights());
        none.init(0f);
        brains = new FloatArray(body.weights() * count);
        state = new FloatArray(4 * body.points * count);
        nerves = new FloatArray((body.muscles + 1 + Life.NEURONS) * count);
        for (int i = 0; i < count; i++) {
            for (int w = 0; w < body.weights(); w++) {
                brains.set(w * count + i, runners.get(i).brain[w]);
            }
            Life.begin(i, shape, body.start, state, nerves);
        }
    }

    void world(float gravity, float hills) {
        world.set(Life.GRAVITY, gravity);
        world.set(Life.HILLS, hills);
        world.set(Life.SPREAD, 1);
    }

    /** @param steps of 1/480 of a second */
    void run(int steps) {
        for (int s = 0; s < steps; s++, step++) {
            for (int i = 0; i < runners.size(); i++) {
                if (step % Life.THINK == 0) {
                    Life.think(i, step, shape, world, none, brains, state, nerves);
                }
                Life.move(i, shape, world, body.ends, body.lengths, state, nerves);
            }
        }
    }

    /** Pushes the points of a runner that are near a place. @param dx metres a second */
    void push(int runner, float x, float y, float dx, float dy) {
        int count = runners.size();
        for (int p = 0; p < body.points; p++) {
            int at = 4 * p * count + runner;
            double near = Math.exp(-2 * (Math.pow(state.get(at) - x, 2) + Math.pow(state.get(at + count) - y, 2)));
            state.set(at + 2 * count, state.get(at + 2 * count) + (float) (near * dx));
            state.set(at + 3 * count, state.get(at + 3 * count) + (float) (near * dy));
        }
    }

    float x(int runner, int point) {
        return state.get(4 * point * runners.size() + runner);
    }

    float y(int runner, int point) {
        return state.get((4 * point + 1) * runners.size() + runner);
    }

    float muscle(int runner, int muscle) {
        return nerves.get(muscle * runners.size() + runner);
    }

    float time() {
        return step / (float) Life.SECOND;
    }

    boolean over() {
        int seconds = runners.getLast().generation < 12 ? 3 : 8; // at first there is something new every moment
        return step >= seconds * Life.SECOND;
    }
}
