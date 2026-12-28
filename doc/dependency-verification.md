# Dependency verification rehearsal

Use an isolated checkout of the candidate. Keep the two Gradle roots separate.
The consumer resolves the locally published AAR, so build it after the root project.
Do not enable a newly generated trust list in the development or publishing checkout.

## Pilot

Run these commands from the disposable repository root. Start from known-good caches.
Keep the metadata and failure reports as private review artifacts.

```sh
rtk gradlew --write-verification-metadata sha256 :coreui:assembleRelease :coreui:publishReleasePublicationToVerificationRepository
rtk gradlew -p verification/consumer --write-verification-metadata sha256 assembleDebug
rtk gradlew --dependency-verification strict :coreui:assembleRelease
rtk gradlew -p verification/consumer --dependency-verification strict assembleDebug
```

Check both gradle/verification-metadata.xml files. Compare coordinates, repository,
licenses and SHA-256 values with independent publisher data. Re-fetch high-impact
artifacts directly from the publisher and compare the bytes. Review changes in
plugins, classifiers, platform variants and transitive dependencies separately.
Keep locally produced candidate checksums out of permanent external trust decisions.

For a negative control, save the original XML in the disposable checkout, substitute
an incorrect expected checksum for one known resolved plugin JAR, then run strict
verification again. Require a checksum failure for that exact coordinate. Restore
the XML even on failure. Do not modify a shared cache. Repeat for the consumer.

For a fresh-cache replay pass `-g <empty-directory>` and `--rerun-tasks` to both
strict commands. Use a second clean CI environment for the full release task set.
Preserve unexpected failures for investigation rather than regenerating checksums.

## Before enforcement

- Verify checksums and provenance for every artifact admitted to the trust list.
  Document exceptions with an owner, narrow scope and expiry.
- Include sample, benchmark, lint, test, publishing and historical baseline builds.
  Verify both required Android API levels. Check the current dependency review
  results and triage advisories with version, reachability and mitigation.
- Run the negative control and a clean positive build in CI. Check the resolved
  release runtime inventory, licenses, locked action revisions, wrapper checksum,
  token scope and permissions. Review all metadata as a separate security change.
- Promote the reviewed files together. Keep the previous approved files for rollback.
  A remote publication and its attestation require a separate release decision.

## Advisory and publisher review on 2026-12-28

All 1,197 external artifacts in both candidates (root and consumer) matched bytes
downloaded separately from Google, Maven Central or the Gradle plugin portal. Zero
mismatches. The other two entries are the locally built CoreUI AAR and module file.
The candidates come from Windows, so Linux classifiers and other CI-only files are
not covered. A match proves the publisher serves the same bytes, not that they are safe.

An OSV query over 700 coordinates found none affected among the 108 release runtime
coordinates. 27 coordinates used only by build tools are affected (Netty, Bouncy Castle,
Guava, jose4j, jdom2, httpclient, commons-lang3, okio, wire and the Kotlin Gradle plugin).
They arrive through the Android, Kotlin and benchmark plugins and are not in the AAR or
its POM. Mitigation is to update those plugins. Repeat the query before each release.

## Rehearsal at c775c98

Offline bootstrap covered 761 root artifacts and 738 consumer artifacts. Wrong
checksums for the Android Gradle plugin JARs 9.5.3 and 9.1.0 were rejected by
their respective builds. Both original JARs matched independent Google downloads.

A fresh Gradle home revealed six missing metadata records during configuration.
Full resolution added 56 root and 23 consumer entries, with zero changed or removed
checksums. All 79 additions matched separate downloads from the upstream repositories.
This tests reproducibility. It does not establish trust in every pre-existing entry.
The local candidate files are under build/verification-pilot-c775c98 and are
intentionally outside version control. Recreate them from this guide on another host.
