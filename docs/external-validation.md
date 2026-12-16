# External integration · inventory-service

The [Event-Driven Order Platform inventory service](https://github.com/IsaHaameem/event-driven-order-platform/tree/3ffd194e5929caf1f5cdb88262b07ddbcf9a30dc/inventory-service) has an [MIT license](https://github.com/IsaHaameem/event-driven-order-platform/blob/3ffd194e5929caf1f5cdb88262b07ddbcf9a30dc/LICENSE). Its real handler reserves stock, records an event identifier and sends a downstream notification. That gave us a durable business oracle. The [Idembox sample](https://github.com/litvinov-alex/Idembox/tree/85d6d5a20d18ae276366fd8759f758b0ca0d3477/samples/sample-order-service) was also reviewed. Its Boot 3 payment handler logs a simulated charge, so it offered less independent evidence of the business effect.

## Fit and changes

The upstream service uses Spring Boot 4.1.0, Java 25, JPA, Flyway, a literal input topic, JSON events and an asynchronous producer. Automatic JDBC preflight is inapplicable. We used the explicit hook and verified the inventory tables only. No conclusion follows about the downstream producer, notification count, concurrent reservations or full platform.

[Staging script](../validation/stage.py) copies the pinned source and license into a fresh build directory. The original checkout stayed clean. In the copy, the POM targets Java 21 and includes the hook. The listener receives ConsumerRecord to expose coordinates, delegates record.value() to the original method, then calls the hook. The topic and group are bound to the trial UUID. The transactional reservation service, entities, repositories and migration were unchanged. Five test properties select the classic consumer protocol, short session settings and Boot 4 Jackson serializers. The test uses one input partition, Spring's existing container acknowledgement behavior and no production services.

The [external test](../validation/ExternalIT.java) has 56 lines including imports, event, fixture and assertions. The event UUID in the value is fixed for the independent databases in these two tests. The random Kafka key is used for transport correlation. The stock migration supplies 500 units. An independent query verifies 497 remaining, one reservation of three and one processed marker before death, after death and after replay.

## Measured trial

Both Docker drivers passed once. EventGuard took 21.089 s per trial and 28.70 s including class setup. The manually orchestrated Testcontainers trial took 19.546 s and 24.30 s including class setup. The build took 81 s. The manual driver adds 130 lines and shares the payload, oracle, barrier and Kafka helpers. It performs its own lifecycle and evidence checks. These runs establish feasibility, not a speed comparison. They overlapped a separate stress run. The pinned checkout was inspected at 00:55 UTC, the staged build was prepared by 00:55:46 and both runs completed around 00:57 UTC on December 16, 2026. This measures agent effort in a prepared workspace, not human onboarding.

## Reproduce

From the EventGuard root with JDK 21, Maven, Python 3, Git and local Docker, use fresh directories. Inspect upstream before running third-party code. The script refuses a different revision or tracked changes. The comparison requires no upstream write access.

```sh
work=$(mktemp -d)
git clone https://github.com/IsaHaameem/event-driven-order-platform.git "$work/orders"
git -C "$work/orders" checkout --detach 3ffd194e5929caf1f5cdb88262b07ddbcf9a30dc
python3 validation/stage.py "$work/orders" "$work/trial"
(cd "$work/trial" && mvn -B -ntp clean verify -Dit.test=ExternalIT,ExternalManualIT)
```

The first run preceded the compression dependency updates. The external application's own dependency tree is outside the framework dependency review.

## Repeat on the final reactor

A fresh staged checkout with the updated EventGuard compression pins passed both drivers again. EventGuard measured 28.062 s for the trial and 36.67 s for its class. The manual driver measured 21.466 s and 28.27 s respectively. The full second external build took 73 s. Inventory again ended at 497, one reservation of three and one processed marker. The standalone external POM retains its own dependency management. Pinning EventGuard does not certify that application's dependencies.
