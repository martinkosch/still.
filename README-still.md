# still. — Dev 5.8

Android companion based on Gadgetbridge. [License and upstream attribution](README.md#licenses-and-source)

**Debug APK built, statically verified, and smoke-tested without a watch on a Pixel 6 / Android 17 on 2026-12-01. Watch validation and release signing remain pending.**

Start with [build instructions, status, limitations and verification](still-docs/START-HERE.md). The original Gadgetbridge README, license and source remain in this project. Includes native quick settings, configurable Today cards, single-watch daily CSV/JSON exports, disconnect/forget controls and direct data-management rows, local weather intake and a matching Active 2 round watchface source project. Legacy controls remain available. Full backups can contain credentials; see the guide.

## Local isolated build and phone test

On Linux x86_64 with Docker, run from this checkout:

```bash
bash tools/android/run image
bash tools/android/run check
bash tools/android/run debug
bash tools/android/run test
```

Building the image downloads JDK 21 and Android command-line tools 23.0, accepts the Google Android SDK license, and installs `platforms;android-37.0`, `build-tools;37.0.0`, and `platform-tools` (required by AGP even without a phone). The base image is pinned by digest and the command-line tools by SHA-256. Gradle and plugin versions come from this repository. SDK package revisions and Ubuntu packages can change when rebuilding the image; retain the built image for an unchanged toolchain. The builder runs as your UID/GID with a read-only container filesystem, a temporary `/tmp`, and only the checkout and its local build home mounted. It has no USB devices, privileged mode, Docker socket, host home, or host networking. Outbound network access is needed for dependencies. The default limit is two CPUs and 6 GiB RAM, with one Gradle worker and the project’s original 4 GiB Gradle heap to avoid running memory-heavy annotation processing and dex merging concurrently.

The APK is written to `app/build/outputs/apk/mainline/debug/`; successful static verification creates a report in `app/build/still-verification/`. Verification on 2026-12-01: 2,870 Android unit tests passed, 39 existing cases skipped, and lint passed using the existing baseline (1,198 warnings remain). Eight resource-compatibility cases cover API 24, 27, and 35. Caches and signing state are ignored under `.build-env/`. Preserve `.build-env/home/.android/debug.keystore` for compatible debug updates; deleting the cache's other contents is separate from deleting that key. The debug key is a development key, not a release signing key. The existing upstream `.devcontainer` is not used by these commands. The Android image deliberately omits an emulator, NDK, Node, Zeus, and standalone Kotlin CLI; watchface and CLI-only mock suites are separate.

Prepare the small portable host ADB package, then connect a phone with USB debugging enabled and accept its authorization prompt:

```bash
bash tools/android/phone setup
bash tools/android/phone devices
bash tools/android/phone install
bash tools/android/phone launch
bash tools/android/phone logs
```

ADB lives under `.build-env/tools/`, uses project-local authorization keys in `.build-env/device/`, and runs its own server on port 5038. Use `STILL_DEVICE_SERIAL=SERIAL bash tools/android/phone install` to select one of several devices, and `bash tools/android/phone stop` to stop this server. Installation uses `adb install -r`; it retains existing data and fails if an installed build has an incompatible signature. It never uninstalls or clears app data. Debug and release signing keys differ, so plan the eventual release transition before storing valuable data.

For the first test, choose **Browse app** on the first-run screen. On the Pixel 6 / Android 17, installation, launch, Today/History/Device no-watch states, App settings and back navigation, background/resume, and a cold process restart passed; the installed APK checksum matches the verified build. The current record is `app/build/still-verification/local-build.json`, with local UI captures under `.build-env/phone/`. Cancelled pairing, permission denial, rotation, increased font size, recorded charts, exports, and watch-dependent actions still need separate validation. The browser mockups do not establish native Android behavior.

Use `bash tools/android/run gradle TASK...` for additional Gradle tasks, or `bash tools/android/run shell` for a build shell. After debug phone testing, `bash tools/android/run candidate` runs the existing unit/lint/debug checks and builds an unsigned minified release candidate. Keep signing keys outside the build image and follow `still-docs/DEV5-RELEASE.md` for release signing and verification.

## Android releases on GitHub

Run **still. Android release** manually from the Actions tab to build and download an unsigned minified APK from the selected branch. The workflow runs unit tests and lint before uploading the `still-unsigned-release` artifact.

Push a version tag such as `still-v5.8.0` to a commit that includes the [Android release workflow](.github/workflows/still-release.yml). The workflow runs unit tests and lint in the isolated builder, builds the minified mainline APK, and packages its matching source. For local signing, download the `still-unsigned-release` artifact and follow the [local signing guide](still-docs/DEV5-RELEASE.md). Publish the verified APK, corresponding source archive and SHA-256 checksums together.

To sign on the runner, configure these values under **Settings → Secrets and variables → Actions**. The workflow then verifies the signer, alignment and manifest and creates a release draft. Use the existing release key for upgrades and keep an offline backup of the keystore.

| Kind | Name | Value |
|---|---|---|
| Secret | `STILL_SIGN_KEYSTORE_B64` | Base64 encoding of the release keystore |
| Secret | `STILL_SIGN_STORE_PASS` | Keystore password |
| Secret | `STILL_SIGN_KEY_PASS` | Signing key password |
| Variable | `STILL_SIGN_ALIAS` | Signing key alias in the keystore |
| Variable | `STILL_SIGNER_SHA256` | SHA-256 fingerprint of the trusted signing certificate from `keytool -list -v` |
| Variable | `STILL_VERSION_CODE` | Optional override for the Android version code expected by the verifier. |

Bump the Android version name and code for each new release and update the verifier's default code to match. If set, update `STILL_VERSION_CODE` as well. Android permits an in-place update when the installed package and signing certificate match. [Android version settings](app/build.gradle.kts) · [APK verifier](still-tests/verify-apk.sh) · [Android signing guide](https://developer.android.com/studio/publish/app-signing)

Keep the matching source archive available wherever you distribute the APK. Update the source pins when updating Mapsforge or rebuilding the bundled Fossil code. [Source packaging script](still-tests/package-release-source.sh) · [GNU source distribution FAQ](https://www.gnu.org/licenses/gpl-faq.html#AnonFTPAndSendSources)

Each release supplies a `SHA256SUMS` file for its signed APK and source archive. Download all three files together and run `sha256sum --check SHA256SUMS`. To verify the signer, run `apksigner verify --print-certs` followed by the APK filename and compare the certificate SHA-256 to your trusted fingerprint. The workflow records its pinned fingerprint in the release notes. [Releases](https://github.com/martinkosch/still./releases)

The release signing certificate SHA-256 is `3a005a362f073ae58a1b51af25477533365b7c729d32c4664b4f5ee4590adebc`.

The mainline app reads and stores watch data on the phone and uses Bluetooth to communicate with the watch. Phone step recording and notification access depend on your settings and Android permissions. Health exports are plaintext, and full Gadgetbridge backups may also contain device credentials.

## Local isolated watchface build

The five Active 2 Round faces and the separate Dashboards app use a smaller Node/Zeus image, separate from Android:

```bash
bash tools/watchface/run image
bash tools/watchface/run test
bash tools/watchface/run build all
```

All six compile with official Zeus 1.10.3. On 2026-12-02, 30 face cases and 160 dashboard scenarios passed. The build runs offline with two CPUs and 2 GiB RAM; it mounts only the collection, read-only tooling and project-local state. Node is pinned by image digest and npm dependencies by lockfile. No global Node installation, SDK, emulator or Zepp login is required. Final bundles have compiler intermediates removed and are structurally verified against their source manifests, including all eight configured device targets.

Installers are `still-watchface/dist/<project>/<project>.zab`, with `SHA256SUMS` and `verification.json` under `still-watchface/dist/`. Use `bash tools/watchface/run verify` to recheck them. See the [collection guide](still-watchface/README.md) and [watch acceptance checklist](still-watchface/VALIDATION.md). They have not run in a simulator or on a watch. The custom Outside weather/forecast and companion HRV/history still need the private snapshot transport; ordinary native watch weather is a separate path. Source-driven [face previews](still-watchface/previews/collection.png) illustrate the designs, not device execution.

Offline bridge preparation now includes the phone sender, watch receiver, fixed-path safe file replacement and persisted freshness receipts. Cross-language fixtures use the real Kotlin encoder/sender and check every JavaScript reply; seventeen receiver/storage cases pass. `STILL_OFFLINE=1` disables Android container networking, and `gradle --offline` uses cached dependencies. The verified Bluetooth adapter, hardware filesystem acceptance and synchronization controls are still pending. Follow [the protocol and offline test commands](still-watchface/docs/BRIDGE-PROTOCOL.md). The phone-tested APK described above predates this source-only Android bridge addition; its inactive phone integration seam has compiled and passed targeted unit tests, without a new phone installation.

## Development history

Dev 5 adds authentication-entry and logging hardening, private network-helper guards, an optional manual CI workflow, build/signing/verification scripts, a source manifest inventory and a release/hardware checklist. See [release preparation](still-docs/DEV5-RELEASE.md) and [hardware verification](still-docs/DEV5-HARDWARE.md). Keystore migration remains pending.

Dev 5.1 simplifies Device settings: no privacy slogan, no separate privacy panel or whole-dashboard screenshot toggle. Export, backup, permissions and confirmed forget-watch actions remain directly accessible. Credential protections, offline restrictions and warnings remain unchanged.

Dev 5.2.1 is the first audit-correction increment: calendar History and reusable interactive timelines. Today has an independent date; tap/drag chart data to inspect recorded values and timestamps. See [the increment notes and remaining checks](still-docs/DEV5.2.1-TIMELINES.md) and [the browser mockup](still-docs/mockup-dev5.2.1.html).

Dev 5.2.2 corrects sleep aggregation and measurement labels: main and additional sleep, unclassified asleep, recorded sample times, sleep-only respiration, hidden unimplemented temperature, and schema 2 daily exports. See [measurement notes](still-docs/DEV5.2.2-METRICS.md) and [browser mockup](still-docs/mockup-dev5.2.2.html).

Dev 5.2.3 simplifies Device: one status card, eight settings pages, capability-gated preference shortcuts and single full-settings fallbacks. See [Device notes](still-docs/DEV5.2.3-DEVICE.md) and [browser mockup](still-docs/mockup-dev5.2.3.html).

Dev 5.2.4 separates watch inventory from health queries, persists explicit watch selection, introduces minimal first-run setup, and exposes pending connection requests, backend busy state and actual per-watch data-report timestamps without asserting successful transfers. See [app state notes](still-docs/DEV5.2.4-LIFECYCLE.md) and [browser mockup](still-docs/mockup-dev5.2.4.html).

Dev 5.2.5 validates required generic weather observations before committing a forecast and separates native quick-setting requests from watch-reported values. See [weather and configuration readback notes](still-docs/DEV5.2.5-READBACK.md) and [browser mockup](still-docs/mockup-dev5.2.5.html).

Dev 5.2.6 adds native period-scoped workout history, shared timestamp selection for recorded heart rate, speed and elevation, and stress cards/history. Daily export schema 3 includes stress. See [workout and stress notes](still-docs/DEV5.2.6-WORKOUTS.md) and [previous interactive mockup](still-docs/mockup-dev5.2.6.html).

Dev 5.2.7 is a corrections-only increment: shared timeline selection, explicit workout gaps, current-day and loading labels, weather validation and freshness, request feedback, and browser modal focus. See [bug-fix notes](still-docs/DEV5.2.7-FIXES.md) and [previous interactive mockup](still-docs/mockup-dev5.2.7.html). No new features.

Dev 5.3 adds a collapsed Vitals section with personal sleep-period references, five supplemental daily metrics, compact sleep details, and optional recorded workout statistics. See [health insight notes](still-docs/DEV5.3-INSIGHTS.md) and [previous interactive mockup](still-docs/mockup-dev5.3.html). No new tabs, database, sensor polling or network permissions. Daily export schema 4.

Dev 5.4 adds optional explicitly reviewed upstream profile inputs, local scientific reference context in metric details, and expandable overnight trends with personal reference bands. See [reference notes](still-docs/DEV5.4-REFERENCES.md) and [current interactive mockup](still-docs/mockup-dev5.4.html). No new network permission or export schema change.

Dev 5.6 replaces the existing mainline foreground-service notification with a compact daily-activity view and an expanded six-slot layout. The approved notification replaces the proposed Dev 5.5 home widgets; this archive is based on the last complete Dev 5.4 source. No additional home widget, BLE polling, service, network permission, or export schema change. See [notification notes](still-docs/DEV5.6-NOTIFICATION.md) and [browser preview](still-docs/notification-dev5.6.html).

Dev 5.7 replaces the speculative calorie, distance and floor notification fields with daily PAI, recorded workout duration and resting heart rate, retaining steps, intensity minutes and battery. See [notification notes](still-docs/DEV5.7-NOTIFICATION.md) and [browser preview](still-docs/notification-dev5.7.html). No new service, home widget or sleep dependency. Missing values are omitted; hardware and Android build verification remain outstanding.

Dev 5.8 is the offline integration handoff: the supplied v0.2.8 watchface collection replaces the old draft, the existing installer validates nested candidates, native Breezy weather freshness is enforced, and the optional custom dashboard wire-format producer is implemented and host-tested. Android and Zeus compilation are now verified locally; actual private-file transport and watch testing remain outstanding. Sleep remains available and empty when unrecorded. See [integration handoff](still-docs/DEV5.8-INTEGRATION.md).
