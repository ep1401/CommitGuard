# Release identity decision

**Recommend EventGuard** with the description “Crash and replay testing for Spring Boot consumers of Apache Kafka with PostgreSQL.” Retain the current repository and Java packages. Use `io.github.ep1401.eventguard` for Maven after the maintainer verifies the personal parent namespace. No registration or rename has occurred.

|Candidate|GitHub name search|Maven search|Decision|
|---|---:|---:|---|
|[CommitGuard](https://github.com/search?q=commitguard+in%3Aname&type=repositories)|48|0|Matches the repository slug but suggests protection for Git commits. [Other software](https://github.com/oyinlola-tech/commitguard) already uses it.|
|[EventGuard](https://github.com/search?q=eventguard+in%3Aname&type=repositories)|63|0|Best fit with existing documentation, package names and artifact IDs. Use the descriptive sentence for discovery. Name clearance remains necessary.|
|[EventGuard Kafka](https://github.com/search?q=eventguard-kafka+in%3Aname&type=repositories)|0 for eventguard-kafka|0|Reject as branding. The [Apache Software Foundation trademark FAQ](https://www.apache.org/foundation/marks/faq/) restricts use of project names in third-party product branding. Use Apache Kafka descriptively.|

The December 16, 2026 searches counted repository name matches and [Central search](https://central.sonatype.com/search?q=eventguard) terms. They are point-in-time search results. Zero matches do not confer rights. The [eventguard GitHub login](https://github.com/eventguard) exists, and there is a similarly named [Go project](https://github.com/randodev95/event_guard). Confirm naming and trademark clearance before public promotion.

## Maintainer actions

1. Confirm that the [repository owner](https://github.com/ep1401/CommitGuard) should own the published software long term. The candidate uses the parent, core, hook, junit and spring artifacts prefixed with eventguard- at version 0.1.0-alpha. Java imports remain io.github.eventguard.
2. Sign into Central Portal as the authorized maintainer and check the Namespaces page for `io.github.ep1401`. Follow [Central's namespace verification steps](https://central.sonatype.org/register/namespace/) if it is absent. Complete any ownership challenge personally and verify publishing rights to the subgroup. An empty group search cannot establish control.
3. If publishing under an organization instead, obtain verification for a controlled organization or DNS namespace before release. Do not assume rights to `io.github.eventguard` or derive authority from a repository slug. If the group changes, update all POMs, staging scripts and consumer examples and repeat every verification gate.
4. Confirm the maintainer list, security reporting route and release authority before authorizing signing. Keep a record of the decision without including credentials.
