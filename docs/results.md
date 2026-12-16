# Local reproducibility sample

December 15, 2026 on macOS arm64, Docker Desktop Engine 27.3.1, JDK 21, Maven 3.9.10. Three clean verify builds, each with one unit test and one paired integration test. The first run used verbose logging. The next two added report metadata and quieter logging. All six trials reached the checkpoint, exited 137 and replayed the same record in a different container. Each had one debit and no committed offset on both sides of the kill, then next offset 1. Three expected violations and three expected passes. Zero unexpected infrastructure failures, false passes or false failures observed against these controls.

|Scenario|Mode|Trial seconds|Recovery ms|Balance|
|---|---|---:|---:|---:|
|a5e485f4-14e6-4228-8344-b8c88534afef|UNSAFE|20.022|9809|800.00|
|237a86f9-72fc-4b44-9af5-ad146b8d56ce|IDEMPOTENT|14.643|9700|900.00|
|a5d53daf-d6e8-43ce-bbd7-a70eaac82be8|UNSAFE|13.012|9765|800.00|
|7b31e759-468e-4f4a-af93-8f67c06b2561|IDEMPOTENT|12.620|9780|900.00|
|c0bf36fc-c4b9-45b1-807c-993be9e3b222|UNSAFE|12.832|9806|800.00|
|cad847ef-7ace-42ce-85c6-b3839ca36dea|IDEMPOTENT|12.816|9824|900.00|

Trial time spans SETUP through COMPLETE excluding shared container startup. Recovery starts before replacement creation and ends after offset observation. Median trial 12.922 s. Nearest-rank p95 20.022 s (sample maximum). Median recovery 9793.0 ms. This small sample cannot estimate rare failures. Next target is 20 consecutive pairs with every checkpoint hit, no misclassification and warm pair builds under three minutes. Keep failed runs in the denominator.
