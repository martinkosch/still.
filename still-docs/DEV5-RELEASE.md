# still. Dev 5 — release preparation, not a release

For current GitHub release builds, see [Android releases on GitHub](../README-still.md#android-releases-on-github). This guide records the local signing procedure and the original Dev 5 checks.

**Local build update (2026-12-01):** the Dev 5.8 mainline debug APK builds and passes actual APK static verification, unit tests, and lint with the existing baseline using the isolated Docker workflow in [the current guide](START-HERE.md#local-build-environment). Basic no-watch smoke checks passed on a Pixel 6 / Android 17. Watch validation and release signing remain pending. The original Dev 5 preparation record below retains its historical versions and pre-build status.

**State:** source candidate only. No Android APK or Zepp ZAB has been compiled, signed, installed or verified on hardware. Dev 5 is based on the exact supplied Dev 4 ZIP (see archive SHA-256 in `dev5-baseline.txt`). Mainline package `org.still.companion`, versionName `2026.11.1-still-dev.5`, versionCode `261`. Upstream source, licensing, namespace and other device implementations are retained. The Bangle.js variant is not the private release target.

## 1. Security and privacy changes in this candidate

- Removed two upstream debug statements that printed the derived shared AES session key: `ZeppOsAuthenticationService` and `InitOperation2021`. The encryption calculation is unchanged. Existing logs, raw Bluetooth logging and all other device protocols are **not** certified secret-free; do not share unreviewed logs.
- `AuthKeyActivity`: `FLAG_SECURE` for the whole window, password-masked primary/secondary keys with a deliberate visibility toggle, disabled view-state saving for the two input fields and disabled autofill on those fields. This is not a guarantee against malicious keyboards, accessibility services, external cameras, root or other credential surfaces. The debug preference manager is also screenshot-protected. The shared UI changes benefit retained device paths too.
- Explicitly mark the five sensitive activities (auth-key entry, device deletion, full backup progress, data management, debug preference manager) non-exported in the mainline manifest overlay. They remain callable by this app.
- Legacy ZIP export, legacy database/preferences export and debug preference export now warn about plaintext credentials and health data. Selected backup and preference document URIs are no longer logged at the picker callbacks. The original formats, data and restore paths remain unchanged. Other log sites, automatic exports and existing backups can still contain private information.
- The private mainline flavor has a compile-time `PRIVATE_STILL` flag in addition to the manifest's network permission removal. The central HTTP helper singleton and general Internet Helper binding refuse requests in this flavor, and the direct-network availability check returns false. Remove both ordinary and SDK-23 forms of INTERNET and Internet Helper permissions. Bangle.js explicitly sets the private flag false. Optional integrations that depend on the helper (including certain local Wi-Fi/FTP features) remain unavailable in private mainline, as in the previous permission-based design; no new Bluetooth connection is introduced.
- **No Keystore migration yet.** The Zepp authentication key is still in upstream app-private device preferences; the new form is not encryption at rest. The legacy ZIP and preference exports can contain plaintext keys, addresses and health records. Automatic exports are still an upstream option. The health-summary CSV/JSON path does not serialize device preferences, but its files are also plaintext. Existing exported files are not retroactively changed. Do not silently redact full backups and break restoring a device, or migrate keys without testing failure/recovery and legacy import/export behavior.

## 2. First build: do this before additional product work

The supplied upstream snapshot pins JDK 21, API 37 minor 0, AGP 9.4.1, Gradle 9.9.1 (wrapper checksum already present), Kotlin 2.4.21. These are **source declarations**, not versions successfully resolved here. Use the Android Studio/SDK channel that provides the exact requested platform and plugin; do not arbitrarily downgrade. If dependencies are unavailable, reproduce the failure on unmodified upstream first and fix the toolchain in a separate reviewed commit.

Install JDK 21, Android SDK command-line tools, platform tools, `platforms;android-37` and a compatible build-tools version with `apkanalyzer`, `apksigner`, `zipalign` supporting 16 KiB alignment (the optional CI requests 37.0.0). Accept applicable SDK licenses yourself. Set `JAVA_HOME`, `ANDROID_HOME` and PATH. The archive has no `.git` or upstream submodule contents; if needed, obtain the exact upstream checkout `e5507037086e5dd7388a47f731f8ed80f03a1823` and pinned submodules; apply the preceding patches or commit only the reviewed source changes. Do not substitute arbitrary submodule versions.

```bash
cd gadgetbridge
bash still-tests/preflight.sh
bash still-tests/build-debug.sh
```

The first command reports missing dependencies without installing anything. The second runs `:app:assembleMainlineDebug`, then inspects the actual APK signature, alignment, package ID, version, launcher, permissions, backup flags and decoded extraction XML. Evidence is written in `app/build/still-verification/`. If any command fails, **no success marker** is written. On the first successful debug build, test on a spare phone/emulator, then a watch with the known correct key and backup. A debug APK is not a production release.

For a user-controlled GitHub fork, `.github/workflows/still-candidate.yml` is an optional **manual** Actions workflow. Commit this source into a repository you control, enable Actions, and manually run “still. Android candidate.” The default mode attempts debug compilation and static verification. Its optional candidate mode runs unit tests and lint and builds an unsigned release too. The workflow installs SDK packages on its runner and uploads only the successful debug build/report and, if requested, a separately labeled unsigned artifact. No signing secrets, user data or deployment; the workflow has not been dispatched or validated on GitHub here. Runner/SDK package availability, action compatibility and upstream submodules may still block it. Review the workflow and runner access before using it. Local Android Studio/CLI is the primary path. No new GitHub repository was created.

## 3. Unsigned candidate, then local signing

Only after the debug installation and behavior are verified:

```bash
bash still-tests/build-candidate.sh
```

Runs `testMainlineDebugUnitTest`, `lintMainlineDebug`, the debug APK build/verification, then `assembleMainlineRelease`. These Android Gradle tasks have **not** run in this environment. Fix any errors, do not disable lint/test failures just to get a green result. Check R8-minified behavior on a spare phone as well as debug behavior. Release output should be `app/build/outputs/apk/mainline/release/*-unsigned.apk`. Do not distribute unsigned or debug builds as production.

Keep an existing release signing key if upgrading. For a first private release, create a new offline signing keystore on your own computer with Android Studio or `keytool` and protect it with strong passwords and a securely stored backup. Do not commit or upload the keystore or passwords. Derive and independently record the **public** certificate SHA-256 from the trusted keystore, e.g. `keytool -list -v -keystore /private/path/still-release.jks -alias still`. Keep the same signer and package ID for upgrades. A debug-signed install cannot normally be upgraded by a different release signer; never uninstall with irreplaceable data. Test migration and restore first.

In an interactive Bash terminal, use the public certificate fingerprint (replace paths and placeholder with your own):

```bash
export STILL_SIGNER_SHA256='YOUR_TRUSTED_CERTIFICATE_SHA256_HEX'
bash still-tests/sign-candidate.sh \
  app/build/outputs/apk/mainline/release/app-mainline-release-unsigned.apk \
  /private/path/still-release.jks still \
  out/still-dev5-release.apk out/dev5-release-verification
```

Use the actual output filename if Gradle names it differently. The script aligns before signing, lets `apksigner` prompt interactively, verifies the resulting file against the pinned certificate, and copies it to the requested new output path only after successful static checks. There is no signing configuration or release key embedded. Keep the report and checksum with the tested build. To verify an independently signed APK without signing it again:

```bash
bash still-tests/verify-apk.sh release out/still-dev5-release.apk out/independent-check
```

A successful static report checks package/version, the sole enabled launcher, non-debug/non-test release flags, selected sensitive activities, absent network-helper/INTERNET permissions, backup flags, packaged backup XML content, alignment, signature and signer fingerprint. Review `components.json` and the manifest-merger report (in Gradle build outputs). If apkanalyzer renders the extraction reference as a numeric ID, verify the resource ID-to-name binding using the actual resource table/merged manifest; checking the XML at its expected path alone does not establish that numeric binding. The script expects the normal packaged resource path and will fail closed if it changes. Static success is not a security certification or permission/runtime test. `STILL_VERSION_CODE` default was 261 in Dev 5 (262 in Dev 5.2.1), and `SDK_BUILD_TOOLS_VERSION` can pin the installed toolset. These scripts are for Bash/Linux/macOS/WSL with the matching native Android toolchain; use the Gradle wrapper directly on Windows if needed.

Tool references: [apkanalyzer](https://developer.android.com/tools/apkanalyzer), [apksigner](https://developer.android.com/tools/apksigner), [zipalign](https://developer.android.com/tools/zipalign).

## 4. Source audit and test evidence

`python3 still-tests/source-audit.py --output /tmp/still-source-inventory.json` inventories the base and mainline manifest **separately** and checks selected source invariants. The supplied inventory shows 39 explicit exported declarations in the upstream base and one in the still. overlay (launcher); 125 base declarations leave export unspecified. This is not the count after manifest merger or a count of vulnerabilities. Do not disable all exports blindly: weather, file intents, tiles, Health Connect rationale and companion-device APIs rely on selected exported interfaces. Review the compiled manifest, permissions, caller validation and feature-specific entry points, especially generic weather (opt-in but unauthenticated sender), Pebble provider, external file installers, USB/Bluetooth receivers, OAuth callback, activity routes and integration intents. Test malformed input and third-party caller behavior with a second app; treat anything accessing credentials/health data without consent as a release blocker.

Executed in this environment:

- Domain Kotlin checks and Python independent CSV/JSON parsing: PASS.
- Weather payload Java checks: PASS.
- Watchface JS mock/assets checks: PASS (no real Zepp runtime).
- Manifest/extraction XML checker self-tests: PASS (synthetic XML).
- Release-tool integration harness: ten synthetic fake-SDK tests PASS, including bad signature, alignment, mismatched signer, network permission, incomplete backup rules and debuggable release. These are not signed APK tests.
- Selected source invariants and XML parsing: PASS.
- Android build preflight: BLOCKED, Android SDK absent; JDK 21 present; DNS resolution to Gradle distribution and Google SDK hosts failed. No Android compilation/unit tests/lint were executed. Zeus remains unavailable; no watchface ZAB.

Reproduce local tests (requires Kotlin CLI, Java, Python and Node, not Android):

```bash
bash still-tests/run-domain-checks.sh
bash still-tests/run-weather-checks.sh
node still-watchface/tools/check_face.js
python3 still-tests/check-apk-manifest.py --self-test
python3 still-tests/test-release-tools.py
python3 still-tests/source-audit.py
```

## 5. Release gate

Use `DEV5-HARDWARE.md` as the test record and feature-parity matrix. Every hardware row starts NOT RUN. The original development plan is still the authoritative checklist. In addition to passing the checks above, require a successful build, model/firmware-specific pairing and sync, representative data parity, no regression in reconnection or battery usage, integration and backup tests, actual permission/IPC audit, tested credential protection/migration strategy and corresponding-source/license review. Keep upstream attribution and AGPLv3 notices; make corresponding source and build instructions available for distributed modifications, including dependency/submodule provenance. The source archive includes licenses, not a full dependency-license or vulnerability review. No telemetry-free claim for other apps, the watch firmware or initial Zepp provisioning. Do not mark the release complete based on these source changes alone.
