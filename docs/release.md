# 0.1.0-alpha readiness checklist

**Decision — hold public distribution.** Build coordinates remain 0.1.0-poc. The parent and library artifacts are candidates. No credentials, signing keys, public tags or published artifacts were created.

## What has been exercised

- [x] Local Java 21 reactor, container controls and [compatibility contract](compatibility.md).
- [x] Automatic and explicit negative controls plus [external explicit validation](external-validation.md).
- [x] Local source and Javadoc generation for the four library modules. Address remaining missing-comment and missing-tag warnings before calling the API stable.
- [x] Direct and transitive Maven runtime license inventory and public OSV review for the four modules. See [dependency notes](dependencies.md).
- [x] Draft metadata, opt-in signing and Central staging configuration. Examples and integration tests set maven.deploy.skip. The release selection must also exclude them.

## Remaining gates

- [ ] Resolve name and ownership. A [Maven Central search](https://central.sonatype.com/search?q=eventguard) returned zero matches in the repository query. An [existing Go project](https://github.com/randodev95/event_guard) uses the name. Search results do not establish trademark clearance. Confirm repository ownership, project name and control of the namespace. The remote ep1401/CommitGuard does not establish ownership of io.github.eventguard.
- [ ] Confirm the public repository URL, contributor metadata, license notices, private vulnerability reporting route and responsible maintainer. Check SCM metadata for every effective POM before release.
- [ ] Select 0.1.0-alpha consistently across reactor POMs, dependency examples and the validation staging script. Review the public Report constructor, new enum constants and functional interface changes. No binary compatibility promise is made for unpublished builds.
- [ ] Tag an immutable candidate after approval. Repeat the full Docker suite and stress profile on that candidate with fixed dependencies. Capture image digests and scan images, plugins and the deployment environment separately.
- [ ] Verify hosted CI on that exact commit. No branch HEAD or Actions run was available for the configured remote at review time. Neither push nor publication was requested.
- [ ] Verify signatures, checksums, dependency convergence and consumer installation from a clean local Maven repository. Validate the Central bundle in the authorized account and obtain separate approval for public release.

## Local packaging only

Run from the root. The first command includes the Docker controls. The second only assembles the intended library files and parent.

```sh
mvn clean verify
jq -se -f .github/check-reports.jq integration-tests/target/eventguard/*.json
mvn -Prelease-files -pl eventguard-core,eventguard-hook,eventguard-junit,eventguard-spring -am package
```

The separate central-staging profile binds GPG signing at verify and configures the [Central publishing plugin](https://central.sonatype.org/publish/publish-portal-maven/) with server ID central and autoPublish disabled. It is inactive in normal builds and CI. If separately authorized to stage, combine both profiles, restrict the reactor as above and use maintainer-managed credentials outside the repository. A deploy would transfer artifacts externally even with autoPublish disabled. No deployment or signing was attempted. Check [Central requirements](https://central.sonatype.org/publish/requirements/) for POM, sources, Javadoc and signatures.
