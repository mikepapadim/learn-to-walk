package demo.walk;

import uk.ac.manchester.tornado.api.KernelContext;
import uk.ac.manchester.tornado.api.math.TornadoMath;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;

/**
 * The world: weights, springs, ground, and a small brain in every creature. One GPU thread lives one whole life. The creatures on the
 * page live by the same methods, on the CPU. Everything is interleaved: number k of creature i is at k * creatures + i.
 */
final class Life {

    static final int NEURONS = 16;
    static final int CLOCK = 4;
    static final int SECOND = 480; // steps
    static final int THINK = 8; // steps between two thoughts
    // what is in the shape
    static final int POINTS = 0;
    static final int SPRINGS = 1;
    static final int MUSCLES = 2;
    static final int CREATURES = 3;
    static final int BRAINS = 4;
    static final int STEPS = 5;
    // what is in the world
    static final int GRAVITY = 0;
    static final int HILLS = 1;
    static final int SPREAD = 2;
    private static final float STEP = 1f / SECOND;
    private static final float STIFF = 2500;
    private static final float DAMP = 12;

    private Life() {
    }

    // tag::life[]
    /** On the GPU: a whole life. The creatures come in pairs that differ from the best brain so far in opposite ways. */
    static void live(KernelContext context, IntArray shape, FloatArray world, FloatArray start, IntArray ends, FloatArray lengths,
            FloatArray brain, FloatArray change, FloatArray state, FloatArray nerves, FloatArray distance) {
        int i = context.globalIdx;
        int creatures = shape.get(CREATURES);
        int points = shape.get(POINTS);
        begin(i, shape, start, state, nerves);
        int steps = shape.get(STEPS);
        for (int step = 0; step < steps; step++) {
            if (step % THINK == 0) {
                think(i, step, shape, world, brain, change, state, nerves);
            }
            move(i, shape, world, ends, lengths, state, nerves);
        }
        float sum = 0f;
        for (int p = 0; p < points; p++) {
            sum += state.get(4 * p * creatures + i) - start.get(2 * p);
        }
        float far = sum / points;
        distance.set(i, far > -1000f && far < 1000f ? far : -1000f); // a body that burst did not walk
    }

    /** The brain: it feels where its points are and how fast they go, hears a clock, and pulls the muscles. */
    static void think(int i, int step, IntArray shape, FloatArray world, FloatArray brain, FloatArray change, FloatArray state, FloatArray nerves) {
        int creatures = shape.get(CREATURES);
        int brains = shape.get(BRAINS);
        int points = shape.get(POINTS);
        int muscles = shape.get(MUSCLES);
        int inputs = 4 * points + CLOCK;
        int mine = i % brains;
        float spread = i < brains ? world.get(SPREAD) : -world.get(SPREAD);
        float middle = 0f;
        for (int p = 0; p < points; p++) {
            middle += state.get(4 * p * creatures + i);
        }
        middle /= points;
        float time = step * STEP * 6.2831853f;
        for (int n = 0; n < NEURONS; n++) {
            int w = n * (inputs + 1);
            float sum = brain.get(w + inputs) + spread * change.get((w + inputs) * brains + mine);
            for (int p = 0; p < points; p++) {
                int k = w + 4 * p;
                int at = 4 * p * creatures + i;
                sum += (brain.get(k) + spread * change.get(k * brains + mine)) * (state.get(at) - middle);
                sum += (brain.get(k + 1) + spread * change.get((k + 1) * brains + mine)) * (state.get(at + creatures) - 1f);
                sum += (brain.get(k + 2) + spread * change.get((k + 2) * brains + mine)) * state.get(at + 2 * creatures) * 0.2f;
                sum += (brain.get(k + 3) + spread * change.get((k + 3) * brains + mine)) * state.get(at + 3 * creatures) * 0.2f;
            }
            int c = w + 4 * points;
            sum += (brain.get(c) + spread * change.get(c * brains + mine)) * TornadoMath.sin(1.5f * time);
            sum += (brain.get(c + 1) + spread * change.get((c + 1) * brains + mine)) * TornadoMath.cos(1.5f * time);
            sum += (brain.get(c + 2) + spread * change.get((c + 2) * brains + mine)) * TornadoMath.sin(3f * time);
            sum += (brain.get(c + 3) + spread * change.get((c + 3) * brains + mine)) * TornadoMath.cos(3f * time);
            nerves.set((muscles + 1 + n) * creatures + i, TornadoMath.tanh(sum));
        }
        for (int m = 0; m < muscles; m++) {
            int w = NEURONS * (inputs + 1) + m * (NEURONS + 1);
            float sum = brain.get(w + NEURONS) + spread * change.get((w + NEURONS) * brains + mine);
            for (int n = 0; n < NEURONS; n++) {
                sum += (brain.get(w + n) + spread * change.get((w + n) * brains + mine)) * nerves.get((muscles + 1 + n) * creatures + i);
            }
            nerves.set(m * creatures + i, TornadoMath.tanh(sum));
        }
    }

    /** 1/480 of a second: the springs pull, the ground pushes and holds, the points move. */
    static void move(int i, IntArray shape, FloatArray world, IntArray ends, FloatArray lengths, FloatArray state, FloatArray nerves) {
        int creatures = shape.get(CREATURES);
        int points = shape.get(POINTS);
        int springs = shape.get(SPRINGS);
        for (int s = 0; s < springs; s++) {
            int a = 4 * ends.get(4 * s) * creatures + i;
            int b = 4 * ends.get(4 * s + 1) * creatures + i;
            float dx = state.get(b) - state.get(a);
            float dy = state.get(b + creatures) - state.get(a + creatures);
            float length = TornadoMath.sqrt(dx * dx + dy * dy) + 1e-6f;
            dx /= length;
            dy /= length;
            float apart = (state.get(b + 2 * creatures) - state.get(a + 2 * creatures)) * dx + (state.get(b + 3 * creatures) - state.get(a + 3 * creatures)) * dy;
            float muscle = nerves.get(ends.get(4 * s + 2) * creatures + i) + nerves.get(ends.get(4 * s + 3) * creatures + i);
            float pull = (STIFF * (length - lengths.get(s) * (1f + 0.2f * muscle)) + DAMP * apart) * STEP;
            state.set(a + 2 * creatures, state.get(a + 2 * creatures) + pull * dx);
            state.set(a + 3 * creatures, state.get(a + 3 * creatures) + pull * dy);
            state.set(b + 2 * creatures, state.get(b + 2 * creatures) - pull * dx);
            state.set(b + 3 * creatures, state.get(b + 3 * creatures) - pull * dy);
        }
        float hills = world.get(HILLS);
        for (int p = 0; p < points; p++) {
            int at = 4 * p * creatures + i;
            float x = state.get(at);
            float y = state.get(at + creatures);
            float vx = state.get(at + 2 * creatures) * 0.9995f;
            float vy = state.get(at + 3 * creatures) * 0.9995f - world.get(GRAVITY) * STEP;
            float deep = hills * (1f - TornadoMath.cos(1.1f * x)) - y;
            if (deep > 0f) {
                float push = TornadoMath.max((6000f * deep - 40f * vy) * STEP, 0f);
                vy += push;
                vx -= push * hills * 1.1f * TornadoMath.sin(1.1f * x); // a slope pushes sideways
                vx = vx > push ? vx - push : vx < -push ? vx + push : 0f; // and holds the foot
            }
            state.set(at, x + vx * STEP);
            state.set(at + creatures, y + vy * STEP);
            state.set(at + 2 * creatures, vx);
            state.set(at + 3 * creatures, vy);
        }
    }
    // end::life[]

    static void begin(int i, IntArray shape, FloatArray start, FloatArray state, FloatArray nerves) {
        int creatures = shape.get(CREATURES);
        int points = shape.get(POINTS);
        int muscles = shape.get(MUSCLES);
        for (int p = 0; p < points; p++) {
            state.set(4 * p * creatures + i, start.get(2 * p));
            state.set((4 * p + 1) * creatures + i, start.get(2 * p + 1));
            state.set((4 * p + 2) * creatures + i, 0f);
            state.set((4 * p + 3) * creatures + i, 0f);
        }
        for (int m = 0; m <= muscles; m++) {
            nerves.set(m * creatures + i, 0f);
        }
    }
}
