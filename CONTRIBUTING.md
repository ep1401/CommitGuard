# Contributing

Use JDK 21, Maven 3.9, jq and an isolated Docker host. Read the [architecture](docs/architecture.md), [scenario matrix](docs/compatibility.md) and [security policy](SECURITY.md) before running any untrusted branch. Never run a contributor's build with release credentials.

1. Describe the failure boundary and the independent evidence that distinguishes the right outcome from a false pass. Check existing issues before proposing a new integration.
2. Add a regression that fails on the previous behavior. Keep test data synthetic, waits bounded and destructive operations scoped to the trial. Preserve unsafe controls.
3. Run `mvn clean test`, then `mvn clean verify` and `jq -se -f .github/check-reports.jq integration-tests/target/eventguard/*.json`. Explain any skipped verification. Record retries, cleanup failures and machine details.
4. Update the affected guides and add an ADR when a contract changes. A maintainer should regenerate the candidate manifest and SBOM only for a reviewed release snapshot.

Open a focused pull request. Do not attach raw logs, private reports, keys or generated build trees. By contributing, you agree to license your contribution under the repository's [Apache 2.0 license](LICENSE).
