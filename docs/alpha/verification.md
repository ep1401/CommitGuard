# 0.1.0-alpha | Final unsigned candidate

## Patched candidate · 17 December 2026

The [frozen inputs](manifest.json) include the patched image recipe, license, pins, toolchain bootstrap and reactor. Manifest SHA-256 is `f7d13d57fca6f9d98dccf8ff603cebf3627b979b664abd1755465c579a256fc6`. The local full suite passed 82 tests in 3m05s with 16 reports accepted and eight corruptions rejected. The initial local attempt timed out in the inventory case during an interruption. The complete rerun used unchanged limits. A malformed Maven checksum string blocked the first bootstrap attempt before extraction. The corrected pinned checksum passed. Two fresh local image builds, the [focused scan](security.md), new [SBOM](bom.json) and [artifact baseline](SHA256SUMS) supersede their predecessors. Hosted results must be checked on the exact candidate in GitHub Actions.

## Earlier unpatched baseline · 16 December 2026

The following measurements refer to 40e4335 and its earlier inputs. See the [historical release record](https://github.com/ep1401/CommitGuard/tree/40e4335145c3b687ef26cc062bb753caebdce234/docs/alpha) for those files.
 **GO for isolated Linux evaluation. NO-GO for public distribution** until the [release gates](../release.md) have owners and approvals.

The [reactor manifest](manifest.json) SHA-256 is `f9be33dc723392c06d772810b7f06ddd1ced88754f74cf957b54730c62d2f8ae`. It covers the license, reactor POMs, Java and module resources. The separate consumer, supplemental probe, scripts, workflows and docs are outside this hash. This is a local working tree based on a9ff43a. Neither the previous hosted workflow nor Phase 4 stress benchmarks qualify this revision.

|Measured check|Docker Desktop 27.3.1, macOS ARM64|Native Engine 29.1.3, Ubuntu 24.04.5 ARM64 VM|
|---|---|---|
|Java / Maven|21.0.2 / 3.9.10|21.0.13.1 / 3.9.10|
|Offline clean verify|82 passed in 3m43s|82 passed in 4m07s|
|Failures / errors / skips|0 / 0 / 0|0 / 0 / 0|
|Evidence originals / corruptions|16 accepted / 8 rejected|16 accepted / 8 rejected|
|External Maven consumer|2 passed in 40.511s|2 passed offline in 38.578s|
|Application to Ryuk|Direct IP blocked, host gateway reachable|Both blocked|
|Abrupt runner exit|Owned container and network removed|Owned container, network and reaper removed|

Both runs include 25 core, 1 hook, 8 driver, 27 Spring, 13 crash, 7 PostgreSQL and 1 manual tests. The new driver check covers exclusive setup. [Evidence controls](../../scripts/check-evidence.py) reject missing attempts, empty replacement identity, wrong verdict type, missing observation time, OOM death, wrong replay record, missing recovery offset and cleanup failure. Each platform also passed a preliminary 81-test run before the final worker guard. Timings overlap other work and are single observations.

Both [external consumer](consumer.md) runs used the same separately installed libraries and project copied outside the reactor. Linux reused the preloaded clean cache. Both safe controls produced one receipt totaling 25, both unsafe controls two totaling 50. All four recorded exit 137, recovered offset one and no cleanup failure.

The abrupt runner probes intentionally returned Maven failure after the owned fork halted with code 23. The first Linux check still saw one transient container after the sentinel and bridge disappeared. A stronger [repeatable control](../../validation/check-cleanup.py) waited on all three exact IDs, including Ryuk. It passed. Final Linux inspection showed zero containers and volumes and only the three default networks. Desktop had no Testcontainers-labeled containers, networks or volumes. See [worker and network evidence](isolation.md). A lost daemon or hostile local user is outside this check.

## Artifact and scan integrity

The parent and four libraries installed into an empty local Maven repository in 33.256s. [All 17 files](SHA256SUMS) matched across clean install, clean release verify with CycloneDX, and offline checkout verification using the populated cache. These are five POMs, four binary, four source and four Javadoc jars with the same JDK and Maven versions. No cross-JDK reproducibility claim. The [SBOM](bom.json) matches all four binary hashes and includes 44 public dependencies. See [security results](security.md).

An initial sandboxed unit run blocked loopback binding in five barrier tests. Running with socket permission passed. A third build attempt in the default offline cache lacked maven-source-plugin 3.4.0. It passed with the clean populated cache. Initial probe output was incomplete after the intentional halt. The repeatable control writes IDs only after all assertions succeed and checks Docker independently. No full-suite failures were waived. Javadoc missing-comment warnings and CycloneDX schema keyword warnings remain. Inventory checks establish coordinate and binary hash agreement only. Real signing, staging and hosted CI have not run for this candidate.
