# Standalone Maven installation

The [receipts project](../../validation/consumer) was built in a separate directory using an empty local repository. It is outside the parent module list. Its parent is Spring Boot 4.1.3 with empty relativePath. The consumer package is store. It uses no EventGuard imports in application code. The test imports EventGuard, Scenario and TestApplication only. The project uses standard GAV dependencies, without system paths, reactor class directories, sample code or access to package-private implementation types.

## Reproduce

Follow the [installation sequence](../../README.md#install-and-try-both-controls). The consumer uses a dedicated test executable with a runtime Spring adapter, test-scoped driver and Jupiter. Its parent can override dependencies, so it pins JUnit and compression libraries explicitly. Failsafe runs after Boot repackaging. The test profile maps topic and group to the trial UUID. A nullable unique key allows a deliberately unsafe control.

## Patched candidate

With the pinned toolchain, fresh local installation took 30.749 s. Offline verification of the separate project took 33.184 s. Both tests passed. The protected case recorded one receipt totaling 25 and the unsafe case recorded two totaling 50 with INVARIANT_VIOLATION. Both reports named the notice-bearing derivative in [images.txt](images.txt).

## Prior unpatched candidate

A clean installation took 33.256 s. The copied consumer passed in 40.511 s on Desktop and 38.578 s on the offline Linux worker with the installed artifacts and Maven cache transferred. The Desktop reports show 15,190 ms protected (one receipt totaling 25) and 14,635 ms unsafe (two totaling 50). Both recorded exit 137 and recovered offset one. Linux measured 15,757 ms protected and 14,961 ms unsafe with identical outcomes. These are single observations. See the [offline installation instructions](../../README.md#install-and-try-both-controls) and [worker policy](isolation.md).

## Historical Phase 5.1 results

On December 16, 2026 local time the four libraries and parent installed in 37.025 s. The separate build took 42.313 s. Both tests ran, with zero failures, errors or skips. Both reported exit 137, an original receipt before and after the kill, matching replay under a distinct container and advancement from no committed group position to one. The test-only properties select the pinned Testcontainers helpers. Do not package those properties with a production application.

|Deduplication|Final SQL result|Outcome|Trial ms|
|---|---|---|---:|
|Enabled|1 receipt, total 25|PASSED|15641|
|Disabled|2 receipts, total 50|INVARIANT_VIOLATION|14096|

The example contains 127 POM lines including build security overrides, 33 application lines, 10 application settings, 2 test helper pins and 49 test lines. Total 221 physical lines. The application was authored for this exercise. The prior [third-party integration](../external-validation.md) used a different application and explicit hook. The two builds overlapped local regression work. Timings do not estimate human setup time or predict CI speed.
