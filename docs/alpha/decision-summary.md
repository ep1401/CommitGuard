# Alpha decision register · 17 December 2026

The maintainer approved the architecture and restricted native Linux scope. **87 residual CVEs remain pending. No critical residuals.** No product changes are proposed. The [individual register](maintainer-decisions.csv) includes risk and review dates. The [package matrix](container-findings.csv) gives installed versions, scanner fixes and references. Exclude the 25 retired SSH entries and the remediated Brotli row. Count each shared CVE once.

|Priority|Unique findings|Required decision before shipping|
|---|---:|---|
|P0 · worker and supply chain|Release condition|Require the pinned local derivative, tested firewall, dedicated daemon, accepted provenance limits and successful abrupt-exit control. Hold if any condition fails.|
|P1 · Ryuk|15 high and 1 unrated|Review query parsing first, particularly CVE-2026-56860 and CVE-2026-25679. Require controller-only access, denial probes, trusted local daemon and reaper limits. Review the remaining HTTP, name resolution, ASN.1, TLS and telemetry cases against the local socket and raw TCP paths. Reaper failure can leave resources and its socket grants daemon authority.|
|P1 · Kafka|10 high|Review new BusyBox ash CVE-2026-38754 against trusted startup inputs and Snappy CVE-2026-93451 and CVE-2026-108106 against the closed producer set. Require no arbitrary compressed records. Review musl regex, fontenc and five Expat findings against the fixed configuration and absence of user files, regexes, fonts and XML.|
|P1 · PostgreSQL and Ryuk|1 shared high|For CVE-2026-39822 require disposable volumes, fixed entrypoints and no shared writable paths or untrusted symlinks during privileged startup.|
|P2 · remaining runtime paths|54 medium and 6 low|Review 29 Temurin, 15 Kafka, 13 Ryuk, two shared PostgreSQL/Ryuk and one shared Kafka/Temurin. Include new BusyBox awk CVE-2026-38753. Group only identical controls. Restrict native libraries, parsers and base utilities to reviewed workloads, isolated storage and blocked external traffic.|

Prioritize a release hold for any missing control or reachable untrusted input. For every exception record the exact CVE list, revision, platform and digest, control evidence, owner, impact, decision and expiry. Review P0/P1 by 15 January 2027 and P2 by 16 March 2027, or sooner if inputs, reachability or fixes change. Declined or undecided exceptions block distribution. Review dates do not confer approval.

## CVE-2026-111497 · remediated in the local derivative

The [decoder issue](https://ubuntu.com/security/CVE-2026-111497) is resolved in the merged test image by the [pinned and verified recipe](../../packaging/kafka/README.md). Do not use the old base as the runtime. The original 86 pending findings lose one critical and gain one high and one medium in the refreshed Kafka scan. Both new BusyBox advisories affect the base too. The Alpine scanner lists 1.37.0-r33 for the shell issue and r34 for awk. These remain decisions for the maintainer. No further package changes were made.
