# M1 evaluator baseline

Taken on 2026-12-19 in a GitHub Codespace (shared CPU, so expect some noise).

- Java: openjdk version "25.0.5.0.2" 2026-10-22 LTS
- CPUs: 2
- CPU model: AMD EPYC 7763 64-Core Processor
- JMH: 1.37, 3 warm-up and 5 measured rounds of 1 second, 1 fork

```
Benchmark                              Mode  Cnt      Score      Error  Units
EvaluatorBenchmark.bucketOnly          avgt    5     42.390 ±    6.958  ns/op
EvaluatorBenchmark.largestAllowedFlag  avgt    5  53507.387 ± 7557.388  ns/op
EvaluatorBenchmark.rolloutOnlyFlag     avgt    5    113.175 ±   38.310  ns/op
EvaluatorBenchmark.typicalFlag         avgt    5    764.508 ±  190.857  ns/op
```

Target from the plan: typicalFlag at most 20,000 ns.
