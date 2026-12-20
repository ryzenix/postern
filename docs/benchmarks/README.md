# Benchmarks

`postern-server/src/test/java/io/github/ryzenix/postern/benchmark/EvaluatorBenchmark.java` measures one flag evaluation with JMH (the Java Microbenchmark Harness).

Run it from the repository root:

```bash
./mvnw -q -pl postern-server test-compile exec:exec \
  -Dexec.executable=java \
  -Dexec.classpathScope=test \
  -Dexec.args="-classpath %classpath org.openjdk.jmh.Main EvaluatorBenchmark"
```

Reading the table: Score is the average time per call in nanoseconds (1,000 ns = 1 microsecond); Error is the 99.9% confidence range. Numbers depend on the machine, so only compare runs from the same machine. The benchmark is deliberately not part of `./mvnw verify` or CI: shared build machines are too noisy to gate a build on.

Baselines are kept in this folder, one file per milestone.
