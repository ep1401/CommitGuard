# Run the two receipts controls

Start from the reviewed checkout root. Use Java 21, Maven 3.9, jq and a fresh Linux ARM64 VM with a dedicated local Docker daemon. Use trusted code and synthetic data only. Read the [worker requirements](isolation.md) first. The example builds from source without requiring a public release.

Use Docker Buildx with a containerd-backed image store, curl, shasum, OpenSSL and jq. Review the [local Kafka build](../../packaging/kafka/README.md). Never push the derivative.

1. During trusted provisioning, preload the pinned images and Maven cache. Use Bash and keep this shell open.

```bash
set -eu
work=$(mktemp -d)
scripts/release-tools.sh "$work/tools"
source "$work/tools/env"
scripts/build-kafka.sh "$work/kafka.tar"
docker load -i "$work/kafka.tar"
repo="$work/m2"
mkdir "$work/receipts"
cp -R validation/consumer/src validation/consumer/pom.xml "$work/receipts/"
while read -r name image; do
  if [ "$name" != kafka ]; then docker pull "$image" </dev/null; fi
  docker image inspect "$image" --format '{{.Id}}' </dev/null
done < docs/alpha/images.txt
mvn -B -ntp -Dmaven.repo.local="$repo" -Prelease-files \
  -pl eventguard-core,eventguard-hook,eventguard-junit,eventguard-spring -am clean install
(cd "$work/receipts" && mvn -B -ntp -Dmaven.repo.local="$repo" -DskipTests clean verify)
```

2. Apply and verify the [worker firewall](isolation.md). Remove external access and credentials. Check that Docker has no other workloads. Leave Ryuk enabled and keep both entries in the supplied testcontainers.properties.

3. Run the independent consumer offline and inspect the reports.

```bash
cd "$work/receipts"
mvn -o -B -ntp -Dmaven.repo.local="$repo" clean verify
jq '{mode, result, actual: .evidence.actual, exit: .evidence.death.exit, recovered: .offsets.recovered}' target/eventguard/*.json
```

Expect two successful JUnit tests. Mode true must report PASSED with one receipt totaling 25. Mode false must report INVARIANT_VIOLATION with two totaling 50. Each should show exit 137 and recovered offset 1. A missing report, wrong outcome or cleanup failure invalidates the run. Check the [troubleshooting guide](../troubleshooting.md), destroy the disposable worker and share only [redacted feedback](feedback.md).
