# Security policy

Only the current development line is being evaluated. No supported public release or response-time guarantee exists yet.

Please report suspected vulnerabilities privately to the [repository owner](https://github.com/ep1401) through a verified private contact if available. [Private vulnerability reporting](https://github.com/ep1401/CommitGuard/security/advisories/new) was disabled at review time. If no private route is available, request one in a public issue without details. Never put vulnerability details, personal data, credentials or reproduction artifacts in a public issue. Establishing and testing a monitored private route blocks release.

Include the revision, affected component, expected and observed behavior, scope and a minimal synthetic reproduction in the private report. Maintainers should acknowledge privately, agree on disclosure timing, reproduce on an isolated host, add a regression and coordinate patched releases and advisories.

Use a disposable Docker worker with restricted network access. Build scripts, dependencies, images and the supplied application execute code. The Docker daemon, its administrators and Testcontainers helpers are trusted. Never mix untrusted forks, production credentials or private workloads with these tests. See the [candidate risk review](docs/alpha/security.md).
