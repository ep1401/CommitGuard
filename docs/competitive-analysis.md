# Competitive review · December 2026

The [SmallRye replay experiment](https://www.reddit.com/r/apachekafka/comments/1yaqxid/testing_a_kafka_consumer_crash_between_the_db/) reports substantially the same proof, including independent reads on both sides of process death. The crash technique itself offers little differentiation. Test whether teams value a reusable Spring/JUnit contract with an unsafe control, explicit invalid outcomes and machine-readable evidence. No unified equivalent was identified in the reviewed interfaces. This is a limited documentation review, not evidence of market demand or feature absence.

Links cover representative APIs and project licenses. “Custom” means work a team would plan to supply for this scenario. Languages are examples. All rows have a potential automated CI path subject to the listed infrastructure or service access. Apache means Apache 2.0.

|Project and terms|Runtime and CI requirements|Transaction or invariant overlap|Fault, recovery and JUnit path|
|---|---|---|---|
|[Antithesis](https://antithesis.com/docs/) commercial service|Containerized system, SDKs including Java, service access|Deterministic exploration and application assertions|Platform schedules faults and replay, custom transaction signal and CI launch|
|[Jepsen](https://github.com/jepsen-io/jepsen/tree/main/jepsen) EPL 1.0 core|Clojure, controlled nodes or containers|History checkers including transactional models|Nemesis and DB lifecycle, custom client and checker, Leiningen runner|
|[Testcontainers](https://github.com/testcontainers/testcontainers-java) MIT|Java and Docker|Custom SQL assertions|JUnit lifecycle and container control, supply barrier and replay checks|
|[Toxiproxy](https://github.com/Shopify/toxiproxy) MIT|Go proxy with Java clients, route traffic through proxy|Transport evidence alone leaves commit ambiguous|JUnit can toggle toxics, supply process restart|
|[Spring Kafka Test](https://docs.spring.io/spring-kafka/reference/testing.html) [Apache](https://github.com/spring-projects/spring-kafka)|JVM, embedded or external broker|KafkaTestUtils and listener assertions, custom database check|JUnit embedded broker, custom isolated JVM and kill|
|[Kafka Companion](https://smallrye.io/smallrye-reactive-messaging/latest/kafka/test-companion/) [Apache](https://github.com/smallrye/smallrye-reactive-messaging)|Java, broker or containers|Producer and consumer tasks, group inspection|JUnit extensions, supply database barrier and replacement|
|[Chaos Mesh](https://github.com/chaos-mesh/chaos-mesh) Apache|Go, Kubernetes permissions|Custom business probe|PodChaos and network experiments, cluster recovery, custom JUnit client|
|[LitmusChaos](https://github.com/litmuschaos/litmus) Apache core|Kubernetes workflows and experiment runners|Probes can encode checks|Fault experiments and probes, external workflow trigger from CI|
|[Gremlin](https://www.gremlin.com/docs/) commercial|Agents, API and service credentials|Health checks and scenarios|Infrastructure attacks, service recovery monitoring, custom JUnit bridge|
|[Eventuate Tram](https://github.com/eventuate-tram/eventuate-tram-core) Apache|Java, SQL, relay and broker|Transactional messaging and duplicate detectors|Exercise middleware recovery with JUnit and external faults|
|[Idembox](https://github.com/litvinov-alex/Idembox) Apache|Spring Boot 3, PostgreSQL|Outbox and idempotent consumption|Starter integration and retries, custom JUnit crash driver|
|[Oncebox](https://github.com/dmitriy-iliyov/oncebox) Apache|Java Spring, SQL and broker|Inbox, outbox and deduplication|Polling and DLQ recovery, custom JUnit driver|
|[Consumer Side Offset Store](https://github.com/tyamashi-oss/kafka-consumer-side-offsetstore) Apache|Java Kafka client and external storage adapter|Store position with effects, requires ownership handling|Position restoration, custom crash and SQL assertions in JUnit|
|[Debezium](https://github.com/debezium/debezium) Apache|Java connectors, log access and connector runtime|CDC and outbox routing|Connector restart and offsets, custom JUnit consumer probe|
|[DBOS Java](https://github.com/dbos-inc/dbos-transact-java) MIT|Java SDK and PostgreSQL|Durable workflows and recorded steps|Workflow recovery, custom JUnit fault and domain assertions|

Closest build alternative is Testcontainers plus Spring Kafka Test or Companion with an application hook. Compare adoption time and diagnostic quality against that composition before adding transparent instrumentation.

## Build or integrate

Use Testcontainers for the container lifecycle and Kafka Admin for assignment and positions. An embedded broker alone would still require a separate application process. Companion could replace producer and Admin boilerplate if workloads grow. Keep the failure oracle independent of middleware implementation. For example, an adapter using OffsetStoreContext.subscribe and saveOffsets would need an external-position recovery oracle because a Kafka group offset could be irrelevant. A Toxiproxy cut can test disconnection, but additional server evidence is required to classify a commit whose response disappeared.

## Phase 4 positioning

The [external inventory exercise](external-validation.md) confirms an adoption trade-off. An existing JPA service could use a small explicit listener seam while retaining its business service. The automatic JDBC integration would have rejected that environment. The paired manual driver reproduced the same experiment and used shared low-level helpers. The measured benefit here is less application-specific orchestration and explicit evidence requirements. There is no demonstrated speed advantage or claim of unique crash technology.

The practical comparison is between a team maintaining a bespoke Testcontainers harness and a team adopting a constrained test contract for database crashes, different-offset duplicates and acknowledged-position probes. The [replay experiment](https://www.reddit.com/r/apachekafka/comments/1yaqxid/testing_a_kafka_consumer_crash_between_the_db/) remains relevant prior work. Existing middleware and consistency checkers can complement this workflow. Validate maintenance costs with independent users before expanding the support matrix.
