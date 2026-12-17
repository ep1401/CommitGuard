# Changelog

## 0.1.0-alpha · unreleased

- Added a Java 21 scenario engine, JUnit extension, explicit checkpoints and a test-only Spring JDBC observer.
- Covered pending database commit, committed database effect before offset progress, confirmed offset with a probe, and distinct-offset duplicate publication.
- Added payment, inventory and rewards fixtures, PostgreSQL boundary controls and a standalone Maven consumer.
- Hardened checkpoint destination and retirement, kill timing, process ownership checks, diagnostics and concurrent scenario use.
- Changed provisional Maven coordinates from io.github.eventguard at 0.1.0-poc to io.github.ep1401.eventguard at 0.1.0-alpha. Java imports remain unchanged. Updated the PostgreSQL test image to 17.12-alpine.
- Restricted Docker to local sockets, bound Kafka and PostgreSQL to loopback, validated managed service settings, pinned test images and upgraded affected Maven plugin dependencies. See the [remaining image findings](docs/alpha/security.md).
- Added reproducible artifacts, a runtime SBOM, manual CI verification and a release checklist. [Open blockers](docs/release.md) prevent distribution.
