# still. — development build 1

Native Android source integration, based on the supplied Gadgetbridge source archive. This is a development snapshot, **not a compiled APK or a hardware-tested release**.

## Baseline and architecture

- Upstream archive commit: `e5507037086e5dd7388a47f731f8ed80f03a1823` (archive metadata), version `2026.11.1`.
- Build the `mainline` flavor. Its package ID is `org.still.companion` and version suffix is `-still-dev.1`. The internal Gadgetbridge Java/Kotlin namespace, database, BLE transport, device coordinators, services and legacy activities are retained. The separate upstream Bangle.js variant retains its original launcher and network-permission declarations; it is not the private still. build.
- `app/src/main/java/org/still/companion/StillActivity.kt` is the new launcher; `StillApp.kt` is the Compose UI, `Domain.kt` is the presentation model, and `GadgetbridgeRepository.kt` maps the existing backend. No independent Bluetooth connection or second database is introduced.
- The entire original upstream source and license notices are retained, with a small set of integration edits. The archive is an upstream snapshot, not a Git clone; initialize a local Git repository or apply the accompanying patch to an exact upstream checkout to retain history. Do not invent a Git commit or reset an existing checkout.

## Build and install

1. Extract the source archive. Open the `gadgetbridge` directory in an Android Studio version compatible with the supplied Android Gradle plugin. Install JDK 21, the Android SDK requested by the project's `compileSdk` (API 37, minor API 0), platform tools, and allow Gradle/Maven dependency downloads. The supplied wrapper requests Gradle 9.9.1; the source catalog uses AGP 9.4.1 and Kotlin 2.4.21. These are the versions in the uploaded source, not a newly verified working toolchain. Do not downgrade them casually.
2. From the project root, run `./gradlew :app:assembleMainlineDebug` (Windows: `gradlew.bat :app:assembleMainlineDebug`). If execution permissions were lost during extraction, run `chmod +x gradlew` or use `bash gradlew`. Select `mainlineDebug` in Android Studio.
3. If successful, find the debug APK in `app/build/outputs/apk/mainline/debug/` and install with `adb install -r <path-to-apk>`. Debug signing is for local testing, not distribution. A release requires a private signing key and additional privacy, licensing and device testing.
4. Open still., go to Device > Pair a watch. Use the existing discovery and authentication screens. The development plan describes the one-time Zepp provisioning/authentication-key step. Never paste the key into issue reports or source code. If migrating from upstream, use an explicit local backup/restore flow; this build cannot read another app's private data directly. Do not reset or unpair a working watch solely to test this build.
5. The supplied ZIP has empty `external/jerryscript` and `external/fossil-hr-gbapps` submodule directories. If a build task needs them, obtain the exact pinned submodules from a checkout of the upstream commit (`git submodule update --init --recursive`). The archive does not contain their contents or Git history. Do not replace them with arbitrary latest revisions.

## What is implemented in source

| Area | State |
| --- | --- |
| Branding | Unique mainline package, still. launcher, adaptive icon, forest theme and connection-status notification icon |
| Today | Date navigation, timestamped latest HR, HR chart with gaps, resting HR, step intervals, HRV, sleep duration and stages, SpO2, respiratory rate, missing/unsupported/error states |
| History | Week/month/year rolling windows; daily latest resting HR, HRV, SpO2, respiration, and longest sleep session per wake date; period mean over recorded days; no invented values |
| Device | Existing device list and state, battery, sync/reconnect commands routed to the original service, discovery/settings/data management/app settings links and fallback navigation for other functions |
| Weather | Local cached weather card with forecast timestamp, Celsius, missing/stale state; no new fetcher |
| Privacy | Mainline manifest removes network and helper permissions; helper binding checks permission; inherited allowBackup=false and explicit automatic extraction exclusions; silent private connection channel; no new network path |
| Feature retention | Existing device-specific settings, notifications, alarms, installers, integrations, backups and other device support remain in upstream code and are accessible through existing controls. The new groups are navigation, not new implementations of these settings. |

## Aggregation choices and limitations

- Day ranges follow the local time zone and use half-open epoch ranges. Activity timestamps are seconds; standalone time samples are milliseconds. Daily steps are summed from valid interval records excluding not-worn samples; duplicate/conflicting timestamps are handled conservatively. Compare totals against upstream on real hardware before relying on them.
- HR is the latest recorded activity sample for the selected day, not a live sensor reading. The 24-hour chart deliberately leaves gaps. HRV, resting HR, SpO2 and respiration use valid latest samples; history selects the latest per day. These are **not clinical measures** or official daily averages. HRV availability depends on the coordinator/device; respiration may be sleep-only. Capability declarations are not proof that this firmware reports the metric.
- Sleep duration uses the longest upstream session ending on each local date; naps and separate shorter sessions are excluded. This is a deliberate provisional definition of Last night, not necessarily Zepp's sleep-day definition. Upstream providers may synthesize some sleep-stage intervals; the UI labels them provider estimates and does not invent new stages. Unknown stages are not assigned a color.
- Skin temperature deviation remains unverified (an absolute temperature cannot be relabeled as deviation). Heart-rate and step period charts, last-successful-sync timestamps, custom metric visibility, detailed native settings, watchface, new CSV/JSON export, encryption of existing keys, permission-by-feature and full parity are still pending. Legacy exports can contain sensitive data; treat them accordingly.
- Weather payload compatibility with Breezy Weather has not been tested. The existing generic receiver and actions remain, but external senders targeting the original application ID must support the new target. Forecast provider identity is not included in the existing cached spec. External weather input validation/security remains upstream behavior and needs an audit.
- The mainline Pebble content provider now has a package-scoped authority (`<applicationId>.pebble.provider`) to prevent an install conflict with original Gadgetbridge. Pebble clients using the old authority need explicit migration. Other hardcoded integration contracts, exported components and package identity still require testing. Internet Helper-dependent features will be unavailable in the private mainline build; this is intentional. No cloud backup is introduced, but the upstream permission, secret storage, optional integrations and export code have not received a full security audit. Manifest checks here are source checks, not merged-APK verification.
- The existing foreground service stays in place. Android may still show a system foreground-service indicator. Upstream settings and optional notification forwarding are retained; they have not been comprehensively redesigned or audited. Do not assume every optional feature is opt-in yet.

## Verification performed in this environment

- PASS: pure Kotlin domain checks: local-day DST boundaries, missing vs zero values, invalid HR sentinel, duplicate/conflicting timestamps, gaps/decimation and reading invariants (`bash still-tests/run-domain-checks.sh`, requires Kotlin CLI and Java).
- PASS: parsed newly added XML resources and source manifests; checked original no-INTERNET marker, mainline helper-permission removal, backup flag, one mainline launcher, separate Bangle.js launcher, and no standalone preview.
- BLOCKED: actual `:app:assembleMainlineDebug` failed before compilation because DNS could not resolve `services.gradle.org` for the Gradle wrapper download. This environment also has no Android SDK configured. The Compose UI and repository code have not been compiled against Android or run on a device. No APK, screenshots, runtime test, or signed release is claimed.
- BLOCKED: Active 2 firmware/connection, battery consumption, synchronized data parity, Breezy Weather, package coexistence, and Android permission/notification behavior cannot be validated without a build and physical hardware. See the original development plan and UI reference for all unchecked milestones.

## Next validation on a phone

Start with a clean `mainlineDebug` install. Confirm startup and permission flow, pair an already-provisioned Active 2, test synchronization with internet blocked, compare the displayed day and trends against upstream, test screen-off/reboot/reconnect, and check Android notification settings. Then test exports/restores, weather delivery, settings acknowledgement, and supported installers with the existing screens before replacing them. Do not distribute as a stable release until M0/M1/M2 acceptance checks pass.

The upstream AGPLv3-or-later license and artwork license remain in the root. Preserve attribution and corresponding source obligations when distributing binaries.
