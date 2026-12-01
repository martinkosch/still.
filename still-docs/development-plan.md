# still. — Development plan

**Goal:** Build a private, beautifully designed Android companion for the Amazfit Active 2, using Gadgetbridge's full existing functionality and proven backend. Minimalist in appearance, comprehensive in functionality, private by architecture.

**UI reference:** [still-ui-design.md](still-ui-design.md). This plan supersedes the earlier idea of removing features or other device implementations. Preserve upstream capabilities; hide complexity through progressive disclosure, not deletion.

**Status:** Implementation checklist, not completed software. All checkboxes are intentionally unchecked. The Active 2's exact capabilities and firmware-specific behavior must be validated on real hardware.

## 1. Establish the baseline

- [ ] Obtain an Amazfit Active 2 (round, standard or Premium); record model, firmware, Android version and phone model.
- [ ] Decide whether to update the watch firmware before testing; record the version used throughout each test.
- [ ] Provision the watch with Zepp, obtain its Bluetooth authentication key using a compatible helper (Zelp or huafetcher), and store the key securely. This is the known one-time online setup path; do not assume account-free provisioning is available.
- [ ] Stop/uninstall Zepp without unpairing or resetting the watch; pair using the current unmodified Gadgetbridge release.
- [ ] Test background operation, reconnection, manual sync, battery reports, weather, app/face installation and health data synchronization with internet access disabled.
- [ ] Collect sanitized test fixtures, supported settings, screenshots and a model/firmware capability matrix. Never commit health records, authentication keys or identifiable Bluetooth logs.
- [ ] Establish reference battery consumption and synchronization reliability over several days, including overnight tracking and a phone restart.

## 2. Fork and build

- [ ] Fork the current [Gadgetbridge upstream repository](https://codeberg.org/Freeyourgadget/Gadgetbridge), not an obsolete mirror. Pin the baseline commit and maintain an `upstream` remote.
- [ ] Build and install the unmodified baseline; consult its current build instructions for the correct Gradle variant.
- [ ] Create a reproducible local development setup (Android Studio, Gradle wrapper, JDK/Android SDK versions), CI build and automated tests.
- [ ] Add Kotlin, Jetpack Compose, Material 3 and coroutines/Flow where needed, compatible with upstream dependencies.
- [ ] Choose a unique Android application ID, `still.` display name, app icon, adaptive launcher icon, splash screen, notification icon and signing strategy.
- [ ] Retain AGPLv3 licensing, upstream copyright notices and attribution; provide the corresponding source as required when distributing modified builds.
- [ ] Keep changes to upstream protocol, database and services small and isolated. Document patches and merge upstream security fixes, protocol improvements and device support regularly.
- [ ] Study [Pulse](https://github.com/zoop-dev/pulse) as an example of a redesigned Gadgetbridge fork, but use upstream Gadgetbridge as the base.

## 3. Architecture: reuse, do not rewrite

- [ ] Preserve Bluetooth LE/Classic transports, Zepp authentication/encryption, packet parsing, activity fetching, reconnection, synchronization scheduling, existing device support and firmware-specific handling.
- [ ] Preserve the existing database schema, sample providers, migrations and backup functionality initially. Do not introduce a second competing health database.
- [ ] Introduce a Kotlin repository facade over upstream device, health, settings, weather and installation interfaces. Use stable domain models and Flow/StateFlow for reactive UI state.
- [ ] Route UI commands through the existing connection/service layer; no duplicate Bluetooth connections or independent packet queues.
- [ ] Create capability-driven UI: expose settings and actions only when the connected model supports them. Do not hard-code Active 2 assumptions across all devices.
- [ ] Preserve existing preference keys and semantics where practical; map legacy settings to new UI rather than rewriting the implementation.
- [ ] Keep legacy screens as a temporary development fallback and feature-parity reference. Remove them from ordinary navigation only after their replacements are validated; avoid duplicate launchers and visible Gadgetbridge branding.
- [ ] Support migration of compatible existing Gadgetbridge exports/backups through an explicit, documented import flow. Different package IDs/signatures may prevent direct upgrades or access to the original app's private data.

## 4. Design system and navigation

- [ ] Implement the visual tokens from `still-ui-design.md`: background `#151F19`, cards `#202D24`, primary text `#DBE6D9`, accent `#91B69A`, secondary text `#A1B5A5`, dividers `#34473B`.
- [ ] Use system sans-serif, tabular digits, restrained outline icons, 16 dp screen margins, 12–16 dp card padding, 8–12 dp gaps and 12–20 dp corner radii.
- [ ] Build reusable Compose components for metric cards, charts, status badges, settings rows, expandable categories, switches, dialogs, loading and empty states.
- [ ] Implement three persistent bottom tabs: **Today / History / Device**. Keep details nested, navigation shallow, and advanced functions out of the dashboard.
- [ ] Default to the forest dark theme; support system font scaling, TalkBack, contrast, touch targets of at least 48 dp, clear stage labels and accessibility beyond color alone.
- [ ] No ads, gamification, social feed, AI coaching or motivational clutter. Manufacturer-provided health scores may be shown optionally and labeled as estimates.
- [ ] Use real timestamps, units, data provenance and connection states. Never display demo data in production; distinguish missing, stale, unsupported and not-yet-synchronized data.

## 5. Today and History screens

- [ ] Today header: `still.`, date, connection status, battery, heading **Your day.**
- [ ] Primary heart-rate card: latest timestamped BPM, resting BPM, 24-hour chart, time ticks, gaps where no measurements exist.
- [ ] Metric grid: HRV (ms), steps, sleep duration, SpO2 (%), respiratory rate (/min), skin-temperature deviation (°C); omit or clearly mark unavailable metrics.
- [ ] Last night card: labeled sleep timeline, bedtime, wake time, deep and REM duration, with detail screen.
- [ ] Optional compact cards for stress, sleep score, workouts and other supported measurements. Allow users to reorder/show/hide optional cards.
- [ ] History heading **Your trends.** with Week / Month / Year selectors, resting heart rate, HRV and sleep-duration trends; expand into detailed views for other metrics and activity/workout history.
- [ ] Add day selection, drill-down, period statistics, units, zoom/scroll as appropriate and useful summaries without invented health scores.
- [ ] Query the existing database off the UI thread, aggregate/decimate dense charts, handle local time zones and daylight-saving changes, and avoid recomputing large histories on every refresh.
- [ ] Distinguish watch-generated metrics from phone-derived summaries; label the aggregation method and source. Do not claim raw PPG, beat intervals, real-time HRV or clinical accuracy without evidence.

## 6. Device screen and full functionality

Device header: **Your watch.**, watch model/image, connected/disconnected state, battery progress, last successful sync, manual sync and reconnect controls. Add a compact weather card when weather data is available. Organize settings into expandable sections with current values, detail screens and supported controls.

| Section | Tasks to implement or preserve |
| --- | --- |
| Watch | [ ] Watchfaces, local face installation, watch-app management, display/brightness, always-on display, lift-to-wake, buttons/shortcuts, sound/vibration, language/units, supported device preferences |
| Health monitoring | [ ] Heart-rate intervals, advanced sleep/breathing, SpO2, stress, activity and workout detection, supported alerts and sensor options |
| Everyday features | [ ] Alarms, reminders, calendar sync, music/media controls, find phone/watch, supported timers and other everyday features |
| Notifications | [ ] App-specific forwarding filters, calls, quiet hours/DND, privacy of notification content, test notification, separate phone-side connection notification controls |
| Integrations | [ ] Breezy Weather, Health Connect where supported, Sleep as Android, automation intents/broadcasts and other existing integrations |
| Advanced | [ ] Local firmware installation, GPX/routes/maps where supported, export/import/backup, Bluetooth configuration, logs and diagnostics, device reset/unpairing warnings |
| App settings | [ ] Theme, metric visibility, units, privacy, permissions, storage, accessibility, licensing/attribution, app version and upstream version |

- [ ] Audit every upstream feature relevant to Zepp OS; record each as implemented, accessible via fallback, unsupported on the watch, or pending. Preserve other device support rather than deleting it.
- [ ] Make notification forwarding and other optional integrations opt-in. Preserve their functionality when enabled; request associated Android permissions only when needed.
- [ ] Preserve supported watchface/app/firmware file formats and existing installers. Add compatibility checks, transfer progress, cancellation where safe and explicit confirmation for risky firmware operations.
- [ ] Test that changed settings are acknowledged by the watch, not merely changed in the UI.
- [ ] Add optional first-run defaults: 1-minute heart rate, advanced sleep, stress on, SpO2 configurable, notifications off, AOD off. Verify available settings and let the user override them.

## 7. Quiet background operation and notifications

- [ ] Retain the proven Gadgetbridge foreground connection service initially; do not stop it merely to hide a notification.
- [ ] Replace the Gadgetbridge service notification with `still.` branding, a small monochrome icon, compact text (e.g. "Active 2 connected"), battery/last-sync status and optional Sync/Disconnect actions.
- [ ] Separate connection status from actual alerts/errors and watch-notification forwarding. Use a silent, low-importance connection channel, no sound/vibration or heads-up display, and restrained lock-screen visibility.
- [ ] Provide an in-app shortcut to Android's notification-channel settings and explain how to minimize or disable only the connection-status category. The user controls channel visibility; do not claim the app can suppress every system foreground-service indicator.
- [ ] Respect Android foreground-service types, runtime permissions and OS restrictions. Test minimized/disabled status notifications, denied notification permission, screen-off operation, Doze, reconnection, OS task-manager controls and phone restart.
- [ ] Later investigate CompanionDeviceManager/CompanionDeviceService to reduce reliance on a permanent foreground service; adopt it only if background reliability is at least as good as the existing implementation.

## 8. Breezy Weather and integration compatibility

- [ ] Preserve Gadgetbridge's weather receiver, existing payload formats (including WeatherGz where applicable), cache and watch synchronization pipeline.
- [ ] Configure [Breezy Weather](https://github.com/breezy-weather/breezy-weather) to send Gadgetbridge-compatible weather data. Test actual delivery to the new `still.` package ID, not just the original Gadgetbridge application.
- [ ] Audit explicit package names, receiver actions, content-provider authorities, intent permissions and integration contracts affected by rebranding. Where needed, add a documented compatible receiver/adapter or coordinate a configurable target with the source app. Do not impersonate Gadgetbridge's package identity or weaken permissions broadly.
- [ ] Validate external payloads and restrict exported components appropriately. Keep health records and credentials inaccessible to unrelated apps.
- [ ] Display weather provider, forecast freshness, units and optional sync status. Handle stale data, disabled integrations and missing providers gracefully.
- [ ] Preserve optional Health Connect, Sleep as Android and automation interfaces; verify package/permission changes and use explicit consent for health-data sharing.
- [ ] Keep weather fetching in the separate weather app: Breezy Weather uses the internet; `still.` receives weather locally and sends it to the watch over Bluetooth. No health data should be sent to a weather provider.

## 9. Privacy and data ownership

- [ ] No account in `still.`, no analytics, telemetry, ads, cloud database or background internet access. Check the merged release manifest for absence of `android.permission.INTERNET` and unwanted library permissions.
- [ ] Do not bundle Internet Helper or silently invoke an external network helper. Any optional external integrations must be explicit, documented and locally mediated.
- [ ] Use app-private storage and Android Keystore-backed encryption for Bluetooth authentication secrets. Redact logs, crash reports, debug exports and UI from sensitive keys.
- [ ] Disable automatic cloud backup and define explicit Android backup/data-extraction rules. Preserve user-controlled local backup/restore and explain what is included.
- [ ] Provide local CSV/JSON export, and preserve supported native Gadgetbridge exports. Include timestamps, time zones, units, model, source and schema version; protect sensitive backups and never export authentication keys in plaintext.
- [ ] Provide clear controls for deleting data, disconnecting, forgetting a watch and deleting cached credentials. Warn that unpairing/factory-resetting may require re-provisioning through Zepp.
- [ ] Audit permissions by feature: Bluetooth for sync, notification access for optional forwarding, calendar access for optional calendar, etc. Never request everything at startup.
- [ ] Document the limits of the privacy claim: initial Zepp provisioning may use external servers; optional weather or other connected apps may use the internet; the app's offline operation does not prove that every third-party app or watch firmware component is telemetry-free.

## 10. Active 2 watch customization

- [ ] Develop a matching `still.` Zepp OS watchface: black background, sage/neutral text, clear time/date, optional heart rate/steps/battery, minimal minute-only AOD layout.
- [ ] Use [Zepp OS developer documentation](https://docs.zepp.com/) and [official samples](https://github.com/zepp-health/zeppos-samples). Verify the device target/API version and supported face/app installation format.
- [ ] Test local installation through Gadgetbridge/still., normal/AOD appearance, screen transitions and real battery impact.
- [ ] Consider optional watch apps for additional sensor experiments, quick measurements or settings, using documented APIs. Do not make them a prerequisite for normal health tracking.
- [ ] Investigate model-specific access to barometer, temperature, IMU, HRV and live heart rate only after the core companion is reliable. Respect background execution restrictions and measure energy costs.

## 11. Verification and release criteria

- [ ] Build a feature-parity matrix against the pinned upstream version for supported Active 2 functions; test other retained device paths where hardware/fixtures are available.
- [ ] Compare synchronized health data against unmodified Gadgetbridge using the same firmware and comparable recordings. Test HR/steps, sleep, HRV, SpO2, stress, respiration, temperature, workouts and other supported fields individually; family-level support is not proof of device-level support.
- [ ] Validate missing/invalid samples, duplicate imports, interrupted transfers, multi-day backlog, midnight, DST/time-zone changes, naps and disconnected overnight use. Never invent missing readings.
- [ ] Test clean install, existing-key provisioning, import, upgrades, unpair/re-pair, reboot, Bluetooth off/on, out-of-range recovery, low battery, Android permissions and quiet status notification settings.
- [ ] Test weather, notification filters, calendar, alarms, music controls, find-device, watchface/app transfer and every exposed setting with internet blocked for `still.`.
- [ ] Compare 48–72-hour watch and phone battery usage against upstream using identical tracking/AOD settings. Ensure the redesigned frontend and background behavior do not materially degrade runtime.
- [ ] Add unit tests for repository mapping, aggregation and time handling; integration tests for database, receiver contracts, synchronization state and backups; Compose UI/accessibility tests.
- [ ] Audit merged manifest, exported components, data exports, secret handling, logs, network behavior and dependency licenses before release.
- [ ] Produce a signed installable APK, source/build instructions, changelog, privacy statement, setup guide, troubleshooting guide and a documented list of verified/unverified model capabilities.

## 12. Implementation order and milestones

| Milestone | Deliverable / exit condition |
| --- | --- |
| M0 — Baseline | Original Gadgetbridge pairs, syncs and runs offline on the Active 2; feature and data baseline recorded. |
| M1 — Rebrand | Fork builds and installs as `still.` with working backend, quiet connection notification and verified package/integration contracts. |
| M2 — New frontend | Compose design system, Today/History/Device navigation and real database-backed health cards; no fake readings. |
| M3 — Feature parity | Redesigned device settings, weather, alarms, notifications, integrations, installers and advanced actions; legacy fallback for remaining gaps. |
| M4 — Privacy and polish | Permission audit, local export/restore, accessible UI, offline and multi-day reliability tests; no unnecessary visible legacy screens. |
| M5 — Watch customization | Matching watchface and optional sensor experiments, with battery testing. |
| M6 — Maintainable release | Signed APK, reproducible source build, licensing, documentation, upstream update process and known limitations. |

**Rule of thumb:** Change the presentation layer first, preserve the proven backend, and only refactor internals when there is a measured benefit. Do not trade existing functionality or battery reliability for a cleaner codebase.
