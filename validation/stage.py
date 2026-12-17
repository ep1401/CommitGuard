"""Prepare a disposable Maven reactor. Does not edit or build in the upstream checkout."""
import shutil
import subprocess
import sys
from pathlib import Path

upstream, dest = map(lambda path: Path(path).resolve(), sys.argv[1:])
revision = subprocess.check_output(["git", "-C", upstream, "rev-parse", "HEAD"], text=True).strip()
if revision != "3ffd194e5929caf1f5cdb88262b07ddbcf9a30dc":
    raise SystemExit("Inspect and pin the expected MIT revision first")
if subprocess.check_output(["git", "-C", upstream, "status", "--porcelain"]):
    raise SystemExit("Use a clean upstream checkout")
subprocess.run([sys.executable, "scripts/freeze.py", dest], check=True)
app = dest / "external"
shutil.copytree(upstream / "inventory-service", app, ignore=shutil.ignore_patterns("target", ".mvn"))
shutil.copy(upstream / "LICENSE", app)
pom = dest / "pom.xml"
pom.write_text(pom.read_text().replace("<module>integration-tests", "<module>external</module>\n    <module>integration-tests"))
pom = app / "pom.xml"
pom.write_text(pom.read_text().replace("<java.version>25", "<java.version>21").replace("<dependencies>", """<dependencies>
        <dependency>
            <groupId>io.github.ep1401.eventguard</groupId>
            <artifactId>eventguard-hook</artifactId>
            <version>0.1.0-alpha</version>
        </dependency>""", 1))
listener = next((app / "src/main/java").rglob("OrderCreatedEventListener.java"))
text = listener.read_text().replace('topics = "order.created.v1"', 'topics = "${RUN_ID}", groupId = "${RUN_ID}"')
text = text.replace("OrderCreatedEventV1 event) {", "org.apache.kafka.clients.consumer.ConsumerRecord<String, OrderCreatedEventV1> record) throws Exception {")
listener.write_text(text.replace("reservationService.handle(event);", """reservationService.handle(record.value());
        io.github.eventguard.Checkpoint.afterCommit(record.topic(), record.partition(),
                record.offset(), record.key(), java.util.UUID.randomUUID());"""))
(app / "src/main/resources/application-eventguard.properties").write_text("""spring.kafka.consumer.properties[group.protocol]=classic
spring.kafka.consumer.properties[session.timeout.ms]=10000
spring.kafka.consumer.properties[heartbeat.interval.ms]=2000
spring.kafka.consumer.value-deserializer=org.springframework.kafka.support.serializer.JacksonJsonDeserializer
spring.kafka.producer.value-serializer=org.springframework.kafka.support.serializer.JacksonJsonSerializer
""")
tests = dest / "integration-tests/src/test/java/io/github/eventguard"
shutil.copy("validation/ExternalIT.java", tests)
manual = (tests / "ManualIT.java").read_text().replace("class ManualIT", "class ExternalManualIT")
manual = manual.replace("Points.Database", "ExternalIT.Database").replace("Points read", "ExternalIT.Effect read")
manual = manual.replace("creditedOnce()", "appliedOnce()").replace('order, "7"', 'order, ExternalIT.VALUE')
manual = manual.replace("../examples/rewards-test/target/rewards-test.jar", "../external/target/inventory-service-0.0.1-SNAPSHOT.jar")
(tests / "ExternalManualIT.java").write_text(manual)
