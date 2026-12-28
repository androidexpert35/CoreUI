# Verifying CoreUI

Use JDK 21, the checked-in wrapper and Android SDK 37.2. Set ANDROID_HOME
or configure local.properties. Use a dedicated test emulator or device. The
instrumentation tasks install and remove test packages. If several devices
are connected, select the test device with ANDROID_SERIAL.

## Local build and consumer

```sh
./gradlew :coreui:testDebugUnitTest :coreui:lintRelease :sample:testDebugUnitTest :sample:assembleRelease
./gradlew :coreui:connectedDebugAndroidTest :sample:connectedDebugAndroidTest
./gradlew :coreui:publishReleasePublicationToVerificationRepository
./gradlew -p verification/consumer assembleDebug
```

The verification publication writes only to `build/verification-repo`. The
standalone consumer resolves the CoreUI group exclusively from that directory
and declares only the CoreUI dependency. Keep its plugin versions independent
from the producer. This catches accidental dependencies on the sample classpath.
AGP 9.1 may warn about compile SDK 37.2 in this compatibility fixture.

Build `:coreui:assembleRelease` in separate checkouts of 7136744 (v1.0.5
production sources) and 633d18e (v1.1.0). Run both checks against the same
candidate. Keep each baseline that introduced public APIs.

```sh
python verification/check_abi.py ../baseline/coreui/build/outputs/aar/coreui-release.aar coreui/build/outputs/aar/coreui-release.aar
python verification/check_abi.py ../baseline-110/coreui/build/outputs/aar/coreui-release.aar coreui/build/outputs/aar/coreui-release.aar
```

This checks public and protected JVM descriptors, including Kotlin default
argument bridges. It does not check Kotlin source behavior, nullability,
generic metadata or every compiler-generated member. Review source changes
and run the consumer and device tests in addition to this check.

## Measuring a release-like app

The benchmark variant accepts only the 1,000 and 10,000 row fixtures.
Run refresh1000Rows and refresh10000Rows separately from the original refresh.
They skip the simulated 650 ms wait and check the visible catalog before measuring.
Do not compare the simulated and zero-delay fixtures as equivalent workloads.

Use an unlocked physical device with stable temperature, a fixed refresh rate
and consistent network and charging conditions. The benchmark build uses R8,
resource shrinking, debug signing and shell profiling. Neither the profiling
manifest nor debug signing is applied to the release build.

```sh
./gradlew :benchmark:connectedBenchmarkAndroidTest
```

The harness performs five cold starts and twenty list refreshes. The refresh
case waits for a new catalog revision on each successful reload. Its test tag
is independent of the device language and the duration of the loading state.
Keep the same device, OS, font scale, orientation and screen size across runs.
Collect JSON and Perfetto traces under `benchmark/build/outputs`. Compare
startup and frame percentiles across several runs against a pinned baseline.
Use an emulator only to validate the harness. Never publish emulated timings
as performance guarantees.

For adoption testing, compare otherwise equivalent host builds with and
without CoreUI. Record minified APK and DEX sizes, dependency resolution,
startup, frame overruns and retained ViewModels after repeated navigation.
Include manual TalkBack, large text, split screen, Italian and RTL checks.
Do not infer app download size from a dependency archive. Revisit artifact
splitting only after measuring the cost in independent host applications.

## Releasing

Follow the [dependency verification rehearsal](dependency-verification.md) before
enforcing new checksums in CI.

1. Confirm a clean consumer build, device matrix, binary comparison and
   advisory review. Review dependency licenses and the resolved runtime
   inventory attached to the workflow. Review all changes to the ABI baseline.
2. Update `coreuiVersion` to a stable numeric version and update the change
   log, installation example and badge in the release commit.
3. Tag exactly the approved commit with the corresponding v-prefixed version.
   Only matching tags can publish. Ordinary branch pushes run verification
   with read access. Only the publish job has package write permission.
4. Verify the GitHub Packages download and build provenance against the
   release AAR. Use a read-only token for consumers, supplied through user
   Gradle properties or a CI secret store. Never check it into the repository.

For a corporate mirror, proxy only `com.tony.coreui` from GitHub Packages
in the organization's repository manager. Store its read-only credentials in
the proxy. Limit the Gradle mirror repository to that group and use Google
and Maven Central for their respective dependencies. Test a new cache with
no developer-specific tokens. Maven Central is not a configured publishing
target in this repository.
