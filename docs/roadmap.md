# Backlog

## Completed

* Phase 0 competitive review, scope, isolation contract and ADRs.
* Phase 1 paired crash and replay controls with [local measurements](results.md).
* Phase 2 Java core, JUnit extension, explicit application hook and inventory example. See [verification](phase-2-results.md).
* Phase 3 opt-in Spring observation, compatibility diagnostics, typed application API, rewards service and manual Testcontainers baseline. See [measurements](phase-3-results.md).
* Phase 4 automatic unsafe controls, four experiment contracts, real PostgreSQL propagation rejection, [external comparison](external-validation.md), [200 verified crashes](benchmark.md), packaged library checks and [local and hosted verification](phase-4-results.md).
* Phase 5 [candidate verification](alpha/audit.md), [standalone consumer](alpha/consumer.md), release packaging and contributor guides.

* Phase 5.1 [verified candidate](alpha/verification.md), [security remediation](alpha/security.md), digest pins and production endpoint rejection tests.

* Final candidate [SSH-free worker verification](alpha/isolation.md), restricted Ryuk, runner-exit control and [risk register](alpha/maintainer-decisions.csv).

## In progress

P0 close [alpha release gates](release.md). Decide the pending scoped image risks, enable private reporting, confirm naming and have an independent maintainer reproduce the candidate.

## Planned

1. P0 repeat the 200-trial benchmark on the approved signed candidate. Include every unsuccessful attempt. Run hosted CI and measure cold starts separately.
2. P0 ask independent maintainers to measure human setup time. Verify the preflight diagnostics on customized listener factories and study explicit JPA adoption.
3. P1 consider an automatic pre-commit path only with equivalent evidence against nested transactions. Add a no-fault baseline and scoped network experiments after defining an independent oracle.

## Blocked

Maven publication requires confirmed coordinates and approval. Name collisions require review.

## Deferred

External offsets await fencing tests. Defer Java agents, generated workload sequences and multi-member cases until these contracts are stable.
