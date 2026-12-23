package demo.walk;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.Consumer;

import ai.beestream.jitnn.Backend;
import ai.beestream.jitnn.JitnnRuntime;
import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.jboss.logging.Logger;

/** One thread learns on the GPU, another races what was learned on the CPU, both only while somebody looks. One nursery for all pages. */
@ApplicationScoped
public class Nursery {

    /** Somebody who looks: hears of races and generations, and sees every picture of a race. */
    interface Page {
        void hear(Object news);

        void see(byte[] picture);
    }

    /** @param millis for one generation */
    public record Status(boolean ready, String problem, String device, double millis, int creatures, int generation) {
    }

    /** @param cells four corners and the number of the muscle, -1 for none @param generations of the runners */
    public record RaceNews(String type, int race, List<int[]> cells, int points, int muscles, List<Integer> generations, float gravity, float hills) {
    }

    /** @param ends how many creatures came how far, in half metres from -5 @param seconds of learning so far */
    public record GenerationNews(String type, int generation, float mean, float best, double seconds, int[] ends) {
    }

    /** @param birth counts up when everything is to be forgotten */
    private record World(String painted, float gravity, float hills, int birth) {
    }

    private static final Logger LOG = Logger.getLogger("Creatures");
    private static final String FIRST = "SSSSS/MMMMM/M...M/M...M";
    private static final int ENOUGH = 400; // generations without anything new
    private static final int LANES = 5;

    private final CopyOnWriteArraySet<Page> pages = new CopyOnWriteArraySet<>();
    private final ConcurrentLinkedQueue<Consumer<Race>> pushes = new ConcurrentLinkedQueue<>();
    private final List<Race.Runner> album = new ArrayList<>(); // brains of some generations; also the lock for what the threads share
    private Body body = new Body(FIRST);
    private Race.Runner now = new Race.Runner(0, new float[body.weights()]);
    private volatile World wanted = new World(FIRST, 10, 0, 0);
    private volatile Status status = new Status(false, "", "", 0, Evolution.CREATURES, 0);
    private volatile RaceNews race;
    private volatile long gpuMillis;
    private volatile boolean paused;
    private volatile boolean again;
    private volatile boolean open = true;
    private Thread learner;
    private Thread racer;

    void start(@Observes StartupEvent event) {
        learner = run("learner", this::learn);
        racer = run("racer", this::race);
    }

    private interface Work {
        void run() throws Exception;
    }

    private Thread run(String name, Work work) {
        return Thread.ofPlatform().name(name).daemon().start(() -> {
            try {
                work.run();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Throwable e) { // TornadoVM reports a missing GPU as an Error
                LOG.errorf(e, "the %s has stopped", name);
                status = new Status(false, String.valueOf(e.getMessage()), "", 0, Evolution.CREATURES, 0);
            }
        });
    }

    void stop(@Observes ShutdownEvent event) throws InterruptedException {
        open = false;
        if (learner != null) {
            learner.join(2000);
            racer.join(1000);
        }
    }

    private void learn() throws Exception {
        long begin = System.nanoTime();
        World world = wanted;
        var evolution = new Evolution(body, world.gravity, world.hills);
        try {
            evolution.next(); // compiles a life and the learning for the GPU; later generations replay them
            String device = JitnnRuntime.backend() != Backend.TORNADO ? "CPU, slowly: jitNN found no GPU" : JitnnRuntime.onMetal() ? "GPU (Metal)" : JitnnRuntime.onCuda() ? "GPU (CUDA)" : "GPU";
            gpuMillis = Start.millis();
            LOG.infof("the first %d creatures lived on the %s after %d ms", Evolution.CREATURES, device, (System.nanoTime() - begin) / 1_000_000);
            double millis = 0;
            double seconds = 0;
            int left = ENOUGH;
            remember(evolution);
            status = new Status(true, "", device, 0, Evolution.CREATURES, evolution.generation());
            while (open) {
                World next = wanted;
                if (!next.equals(world)) {
                    if (!next.painted.equals(world.painted) || next.birth != world.birth) {
                        evolution.close();
                        var other = new Body(next.painted);
                        evolution = new Evolution(other, next.gravity, next.hills);
                        synchronized (album) {
                            album.clear();
                            body = other;
                            now = new Race.Runner(0, new float[other.weights()]);
                        }
                        seconds = 0;
                    } else {
                        evolution.world(next.gravity, next.hills);
                    }
                    world = next;
                    left = ENOUGH;
                    again = true;
                }
                if (paused || pages.isEmpty() || left == 0) {
                    Thread.sleep(30);
                    continue;
                }
                long start = System.nanoTime();
                float[] far = evolution.next();
                left--;
                remember(evolution);
                double took = (System.nanoTime() - start) / 1e6;
                seconds += took / 1000;
                millis = millis == 0 ? took : millis + 0.1 * (took - millis);
                var news = news(evolution.generation(), seconds, far);
                pages.forEach(page -> page.hear(news));
                status = new Status(true, "", device, millis, Evolution.CREATURES, evolution.generation());
            }
        } finally {
            evolution.close();
        }
    }

    /** Keeps the brains of generations that are each about twice as old as the one before. */
    private void remember(Evolution evolution) {
        int generation = evolution.generation();
        var runner = new Race.Runner(generation, evolution.brain());
        synchronized (album) {
            now = runner;
            if (album.isEmpty() || generation >= 2 * album.getLast().generation() + 5) {
                album.add(runner);
            }
        }
    }

    private static GenerationNews news(int generation, double seconds, float[] far) {
        var ends = new int[100];
        double sum = 0;
        float best = Float.NEGATIVE_INFINITY;
        for (float metres : far) {
            sum += Math.max(metres, -5);
            best = Math.max(best, metres);
            ends[Math.clamp((int) ((metres + 5) * 2), 0, ends.length - 1)]++;
        }
        return new GenerationNews("generation", generation, (float) (sum / far.length), best, seconds, ends);
    }

    private void race() throws Exception {
        Race running = null;
        int number = 0;
        long next = System.nanoTime();
        while (open) {
            if (pages.isEmpty()) {
                Thread.sleep(50);
                next = System.nanoTime();
                continue;
            }
            World world = wanted;
            if (running == null || running.over() || again) {
                again = false;
                synchronized (album) {
                    var runners = new ArrayList<>(album.subList(Math.max(0, album.size() - LANES + 1), album.size()));
                    if (runners.isEmpty() || runners.getLast().generation() != now.generation()) {
                        runners.add(now);
                    }
                    running = new Race(body, runners, world.gravity, world.hills);
                }
                var shown = running;
                race = new RaceNews("race", ++number, shown.body.cells.stream().map(cell -> new int[] {cell.corners()[0], cell.corners()[1], cell.corners()[2], cell.corners()[3], cell.muscle()}).toList(),
                        shown.body.points, shown.body.muscles, shown.runners.stream().map(Race.Runner::generation).toList(), world.gravity, world.hills);
                pages.forEach(page -> page.hear(race));
            }
            for (var push = pushes.poll(); push != null; push = pushes.poll()) {
                push.accept(running);
            }
            running.run(Life.SECOND / 60);
            byte[] picture = picture(number, running);
            pages.forEach(page -> page.see(picture));
            next = Math.max(next + 1_000_000_000L / 60, System.nanoTime() - 50_000_000);
            long wait = next - System.nanoTime();
            if (wait > 0) {
                Thread.sleep(wait / 1_000_000, (int) (wait % 1_000_000));
            }
        }
    }

    /** The number of the race, its time, and for each runner x and y of its points and how much each muscle pulls. */
    private static byte[] picture(int number, Race race) {
        int runners = race.runners.size();
        var picture = ByteBuffer.allocate(8 + 4 * runners * (2 * race.body.points + race.body.muscles)).order(ByteOrder.LITTLE_ENDIAN).putInt(number).putFloat(race.time());
        for (int i = 0; i < runners; i++) {
            for (int p = 0; p < race.body.points; p++) {
                picture.putFloat(race.x(i, p)).putFloat(race.y(i, p));
            }
            for (int m = 0; m < race.body.muscles; m++) {
                picture.putFloat(race.muscle(i, m));
            }
        }
        return picture.array();
    }

    /** @throws IllegalArgumentException if nothing could live in this body */
    void paint(String painted) {
        new Body(painted);
        wanted = new World(painted, wanted.gravity, wanted.hills, wanted.birth);
    }

    void world(float gravity, float hills) {
        wanted = new World(wanted.painted, Math.clamp(gravity, 1, 25), Math.clamp(hills, 0, 0.4f), wanted.birth);
    }

    void forget() {
        wanted = new World(wanted.painted, wanted.gravity, wanted.hills, wanted.birth + 1);
    }

    void push(int runner, float x, float y, float dx, float dy) {
        if (pushes.size() < 100 && Float.isFinite(x + y + dx + dy)) {
            pushes.add(race -> {
                if (runner >= 0 && runner < race.runners.size()) {
                    race.push(runner, x, y, Math.clamp(dx, -12, 12), Math.clamp(dy, -12, 12));
                }
            });
        }
    }

    void raceAgain() {
        again = true;
    }

    void pause(boolean on) {
        paused = on;
    }

    void watch(Page page) {
        var running = race;
        if (running != null) {
            page.hear(running);
        }
        pages.add(page);
    }

    void leave(Page page) {
        pages.remove(page);
    }

    /** From the start of the JVM to the first generation; 0 until then. */
    long gpuMillis() {
        return gpuMillis;
    }

    Status status() {
        return status;
    }
}
