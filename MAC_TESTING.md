# Left to test on a Mac

The demo was built and tested on Linux with CUDA. The Metal driver (`tornado-drivers-metal`) and `tornado-mlx` are on the class path,
and jitNN should pick Metal by itself, but **none of this has run on a Mac**. It also has a long-running kernel of its own.

You need Apple silicon, JDK 25 (arm64), and 4 GB of free memory.

```bash
git clone https://github.com/mikepapadim/learn-to-walk && cd learn-to-walk
uname -m                                   # arm64
java -XshowSettings:properties -version 2>&1 | grep -E 'os.arch|java.specification.version'   # aarch64 and 25
unset TORNADOVM_HOME
```

## Checklist

- [ ] **1. Metal is picked.** `./run.sh --plain` ends with `the first 2048 creatures lived on the GPU (Metal) after ... ms`.
      If it says CPU, or reports an error, stop here and report it. Ctrl+C stops the server.
- [ ] **2. It works.** Open http://localhost:8092. The curve rises, and within a minute the newest creature leaves the older ones behind.
      Choose Giraffe, then Hills. A flat curve, or creatures that explode, is a failure.
- [ ] **3. The tests pass.** `./mvnw package`: 5 tests, 0 failures. One of them compares the GPU with plain Java.
- [ ] **4. JBang works.** `jbang walk`, then step 2 again.
- [ ] **5. Leyden works.** `./run.sh --rebuild` prints `Recording the AOT cache, once`, then starts. Stop it and run `./run.sh`: it starts without
      recording. There must be no `[error][aot]` line.
- [ ] **6. Times.** Fill in the table from the log and from the line below the picture on the page.

| | `./run.sh --plain` | `./run.sh` |
|---|---|---|
| Quarkus started in | | |
| Ready on the GPU after | | |
| Time on the page (ms) | | |

## If something fails

Try the same with `JAVA_OPTS="-Djitnn.backend=reference" ./run.sh --plain`. That runs on the CPU, without TornadoVM, and is slow. If it works
there, the fault is on the Metal side. Then open an issue with that answer and:

- the Mac's chip and macOS version (`sysctl -n machdep.cpu.brand_string; sw_vers`), and `java -version`
- the whole output of the command, and `target/quarkus-app/recording.log` for step 5
- a screenshot for step 2

When all of it passes, change the Mac note in the README and delete this file.
