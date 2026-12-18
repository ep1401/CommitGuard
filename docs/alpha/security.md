# Final candidate security assessment

**Conditional Linux evaluation only.** The [worker contract](isolation.md) is part of the assessment. No residual risk has been accepted. There is no independent certification. See [verification results](verification.md) and [release gates](../release.md).

See the [prioritized decisions and Brotli reachability review](decision-summary.md).

## Decision register

[All 113 tracked CVEs](maintainer-decisions.csv) have a severity, exposure, mitigation, remaining risk and proposed review trigger. **25 were SSH-only. One was remediated. 87 remain pending.** No waiver is necessary for a component absent at runtime. Reopen removed rows if it returns. A CVE shared with another image remains under review.

|Pending severity|Count|Proposed review deadline|
|---|---:|---|
|Critical|0|Reopen on regression|
|High|26|2027-01-15|
|Go advisory without scanner rating|1|2027-01-15|
|Medium|54|2027-03-16|
|Low|6|2027-03-16|

Require a recorded owner, scope, evidence, decision and expiry before distribution. These dates are proposed reassessment limits, never permission to publish with pending decisions. Group only identical mitigations and list the covered rows. Reassess immediately on changed images, platform, workload, network, credible new exposure or a broken control. Do not accept untrusted access to destructive operations or production routes.

The [local Kafka derivative](../../packaging/kafka/README.md) fixes the critical Brotli issue. On the prior Trivy database, 59 Kafka package findings fell to 58. On the refreshed 17 December 19:10 UTC database, 65 fell to 64. Both comparisons removed only CVE-2026-111497. The refreshed base and derivative both added six BusyBox package matches across two CVEs. Limit startup scripts, configuration and inbound broker data to reviewed synthetic inputs.

## Measured container inventory

The [four pinned images](images.txt) cover Temurin 21-jre-noble, local Kafka 4.4.0 with brotli-libs 1.2.1-r0, PostgreSQL 17.12-alpine and Ryuk 0.14.0 for Linux ARM64. Compare actual platform image IDs and index digests on every new runner. The [current package matrix](container-findings.csv) includes versions, scanner fixes, conditional dispositions and references. The [earlier comparison](container-remediation.csv) includes the superseded SSH image and predates binary inspection.

Trivy 0.77.0 used the 16 December database for unchanged images and the 17 December database for Kafka. Only the affected image pair was rescanned for this revision. The packed image alone yielded no inventory. Binary govulncheck v1.11.0 with database 2026-12-16 21:59 UTC reproduced the Ryuk and gosu advisory sets, including two additional CVEs. These runs cover 267 package entries (65 Temurin, 64 Kafka, 66 PostgreSQL and 72 Ryuk), including 2 critical, 85 high, 142 medium, 36 low and two unrated. Across 139 distinct CVEs, 87 require review, 19 have verified controls and 33 do not apply to the measured execution model. No zero-CVE assertion follows.

* OpenSSH CVE-2026-123158 is out of this runtime. The original host-port tunnel, helper reference and activation were removed. Both drivers passed without SSH. The isolated guest was provisioned with just the four candidate images.
* [Go query parsing CVE-2025-61726](https://pkg.go.dev/vuln/GO-2026-4341) is still present in Ryuk's Go 1.23.12. Fixed lines include 1.24.12 and 1.25.6. Filter parsing remains reachable from the trusted controller. On the measured Linux profile, incoming traffic is restricted, the application failed both connection probes and resource limits were verified. A bounded line alone would not limit cumulative requests. The mitigation expires outside that boundary, including on Desktop. Do not disable cleanup.
* PostgreSQL's gosu uses Go 1.24.6 to switch identity for the fixed startup command. The inspected function table lacked the relevant TLS, HTTP and URL parser paths. This supports excluding CVE-2025-68121 in this fixture. Filesystem issues remain pending.

## Ryuk provenance

The earlier [upstream source](https://github.com/testcontainers/moby-ryuk/tree/b3726afd6cc2c36628abcc08e9cabac43f587384) review matched all 19 embedded module checksums against go.sum. See the [binary inventory](ryuk-dependencies.csv). The registry's BuildKit statement bound ARM64 manifest `79e2fbedad76001e8ac2f64556a729de503531be9dad9e2ff6fc469006b2e93c` to that revision. Packed /bin/ryuk SHA-256 was `f39b0a5ff98c4397b843528d47a3fa051e4673f553a64c5ef0f34d3c26e62eb9`. The repeated static scan used the previously unpacked executable `8de4e69fd3c8acae3f438c686251dbad63f3d4a55f877863feba280bfdd3103d`. Digest integrity does not authenticate a builder. Material completeness, independent publisher signature and upstream build reproducibility remain unverified.

The [filter protocol](https://github.com/testcontainers/moby-ryuk/blob/b3726afd6cc2c36628abcc08e9cabac43f587384/reaper.go) is unauthenticated. Docker client findings about daemon implementation paths were excluded only in this binary. Require a separately maintained, vendor-patched daemon. The measured engines are test observations without host vulnerability clearance. A non-privileged reaper still holds the Docker socket.

## Maven

All **26** previously flagged cache versions appeared in at least one measured Maven plugin or extension classpath, across [39 dependency and plugin pairs](plugin-remediation.csv). The [original cache inventory](cache-advisories.csv) retains the OSV identifiers. Classpath resolution establishes availability to a plugin. It does not prove execution of the vulnerable method. None of those 26 versions belonged to the measured library runtime graph.

- Upgraded compiler, install, source, Javadoc, GPG, dependency, help, license and CycloneDX plugins. Fixed remaining transitives in plugin scope, including Spring Boot repackaging and Central staging. Updated the standalone POM independently. The Central plugin was resolved and its effective configuration checked. No transfer was attempted.
- An intermediate pass still matched 11 of 198 coordinates. Direct plugin dependency pins now cover Plexus, Aircompressor, BeanUtils, Bouncy Castle, JSON, Jackson and CycloneDX core 11.0.1. The combined final [plugin inventory](plugin-classpaths.csv) had **zero OSV matches across 219 versions**, including release, reporting, normal reactor and consumer builds.
- The regenerated [CycloneDX 1.6 SBOM](bom.json) contains four libraries and 44 non-test third-party coordinates. All four SHA-256 binary hashes and all 44 public coordinates matched the built jars and dependency trees. OSV returned 44 results with zero matches. The Phase 5.1 license check with plugin 2.10.1 passed failOnMissing. Dependency versions were unchanged for this candidate. All components have license metadata. Review Apache, BSD, MIT, Eclipse and dual licensing such as JNA before redistribution. License metadata alone cannot establish compliance.
- These findings do not cover Maven's embedded runtime, every plugin execution path, arbitrary downstream BOM overrides, shaded code or operating systems. Re-scan each release. Treat release logs and raw Maven debug output as sensitive.

## Application isolation

The driver supplies managed aliases, fresh credentials, topic, group and per-incarnation authenticated checkpoint. Automatic preflight rejects changed JDBC URLs and additional brokers before consumer startup. Destructive application operations require the original container ID and run label. Arbitrary jars, early migrations or a forwarded local socket can bypass application-level checks. Enforce [worker restrictions](isolation.md) independently and review [private reporting](../../SECURITY.md).

## Repeat checks

Use the [dependency commands](../dependencies.md) and [release procedure](../release.md). For plugin review use a disposable credential-free runner. Inspect Maven debug class realm inclusion lines for the reactor, consumer and the selected release commands. Use gpg.skip=true and stop at install or effective-pom. Extract only plugin coordinates and included artifact versions. Never capture debug output while using signing material or tokens. Compare the sorted results to [plugin-classpaths.csv](plugin-classpaths.csv) and submit only public names and versions to [OSV querybatch](https://google.github.io/osv.dev/post-v1-querybatch/). Require a complete response and investigate new matches.

Run from the root after following the [local image setup](quick-start.md). Save new results separately.

```sh
set -e
out=$(mktemp -d)
while read -r name image; do
  if [ "$name" != kafka ]; then docker pull "$image" </dev/null; fi
  trivy image --image-src docker --scanners vuln --format json \
    --output "$out/$name.json" "$image" </dev/null
  jq -e '(.Results | length) > 0' "$out/$name.json" || echo "Missing inventory for $name"
done < docs/alpha/images.txt
```

Review each report by target, package and CVE. Keep unscanned components separate. The pinned helper configuration uses deprecated Testcontainers properties scoped to the test resources of the two test projects. User or environment overrides can replace these settings. Verify the actual Docker references on every runner. The provider activates for the pinned reaper once the managed driver starts. Use a dedicated JVM. For Ryuk, statically decompress a digest-verified binary in a restricted disposable tool environment, then repeat trivy rootfs and govulncheck -mode=binary. Compare against the linked module inventory.
