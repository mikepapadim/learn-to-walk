# Learn to Walk

Paint a body out of muscles, and watch it learn to walk. Nobody shows it how. 2,048 creatures with slightly different brains try at the same
time, and the next generation takes after those that came far. After ten seconds the first ones stumble forward; after a minute they gallop.

It is all Java, in one process. The world, with its springs, ground and brains, is one Java method; the learning is [jitNN](https://github.com/beestream-ai/jitNN). [TornadoVM](https://github.com/beehive-lab/TornadoVM) compiles the kernels for the GPU while the
program runs, and a [Quarkus](https://quarkus.io) server puts it on a page.

![Creatures of several generations race; the newest leaves the others behind. A giraffe learns too](media/learn-to-walk.gif)

[The same as a video](media/learn-to-walk.mp4)

## Run it

With [JBang](https://www.jbang.dev), without cloning anything:

```bash
jbang walk@mikepapadim/learn-to-walk
```

Or from a clone:

```bash
git clone https://github.com/mikepapadim/learn-to-walk && cd learn-to-walk
jbang walk
```

Then open http://localhost:8092. There is nothing to download but the libraries: they start out knowing nothing. TornadoVM comes from Maven Central; there is no SDK to install.

You need Linux x86-64, an NVIDIA GPU and its driver, and the CUDA toolkit 12.6 or newer. JBang fetches JDK 25 if you do not have it.

**Mac:** the Metal driver for Apple silicon is included, but nobody has run this demo on a Mac yet.
[MAC_TESTING.md](MAC_TESTING.md) lists what is left to test.

`PORT` changes the port. The server listens on localhost only.

### Start faster with Leyden

```bash
./run.sh
```

The first run builds the demo and records an [AOT cache](https://openjdk.org/jeps/514). Later runs start from that cache. It needs
JDK 25 on the `PATH` or in `JAVA_HOME`. `./run.sh --plain` starts without the cache.

| Median of 5 starts, RTX 3070, JDK 25.0.2 | Without | With |
|---|---:|---:|
| The page answers | @PLAINPAGE@ | @AOTPAGE@ |
| The first 2,048 creatures have lived | @PLAINGPU@ | @AOTGPU@ |

The page shows these times for its own start. The kernels are still compiled for the GPU at each start; the cache does not cover them.

## Try

1. **Watch the race.** Old generations run at the back, the newest in front. Each race takes the newest brain there is.
2. **Paint your own body.** Orange cells are muscles, blue ones are only soft. It starts to learn when you let go.
3. **Drag a creature** to push it over. Some get up again; nobody taught them that either.
4. **Go to the Moon**, or into the hills. What they learned on Earth does not fit; watch the curve fall and climb again.
5. **Show the code.**

## How it works

1. **A body** is points and springs. A muscle makes its springs up to 40% longer or shorter. The ground pushes back and holds the feet.
2. **A brain** is a small neural network: 16 neurons that feel where the points are and how fast they move, and hear a clock.
3. **A life** is six seconds, in steps of 1/480 of a second. One GPU thread lives one life:
   [`Life`](src/main/java/demo/walk/Life.java), a TornadoVM kernel. 2,048 lives take about @MS@ ms on an RTX 3070, with the dog.
4. **Learning** is [evolution strategies](https://arxiv.org/abs/1703.03864) by Salimans and others (2017). The creatures come in pairs whose
   brains differ from the best so far in opposite ways. Every pair votes for the better of the two, jitNN adds up the votes on the GPU,
   and its Adam optimiser takes a step. No gradient goes through the world, so it may be as rough as it likes.
5. **The race** on the page runs on the CPU in real time, with the methods that the GPU runs. That is why you can push the creatures.

They get paid for metres and nothing else. If a body can get ahead by rolling or hopping, it will.

## Tests

`./mvnw package` runs them; they need the GPU. They check that the dog learns, and that the GPU and plain Java agree on each point of 128 creatures.

## License

The code is under the [Apache License 2.0](LICENSE). Bodies made of soft cells and muscles are an idea from
[Evolution Gym](https://evolutiongym.github.io/) by Bhatia and others (2021); no code is from there.

See also [Dream Arcade](https://github.com/mikepapadim/dream-arcade): a game that a network makes up while you play.
