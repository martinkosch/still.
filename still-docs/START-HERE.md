# still. — development build 5.8

Native Android source integration, based on the supplied Gadgetbridge source archive. A **local debug APK was built, statically verified, and smoke-tested without a watch on a Pixel 6 / Android 17 on 2026-12-01**. Watch testing and release signing remain pending; this is a development candidate.

## Local build environment

Use the isolated Linux Docker workflow in [README-still.md](../README-still.md#local-isolated-build-and-phone-test): `bash tools/android/run image`, `check`, `debug`, and `test`. It keeps the JDK/SDK in the image and caches, signing state, and portable host ADB under the ignored `.build-env/` directory. The app explicitly pins Build Tools 37.0.0; the SDK platform package is `platforms;android-37.0`. No IDE or emulator is required. The existing upstream `.devcontainer` is separate and is not used.

The verified APK is `app/build/outputs/apk/mainline/debug/app-mainline-debug.apk`, package `org.still.companion`, version `2026.11.1-still-dev.5.8` / 274. Actual APK verification checks signature, alignment, decoded manifest, launcher, selected component/permission rules, and packaged extraction XML. Evidence is under `app/build/still-verification/`; build and test logs are under `.build-env/logs/`. A debug build is signed with the persistent development key, not a release key. Android unit tests passed: 2,870 passed, 39 existing disabled/fixture-dependent cases skipped, zero failures. This includes eight resource cases on API 24/27/35. Lint passed with the existing baseline; 1,198 warnings remain. The local summary is `app/build/still-verification/local-build.json`.

For phone testing, use `bash tools/android/phone setup`, then `devices`, `install`, and `launch`. Enable and authorize USB debugging first. Choose **Browse app** to begin without a watch. The phone wrapper keeps its own ADB server on port 5038, device keys under `.build-env/device/.android/`, and retains app data during compatible updates. On the Pixel 6 / Android 17, installation, launch, Today/History/Device no-watch states, App settings/back navigation, background/resume, and a cold restart passed. The installed APK checksum matches the verified file. Exit history showed only the intentional force-stop used by the restart test. Phone captures are local under `.build-env/phone/`; watch, recorded-data, permission-denial, rotation, and large-font validation remain outstanding.

The five native faces and separate Dashboards mini-program also compile with official Zeus 1.10.3 as of 2026-12-02. Use the separate [isolated watchface workflow](../README-still.md#local-isolated-watchface-build). Its offline host tests pass (30 face cases and 160 dashboard scenarios); structural archive verification and SHA-256 inventories are under `still-watchface/dist/`. No watch or simulator execution is established, and the custom weather/HRV private snapshot transport remains unfinished.

The subsequent [offline bridge preparation](../still-watchface/docs/BRIDGE-PROTOCOL.md) adds an application sender/receiver, an injected phone link interface, fixed-path file replacement and persisted replay/freshness checks. Targeted Android tests and seventeen watch-side host cases pass, including three Kotlin/JavaScript packet exchanges. Dashboards was rebuilt and structurally verified. The concrete authenticated Zepp messaging adapters, real filesystem behavior, data-source acceptance and sync UI remain pending. The existing phone-tested APK predates these inactive Android source additions; no new phone installation is claimed.

The increment notes below retain their original pre-build status and test history; this local verification supersedes their statements that no Android APK or watchface ZAB has been compiled.

## Baseline and architecture

- Upstream archive commit: `e5507037086e5dd7388a47f731f8ed80f03a1823` (archive metadata), version `2026.11.1`.
- Build the `mainline` flavor. Its package ID is `org.still.companion` and version suffix is `-still-dev.5.8` (mainline versionCode 274). The internal Gadgetbridge Java/Kotlin namespace, database, BLE transport, device coordinators, services and legacy activities are retained. The separate upstream Bangle.js variant retains its original launcher and network-permission declarations; it is not the private still. build.
- `app/src/main/java/org/still/companion/StillActivity.kt` is the new launcher; `StillApp.kt` is the Compose UI, `Domain.kt` is the presentation model, and `GadgetbridgeRepository.kt` maps the existing backend. No independent Bluetooth connection or second database is introduced.
- The entire original upstream source and license notices are retained, with a small set of integration edits. The archive is an upstream snapshot, not a Git clone; initialize a local Git repository or apply the accompanying patch to an exact upstream checkout to retain history. Do not invent a Git commit or reset an existing checkout.

## Build and install

1. Extract the source archive. Open the `gadgetbridge` directory in an Android Studio version compatible with the supplied Android Gradle plugin. Install JDK 21, the Android SDK requested by the project's `compileSdk` (API 37, minor API 0), platform tools, and allow Gradle/Maven dependency downloads. The supplied wrapper requests Gradle 9.9.1; the source catalog uses AGP 9.4.1 and Kotlin 2.4.21. These are the versions in the uploaded source, not a newly verified working toolchain. Do not downgrade them casually.
2. From the project root, run `./gradlew :app:assembleMainlineDebug` (Windows: `gradlew.bat :app:assembleMainlineDebug`). If execution permissions were lost during extraction, run `chmod +x gradlew` or use `bash gradlew`. Select `mainlineDebug` in Android Studio.
3. If successful, find the debug APK in `app/build/outputs/apk/mainline/debug/` and install with `adb install -r <path-to-apk>`. Debug signing is for local testing, not distribution. A release requires a private signing key and additional privacy, licensing and device testing.
4. Open still. and use Pair a watch on the first-run screen, or go to Device > Pair a watch. Use the existing discovery and authentication screens. The development plan describes the one-time Zepp provisioning/authentication-key step. Never paste the key into issue reports or source code. If migrating from upstream, use an explicit local backup/restore flow; this build cannot read another app's private data directly. Do not reset or unpair a working watch solely to test this build.
5. The supplied ZIP has empty `external/jerryscript` and `external/fossil-hr-gbapps` submodule directories. If a build task needs them, obtain the exact pinned submodules from a checkout of the upstream commit (`git submodule update --init --recursive`). The archive does not contain their contents or Git history. Do not replace them with arbitrary latest revisions.

## Dev 5.8 — integration handoff

See [integration notes and ordered real-device checklist](DEV5.8-INTEGRATION.md). These supersede older watchface/build and weather instructions where they conflict. The exact v0.2.8 collection is in `still-watchface/`; phone-side snapshot encoding is implemented, not watch delivery. No new uploader.

## Dev 5.7 — six recorded-data notification metrics

See [notification notes](DEV5.7-NOTIFICATION.md) and [browser preview](notification-dev5.7.html). Steps, intensity minutes, battery, daily PAI, completed workout elapsed minutes and resting heart rate. No added sleep dependency, sensor polling or service.

## Dev 5.6 — daily activity notification

See [notification notes](DEV5.6-NOTIFICATION.md) and [browser preview](notification-dev5.6.html). Replaces the mainline connection notification, uses the same service/channel/ID, no added home widgets. Missing or unsupported all-day fields are omitted. Android rendering and Active 2 coverage still need verification.

## Dev 5.4 — scientific references

See [reference notes](DEV5.4-REFERENCES.md) and [current interactive mockup](mockup-dev5.4.html). Profile review is optional, uses existing Gadgetbridge profile settings and never silently uses default demographics. Metric details offer published evidence context; expandable Vitals rows show matching overnight trends and personal bands. Export schema 4 remains unchanged. Native compilation and hardware verification remain outstanding.

## Dev 5.3 — health insights

See [health insight notes](DEV5.3-INSIGHTS.md) and [previous interactive mockup](mockup-dev5.3.html). Vitals loads its 28-day reference only when expanded. New recorded sleep, skin temperature, fitness and activity fields appear only when data is available. Export schema 4 adds the five daily metrics while preserving existing fields. No Android build is claimed.

## Dev 5.2.7 — corrections only

See [bug-fix notes](DEV5.2.7-FIXES.md) and [previous interactive mockup](mockup-dev5.2.7.html). Existing screens, features, controls, export schema and privacy architecture retained. No Android build is claimed.

## Dev 5.2.6 — workout history and stress

See [DEV5.2.6-WORKOUTS.md](DEV5.2.6-WORKOUTS.md) and [previous interactive mockup](mockup-dev5.2.6.html). History > Workouts uses a selected-watch, calendar-period list and opens linked recorded heart-rate, speed and elevation timelines. Stress is configurable on Today and shown as latest daily stress in History; daily exports are schema 3. Full workout details open the upstream screen. Native compilation remains blocked.

## Dev 5.2.5 — weather and configuration readback

See [DEV5.2.5-READBACK.md](DEV5.2.5-READBACK.md) and [interactive mockup](mockup-dev5.2.5.html). Generic updates require a valid current temperature; rejected updates preserve the existing cache. Five native quick settings show pending requests separately from watch reports. Readback is an observation, not a transaction-specific ACK. Native compilation remains blocked.

## Dev 5.2.4 — app states

See [DEV5.2.4-LIFECYCLE.md](DEV5.2.4-LIFECYCLE.md) and [interactive mockup](mockup-dev5.2.4.html). First-run pairing/restore/browse; stable watch inventory, explicit selection and honest data-report status. Native compilation remains blocked.

## Dev 5.2.3 — Device redesign

See [DEV5.2.3-DEVICE.md](DEV5.2.3-DEVICE.md) and [interactive mockup](mockup-dev5.2.3.html). A compact watch card leads to eight settings pages; full watch/app settings and the original control center remain accessible.

## Dev 5.2.2 — measurement correctness

See [DEV5.2.2-METRICS.md](DEV5.2.2-METRICS.md) and [interactive mockup](mockup-dev5.2.2.html). Sleep exports use schema 2 (total rather than longest-session sleep).

## Dev 5.2.1 — calendar History and interactive timelines

See [DEV5.2.1-TIMELINES.md](DEV5.2.1-TIMELINES.md) for precise interactions, verified tests, and remaining audit items. [Interactive browser mockup](mockup-dev5.2.1.html) uses illustrative data; it is not an Android build.

## Dev 5 — release preparation

Start with [DEV5-RELEASE.md](DEV5-RELEASE.md). Run `bash still-tests/preflight.sh` and `bash still-tests/build-debug.sh` on a machine with the pinned Android SDK/JDK. New scripts verify actual signed APKs, include a local signing path and create an inspectable manifest/component report. An optional manually dispatched GitHub workflow is included; it was not run here. `DEV5-HARDWARE.md` is the NOT RUN feature-parity and hardware checklist. Dev 5 removed two session-key debug logs, masked credential entry, added screenshot/view-state/autofill protection and plaintext-export warnings, explicitly marked five sensitive activities private, and added compile-time network-helper guards. These do not replace Keystore migration or runtime verification. All local regression tests passed; the SDK remains absent, network DNS failed, and no APK or ZAB is available. Do not distribute as a verified release.

## What's new in Dev 4 — weather and watchface

- **Weather:** opt-in generic broadcast intake for the still. package; existing `WeatherGz` and legacy JSON formats and watch service are retained. The new receiver resource limits and malformed input rejection are tested outside Android, but actual receiver delivery and the new Android unit tests are unrun. The Device card shows cache timestamp, freshness, low/high, first location, Celsius/Fahrenheit preference and manual resend where supported. No network permission. Sender identity is not authenticated; the switch does not remove existing cache or disable all legacy weather paths. See [DEV4-WEATHER.md](DEV4-WEATHER.md) for precise setup, package adaptation and physical testing.
- **Watchface (updated in Dev 5.8):** `still-watchface/` contains your complete v0.2.8 collection, five faces and Dashboards. See [collection README](../still-watchface/README.md) and [integration handoff](DEV5.8-INTEGRATION.md). Compile with Zeus and install through the existing Gadgetbridge installer; no APK or ZAB is included.
- **Local verification:** `bash still-tests/run-weather-checks.sh`, `bash still-tests/run-domain-checks.sh`, `node still-watchface/tests/mock-runtime.cjs`, `node --experimental-vm-modules still-watchface/tests/dashboards.cjs`, `bash still-tests/run-dashboard-checks.sh`. These are host mocks and wire-format tests, not real Zepp execution. The manifest checker self-test passes on synthetic XML, not an APK.
- **Build blockers:** Android SDK and Zeus CLI/simulator are absent here. Neither APK nor ZAB was built or installed. No claim of working Breezy delivery, watchface runtime compatibility, battery impact, or release readiness. The next priority is a successful Android build and hardware validation before adding more features.

## What's new in Dev 3 — data ownership and privacy

- **Daily CSV / JSON exports:** Device > Data management > Export health data. Select one watch and 1–31 consecutive local dates ending no later than today. The nine stable metric statuses are exported regardless of visibility; values are the same daily summaries used by Today, not a raw or complete database export. Schema v3 (same fields as v2, plus stress; retains revised sleep definition) has local dates, UTC interval bounds and recorded timestamps, units, availability, model code and source. An unavailable reading is blank in CSV and null in JSON, never zero. The schema contains no address, alias, authentication key, settings payload, notification content, weather location or workout route. The user reviews row counts and read errors before choosing a destination. See [DEV3-EXPORT.md](DEV3-EXPORT.md) for precise semantics, file safety and example verification.
- **Document picker:** the selected file is written only after explicit review through Android's Storage Access Framework. There is no new broad storage permission, network client, persisted URI grant, log of the path or staging file. Documents are plain UTF-8. Choose a local folder rather than a cloud document provider; the selected provider may use its own network access. No guarantee that the document remains local after the user exports it. Keep health summaries private. The in-memory export is lost on activity/process recreation; an interrupted write may leave an empty or incomplete document. Multi-day data reads are not a single atomic database snapshot.
- **Dashboard:** Today > Customize dashboard, or Device > Your data. Show/hide and reorder the six optional grid cards and independently hide the Main sleep timeline. Restore the original order in one tap. Heart rate/resting HR and History stay accessible. Layout preferences are stored privately and persist between launches; they are not tracking settings and do not change collection or export scope. No new health database.
- **Data and permissions (Dev 5.1):** Device > Your data provides direct health export, backup/restore, Android app settings and confirmed watch deletion. Notification access is under Notifications, dashboard customization under App settings or Today. No dedicated privacy panel, privacy slogan or optional whole-dashboard screenshot protection. Credential entry and debug preference screens retain Dev 5 security protections. The legacy backup entry still warns about plaintext credentials and data replacement. No complete permission or secret-storage audit is claimed.
- **Device ownership:** explicit disconnect uses the upstream service and removes the last-connected entry just as the original device menu does. Forget watch (Device > Your data) uses a named-device confirmation with mandatory acknowledgement and optional deletion of the upstream export folder (off by default); only then is the original DeviceDeleteActivity launched. Upstream deletes device-specific preferences, data and cache, and unpairs Bluetooth; no extra factory-reset command is sent. Not secure erasure; externally saved documents and backups are not removed. Provisioning may need to be repeated. Busy/unavailable devices are rechecked before requests; there is no new protocol or deletion routine. An explicit device selection that becomes unavailable never falls back to another device's records. The selected device is saved in app-private presentation preferences, not the instance-state bundle; confirmed removal clears the ID and requires explicit reselection (Dev 5.2.4).
- **Version:** mainline versionName suffix `-still-dev.3`, versionCode 259; preserve package ID and signing continuity for upgrades. The Bangle.js variant is unchanged in identity and is not the private release target.

## What's new in Dev 2

- **Native quick settings** for Active 2 round and its NFC subclass, built from existing Zepp OS cached config support flags and value constraints. Heart-rate interval, advanced sleep, stress, automatic SpO2 and always-on display are exposed only if reported and a recognized cached value exists. Other models retain upstream controls. No blanket defaults are written. Values are cached, not live readback: requests update the upstream preference and call the existing `onSendConfiguration` service, but do not claim a watch acknowledgement. The original full settings remain available. Unrecognized or missing settings stay out of quick settings. For safety, scheduled AOD editing and continuous HR (-2) are kept in the full settings, because these require additional schedule context or have different upstream handling. Reconnect/refresh and verify on the watch.
- **Direct navigation:** capability-gated links for apps/watchfaces, local installer, alarms and reminders. Uses the existing coordinator and activities, rechecks support and initialization at launch, preserves the original installer confirmations.
- **History:** adds daily heart-rate mean and total step intervals, with a seven-local-day query window to bound activity sample memory. No missing day is fabricated. The Dev 2 period mean has been removed from the prominent card value in Dev 5.2.1; the selected daily summary is now shown. History still needs performance testing for a large year of data; Today reads a single day, Device skips health DB queries. Daily detail opened from Today shows only the day; use History for period details.
- **Build verification:** `bash still-tests/build-debug.sh` on Linux/macOS (or WSL with the Android toolchain configured) compiles the mainline debug variant and checks the actual APK's decoded manifest with `apkanalyzer`. Requires `ANDROID_HOME` or `ANDROID_SDK_ROOT`, JDK, Python 3 and Android SDK command-line tools. The checker verifies package identity, one expected launcher, backup disabled, a data-extraction rules reference, and no direct INTERNET or Internet Helper permission. It does not establish complete privacy or verify the extraction rules contents in the binary. The actual APK check is unrun in this environment. Windows users can build with `gradlew.bat` then run `apkanalyzer manifest print <apk>` and `python still-tests/check-apk-manifest.py <decoded-manifest.xml>`.

## What is implemented in source

| Area | State |
| --- | --- |
| Branding | Unique mainline package, still. launcher, adaptive icon, forest theme and connection-status notification icon |
| Today | Persistent optional-card visibility/order and Main sleep toggle; date navigation, timestamped latest HR, HR chart with gaps, resting HR, step intervals, HRV, sleep duration and stages, SpO2, respiratory rate, missing/unsupported/error states |
| History | Independent calendar week/month/year; selectable daily mean recorded heart rate, sum of step intervals, daily latest resting HR, HRV, SpO2, respiration, and total recorded sleep per wake date; missing days left blank; no period mean as headline |
| Device | Existing device list and state, battery, sync/reconnect commands routed to the original service, five capability-gated native quick settings for Active 2 round/NFC, direct upstream alarms/reminders/apps/local installer navigation, discovery/settings/data management/app settings links, native disconnect/confirmed forget, and fallback navigation for other functions |
| Weather | Opt-in generic local weather intake, bounded GZ/JSON, reactive cache card, timestamps, Celsius/Fahrenheit and supported manual resend; actual Breezy delivery untested |
| Watchface | Five faces + Dashboards compile with Zeus 1.10.3; archives verified; simulator/device test pending |
| Privacy | Mainline manifest removes network and helper permissions; helper binding checks permission; inherited allowBackup=false and explicit automatic extraction exclusions; silent private connection channel; direct permission shortcuts, credential-entry screenshot protection, reviewed daily exports, backup warning; no new network path |
| Feature retention | Existing device-specific settings, notifications, alarms, installers, integrations, backups and other device support remain in upstream code and are accessible through existing controls. Quick settings dispatch to the existing Zepp configuration service; shortcut screens use existing activities. No new firmware installer or alarm protocol is introduced. |

## Aggregation choices and limitations

- Day ranges follow the local time zone and use half-open epoch ranges. Activity timestamps are seconds; standalone time samples are milliseconds. Daily steps are summed from valid interval records excluding not-worn samples; duplicate/conflicting timestamps are handled conservatively. Compare totals against upstream on real hardware before relying on them.
- HR is the latest recorded activity sample for the selected day, not a live sensor reading. The 24-hour chart deliberately leaves gaps. HRV, resting HR, SpO2 and respiration use valid latest samples; history selects the latest per day. These are **not clinical measures** or official daily averages. HRV availability depends on the coordinator/device; respiration may be sleep-only. Capability declarations are not proof that this firmware reports the metric.
- Total sleep sums non-overlapping recorded asleep intervals from sessions ending on each local date. The longest session is Main sleep; additional sessions are shown separately. Unclassified asleep counts toward duration without guessing its stage; gaps are not counted. Conflicts are rejected and missing vs zero stages are distinguished. This is a local wake-date definition, not necessarily Zepp's sleep-day definition. Upstream providers may synthesize some intervals, so the UI labels them provider estimates.
- Skin temperature deviation remains unverified and is hidden from the health views (an absolute temperature cannot be relabeled as deviation). Last-successful-sync timestamps, remaining detailed native settings, watchface, migration of existing authentication secrets to Android Keystore, permission-by-feature, encrypted full backup and full parity are still pending. The new CSV/JSON path omits secrets; upstream full backups still include device preferences and may expose plaintext credentials. They are intentionally retained with warnings, not claimed secure.
- Weather payload compatibility with Breezy Weather has not been tested. The existing generic receiver and actions remain, but external senders targeting the original application ID must support the new target. Forecast provider identity is not included in the existing cached spec. Dev 4 adds resource bounds and opt-in generic intake; semantic validation, sender authentication and Android security testing remain incomplete. See DEV4-WEATHER.md.
- The mainline Pebble content provider now has a package-scoped authority (`<applicationId>.pebble.provider`) to prevent an install conflict with original Gadgetbridge. Pebble clients using the old authority need explicit migration. Other hardcoded integration contracts, exported components and package identity still require testing. Internet Helper-dependent features will be unavailable in the private mainline build; this is intentional. No cloud backup is introduced, but the upstream permission, secret storage, optional integrations and export code have not received a full security audit. Manifest checks here are source checks, not merged-APK verification.
- The existing foreground service stays in place. Android may still show a system foreground-service indicator. Upstream settings and optional notification forwarding are retained; they have not been comprehensively redesigned or audited. Do not assume every optional feature is opt-in yet.

## Verification performed in this environment

- PASS (Dev 4): weather gzip limits and malformed-input tests, freshness and unit conversion domain tests, mock watchface widget/asset checks, generated AOD pixel bound and manifest checker self-test. See `dev4-*.log`.
- BLOCKED (Dev 4): no Android SDK or Zeus CLI; no APK, ZAB, phone or watch test.
- PASS (Dev 3): pure Kotlin CLI tests cover exact device selection, dashboard order/visibility migration, invalid/overlong/future dates, source/schema invariants, DST, status vs numeric zero and CSV/JSON escaping. Independent Python standard-library parsing checks both UTF-8 synthetic fixtures for schema, row parity, UTC boundaries, quotes/newlines, Unicode and formula-prefix protection. See `dev3-domain-test.log`. Synthetic fixtures are not health records and are removed after the tests.
- PASS (Dev 3): existing manifest checker self-tests against synthetic XML. `dev3-manifest-checker-test.log`.
- BLOCKED (Dev 3): `still-tests/build-debug.sh` exits before Gradle because the Android SDK is absent. `dev3-build-attempt.log`. Earlier Gradle download failure remains unresolved. The new Compose screens, actual device/database integration, file picker, deletion, screenshot flag and APK manifest are unverified on Android. No APK is provided.


- PASS (Dev 2): expanded Kotlin CLI suite for daily activity history including DST, duplicate/conflicting samples, true zero versus missing data, reported setting option intersection, stale requests, unknown options, disconnected state, and unchanged requests. See `dev2-domain-test.log`.
- PASS (Dev 2): decoded manifest checker self-tests against synthetic valid and invalid XML (not an actual APK). Shell script syntax checked. Build gate rejected missing Android SDK as intended. See `dev2-manifest-checker-test.log` and `dev2-build-attempt.log`.
- BLOCKED (Dev 2): watch readback and setting acknowledgements, UI compilation/rendering, Android service interaction, baseline hardware tests, battery and integration tests. None of the new controls has been validated on a physical watch. The first run should test one setting at a time and compare with its value on the watch.

Dev 1 checks retained for reference:

- PASS: pure Kotlin domain checks: local-day DST boundaries, missing vs zero values, invalid HR sentinel, duplicate/conflicting timestamps, gaps/decimation and reading invariants (`bash still-tests/run-domain-checks.sh`, requires Kotlin CLI and Java).
- PASS: parsed newly added XML resources and source manifests; checked original no-INTERNET marker, mainline helper-permission removal, backup flag, one mainline launcher, separate Bangle.js launcher, and no standalone preview.
- BLOCKED: actual `:app:assembleMainlineDebug` failed before compilation because DNS could not resolve `services.gradle.org` for the Gradle wrapper download. This environment also has no Android SDK configured. Dev 2 build gate also stopped before compilation: no Android SDK configured. The Compose UI and repository code have not been compiled against Android or run on a device. No APK, screenshots, runtime test, or signed release is claimed.
- BLOCKED: Active 2 firmware/connection, battery consumption, synchronized data parity, Breezy Weather, package coexistence, and Android permission/notification behavior cannot be validated without a build and physical hardware. See the original development plan and UI reference for all unchecked milestones.

## Next validation on a phone

Start with a clean `mainlineDebug` install. Confirm startup and permission flow, pair an already-provisioned Active 2, test synchronization with internet blocked, compare the displayed day and trends against upstream, test screen-off/reboot/reconnect, and check Android notification settings. Test each new quick setting independently, confirm the watch actually applies the choice, reconnect and compare with upstream settings. Test alarms, reminders, local file installation (use a known-compatible watchface rather than firmware initially), exports/restores, and weather delivery. Use [the Dev 3 manual test checklist](DEV3-EXPORT.md#android-verification) for file-picker cancellation/recreation, permissions, dashboard persistence, disconnect and destructive actions (only on a disposable test pairing with backups). Do not remove the legacy screens until parity is established. Do not distribute as a stable release until M0/M1/M2 acceptance checks pass.

The upstream AGPLv3-or-later license and artwork license remain in the root. Preserve attribution and corresponding source obligations when distributing binaries.
