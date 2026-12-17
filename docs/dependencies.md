# Dependency review

See the [candidate security review](alpha/security.md) for the current SBOM, image and build-tool findings. The following measurements cover Phase 4.

The four library modules use the Boot 4.1.3 parent, Java 21 and JUnit Jupiter 5.14.5. Other relevant pins are in the [matrix](compatibility.md). The core and hook have no runtime dependencies. The JUnit driver and Spring adapter include Kafka client compression libraries.

On December 15, 2026 local time, the first OSV Maven batch query returned six matches among 44 distinct public non-test coordinates. Verified fixed ranges prompted two runtime overrides in the parent and direct runtime declarations in the two consuming modules.

|Dependency|Initial|Pinned|Advisories|
|---|---|---|---|
|at.yawk.lz4:lz4-java|1.11.2|1.11.4|[343h](https://github.com/advisories/GHSA-343h-94h5-c4wr), [gm45](https://github.com/advisories/GHSA-gm45-99xc-r7wv), [mcr4](https://github.com/advisories/GHSA-mcr4-qmvw-px4g)|
|org.xerial.snappy:snappy-java|1.1.10.7|1.1.10.9|[gwq9](https://github.com/advisories/GHSA-gwq9-9ffj-mvrv), [q233](https://github.com/advisories/GHSA-q233-g92q-qxp6), [xqrx](https://github.com/advisories/GHSA-xqrx-qh46-34m7)|

The second 44-coordinate OSV response contained no matches. This is a point-in-time metadata check. It cannot rule out unknown issues, shaded libraries, build tools or image vulnerabilities. Downstream dependency management can override the selected versions. Check the actual consumer dependency tree.

The license plugin generated THIRD-PARTY.txt inventories with no missing-license failure. Metadata included Apache 2.0, MIT, BSD and Eclipse terms and dual-license declarations such as JNA. Review all notices and redistribution obligations before distribution. Dependencies are resolved separately in normal library jars. Example Boot jars include dependencies and are excluded from publishing.

## Repeat with the Phase 5.1 plugins

```sh
mvn -pl eventguard-core,eventguard-hook,eventguard-junit,eventguard-spring -am package \
  org.apache.maven.plugins:maven-dependency-plugin:3.11.0:tree -DoutputType=json -DoutputFile=target/dependencies.json \
  org.codehaus.mojo:license-maven-plugin:2.10.1:add-third-party -Dlicense.excludedScopes=test -Dlicense.failOnMissing=true
mkdir -p target
python3 scripts/dependency-review.py > target/osv-query.json
curl -fsS -H 'Content-Type: application/json' --data-binary @target/osv-query.json \
  https://api.osv.dev/v1/querybatch -o target/osv-results.json
python3 scripts/dependency-review.py target/osv-results.json
```

Inspect the query before sending. It excludes local coordinates and contains public package names and versions only for this reactor. Save the generated trees and results together. The script prints matches for maintainer review.
