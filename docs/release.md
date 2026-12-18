# 0.1.0-alpha release checklist

**No-go for public distribution.** This local candidate is available for controlled evaluation. Read the [verification](alpha/verification.md), [security assessment](alpha/security.md), [identity recommendation](alpha/identity.md) and [release notes](alpha/notes.md).

## Exercised locally

- [x] Full regression suite and all 16 scenario reports on the [frozen reactor](alpha/manifest.json).
- [x] [Standalone installation](alpha/consumer.md) with an empty Maven repository and protected and unsafe controls.
- [x] Parent and four library POMs, project and SCM links, license metadata, thin jars, sources and Javadoc. Examples and integration tests are excluded.
- [x] [Checksum comparison](alpha/SHA256SUMS) across local builds, [CycloneDX inventory](alpha/bom.json), runtime license metadata and vulnerability review.
- [x] Earlier Phase 5.1 disposable-key rehearsal only. The final candidate remains unsigned.

## Reproduce the candidate

Use the [offline worker contract](alpha/isolation.md), a preloaded Maven cache, JDK 21, Maven 3.9, Python 3, jq and Docker. Use [release-tools.sh](../scripts/release-tools.sh) during trusted provisioning and source its env file in every build and signing shell. It verifies Eclipse Temurin 21.0.13.1+2 and Maven 3.9.10, sets the Javadoc locale, encoding and UTC timezone. Use the [quick start](alpha/quick-start.md) for local image preparation. Require all 17 checksums, including Javadoc. Build timestamps are fixed and Javadoc excludes generation timestamps.

```sh
set -e
work=$(mktemp -d)
python3 scripts/freeze.py "$work/source"
cmp "$work/source/manifest.json" docs/alpha/manifest.json
mvn -o -B -ntp clean verify
python3 scripts/check-evidence.py
releaseModules=eventguard-core,eventguard-hook,eventguard-junit,eventguard-spring
mvn -B -ntp -Prelease-files -pl "$releaseModules" -am clean install
python3 scripts/check-release.py > "$work/first"
(cd "$work/source" && mvn -B -ntp -Prelease-files -pl "$releaseModules" -am clean verify)
checker="$PWD/scripts/check-release.py"
(cd "$work/source" && python3 "$checker") > "$work/second"
diff -u "$work/first" "$work/second"
diff -u docs/alpha/SHA256SUMS "$work/first"
```

Investigate differences before approval. Re-run the [consumer steps](alpha/consumer.md). Rebuild the SBOM with the same module selection and compare component IDs, hashes and relationships. Generation metadata can vary.

```sh
mvn -B -ntp -Prelease-files -pl "$releaseModules" -am clean package \
  org.cyclonedx:cyclonedx-maven-plugin:2.9.3:makeAggregateBom \
  -DincludeTestScope=false -DoutputFormat=json -DincludeBomSerialNumber=false
```

## Maintainer sequence

### 1. Decide release risk

The architecture and restricted native Linux scope are approved. Do not publish the local container image. Review the [recipe maintenance and licensing conditions](../packaging/kafka/README.md). Review the [prioritized register](alpha/decision-summary.md), including the local-only distribution constraint, the 26 high findings and the unrated reaper advisory. Resolve every remaining row. Record owner, revision, digest, evidence and expiry for any exceptions. Confirm engine patch status, helper provenance limits, licenses, notices and Javadoc warnings. Have another maintainer reproduce the consumer and compare all unsigned hashes. The earlier stress benchmark covers a different revision.

### 2. Confirm identity and reporting

1. Confirm EventGuard branding and the ep1401 account. Sign in to the [Central Portal namespaces page](https://central.sonatype.com/publishing/namespaces) with the intended GitHub identity. Check for verified publishing access to **io.github.ep1401**, covering **io.github.ep1401.eventguard**. Repository ownership alone is insufficient.
2. If absent, follow [Sonatype namespace verification](https://central.sonatype.org/register/namespace/). Request the personal namespace. If prompted, the account owner creates a temporary public repository named with the portal's verification value, verifies ownership in the portal, then removes only that temporary repository. Never publish a deployment token. Resolve ownership conflicts with Sonatype before proceeding.
3. Enable and test GitHub private vulnerability reporting under repository security settings. Assign a responder and update [SECURITY.md](../SECURITY.md) when the route works. The public API returned disabled during this review. Any tracked changes require a new approved SHA.

### 3. Verify the exact source on GitHub

1. Record the full reviewed commit from `git rev-parse HEAD` and require an empty `git status --porcelain`. Configure the **alpha-review** environment with required reviewers, restricted to main, without signing or publishing credentials. Confirm availability of the [Ubuntu ARM64 hosted runner](https://docs.github.com/en/actions/reference/runners/github-hosted-runners).
2. Obtain explicit push approval. Push the reviewed branch, review the PR dependency check and normal verification, then confirm the exact main SHA. A merge or squash can change it. Review the resulting tree, checksums and revision before dispatch. Never force-update main or an existing tag.
3. On GitHub select Actions → Verify alpha candidate → Run workflow → main. Supply the full main SHA as revision and `verify-0.1.0-alpha` as confirm. Review the pending environment request. The [workflow](../.github/workflows/alpha.yml) checks the SHA before checkout and again after checkout. It cannot sign, tag or deploy.
4. Require every applicable release check to pass. Preserve the run URL, head SHA, manifest match, 82 passing regression tests, 16 evidence reports, eight rejected corruptions, both external controls and same-run reproducibility for 17 artifacts. The reusable hosted job compares every file with SHA256SUMS. Require a successful [Linux isolation and cleanup check](alpha/isolation.md) in the same job. The dependency-review job runs only for pull requests.

### 4. Authorize signing and tagging

Use the approved SHA in a pristine detached checkout on an isolated signing host. Keep the primary key offline, secure revocation material separately and use an expiring hardware-backed signing subkey with GnuPG agent and interactive pinentry. Confirm the primary and signing fingerprints independently. Publish only the public verification key through a [Central-supported keyserver](https://central.sonatype.org/publish/requirements/gpg/). Verify retrieval from a clean keyring. Never put key material, passphrases or tokens into this checkout, shell history, debug logs or CI.

Run in Bash after setting APPROVED_SHA and SIGNING_FINGERPRINT to the reviewed commit and public signing fingerprint. Preload reviewed build tooling. Use the same JDK and Maven as the recorded checksum build.

```bash
set -euo pipefail
test "$(git rev-parse HEAD)" = "${APPROVED_SHA:?}"
test -z "$(git status --porcelain)"
releaseModules=eventguard-core,eventguard-hook,eventguard-junit,eventguard-spring
work=$(mktemp -d)
mvn -B -ntp -Dgpg.bestPractices=true -Dgpg.keyname="${SIGNING_FINGERPRINT:?}" \
  -Prelease-files,sign -pl "$releaseModules" -am clean verify
python3 scripts/check-release.py > "$work/signed-inputs"
diff -u docs/alpha/SHA256SUMS "$work/signed-inputs"
while read -r sum file; do
  case "$file" in
    pom.xml) sig=target/eventguard-parent-0.1.0-alpha.pom.asc ;;
    */pom.xml) module=${file%/pom.xml}; sig="$module/target/$module-0.1.0-alpha.pom.asc" ;;
    *) sig="$file.asc" ;;
  esac
  gpg --status-fd 1 --verify "$sig" "$file" > "$work/status"
  grep -Fq "[GNUPG:] VALIDSIG $SIGNING_FINGERPRINT " "$work/status"
done < docs/alpha/SHA256SUMS
```

Require five matching POM and twelve jar signatures, valid non-revoked keys and exact unsigned bytes. Investigate any missing signature or warning. After separate tag approval create a signed annotated tag with `git tag -s -u "$SIGNING_FINGERPRINT" -m 'EventGuard 0.1.0-alpha' v0.1.0-alpha "$APPROVED_SHA"`. Run `git verify-tag v0.1.0-alpha` and confirm `git rev-parse 'v0.1.0-alpha^{}'` equals the approved SHA. Publishing the tag requires explicit push authority. Do not reuse a published version.

### 5. Stage only after separate upload authorization

1. Generate an [expiring Portal user token](https://central.sonatype.org/publish/generate-portal-token/) under the verified account. Keep its username and password in a secret manager. Supply them only via a private, temporary Maven settings file outside the repository with server ID **central** and mode 0600. Set CENTRAL_SETTINGS to the path only. Keep it out of caches and reports. Never use Maven debug logging.
2. Review the effective [Central plugin](https://central.sonatype.org/publish/publish-portal-maven/) configuration, module selection, namespace and **autoPublish=false**. The following command uploads externally and signs again. It is for the authorized operator only.

```bash
mvn -B -ntp -s "${CENTRAL_SETTINGS:?}" -Dgpg.bestPractices=true \
  -Dgpg.keyname="${SIGNING_FINGERPRINT:?}" -Prelease-files,sign,central-staging \
  -pl "$releaseModules" -am clean deploy
```

3. Record the deployment ID. Wait for VALIDATED in the Portal. Confirm only the parent and four intended library coordinates are staged. Use [manual deployment testing](https://central.sonatype.org/publish/publish-portal-api/#manually-testing-a-deployment-bundle) to retrieve staged files into a new cache. Compare all 17 unsigned files against SHA256SUMS and reverify the staged signatures against the approved fingerprint. Transfer only reviewed artifacts to the isolated worker and rerun the independent consumer offline without credentials or local reactor installs. Drop the deployment on any discrepancy. Remove temporary settings and revoke the token after the session.

### 6. Publish only after final human approval

Review the exact deployment ID, tag, hosted run, risk decisions, checksums, signatures and staged consumer results. An authorized maintainer selects **Publish** for that deployment in the Portal. After release, retrieve all artifacts from Maven Central into a fresh cache, verify checksums and signatures and run both controls again. Release the approved Git tag and [public notes](alpha/notes.md) only with permission. Link the [quick start](alpha/quick-start.md) and [feedback form](alpha/feedback.md). Preserve approvals and exception review dates privately.
