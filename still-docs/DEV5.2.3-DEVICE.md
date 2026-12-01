# Dev 5.2.3 — audit step 3: Device navigation

**Status: source candidate, not an Android-compiled build.** Mainline app ID `org.still.companion` retained, version suffix `-still-dev.5.2.3`, versionCode 264. Based on the exact Dev 5.2.2 archive. No protocol, health database, permission, backup format, export schema, weather validation or acknowledgement changes.

## Device hierarchy

The main Device screen shows a compact selected-watch card with model/alias, reported connection state, reported battery, device selection when needed, and at most one primary action (Pair a watch, Sync now, Reconnect). Buttons use existing readiness/capability flags, and a pending local load is not interpreted as an unpaired device. A known snapshot's action is disabled while loading/busy. A missing battery is omitted; no fake percentage. An unverified last-successful-sync placeholder has been removed; it will be replaced only when a reliable backend timestamp is available. The Device header no longer repeats the card's status. The inactive Device navigation icon uses the muted token.

A single list of eight rows opens dedicated, scrollable settings pages. Back returns to the Device list; the bottom tabs remain visible and selecting a tab resets the Device subpage. Device IDs still are not saved in saved-state bundles. A complete selection/loading/onboarding lifecycle redesign is reserved for step 4.

| Category | Controls and existing destinations |
| --- | --- |
| Watch | Native AOD when declared, watchfaces/apps when supported, direct display settings when available, All watch settings (full upstream settings root) |
| Health monitoring | Native heart-rate interval, advanced sleep, stress, SpO2 when reported, direct health and workout settings when available |
| Everyday features | Existing alarm/reminder screens when supported, direct calendar settings when available |
| Notifications | Supported calls/watch settings, existing notification management including forwarding, Android notification access and connection notification channel |
| Integrations | Existing opt-in local weather receiver/cache controls, units and resend, Health Connect, Sleep as Android, automation destinations |
| Data management | Daily CSV/JSON export, original backup/restore with credential warning |
| App settings | Dashboard customization, Android permissions, All app settings |
| Advanced | Existing local installer when supported, pairing, local refresh, disconnect when available, original control center, confirmed forget-watch and local-data deletion |

Watch-setting shortcuts are restricted to screens declared by the current coordinator: exact existing XML root resource or programmatic settings model screen. The selected device is rechecked before launch; if a once-available screen disappears, open the full watch settings instead. Generic devices without a declared shortcut still have All watch settings and original control center; no upstream screen, coordinator or device functionality has been deleted. Phone integrations launch existing registered activities, not new implementation of their functionality; these screens still enforce their own support/permission behavior. General app and watch settings each have a canonical fallback entry, instead of repeated copies in each category.

Weather lives only in Integrations. Detailed sender-identity, cache/timestamp and external-network caveats remain in setup help; existing receiver semantics and manual resend checks are unchanged. No privacy slogans or general privacy panel have been reintroduced. Cached settings remain clearly labeled as local cached values rather than confirmed watch state. The settings acknowledgement and empty-weather-envelope fixes remain separate upcoming work.

## Verification

- `bash still-tests/run-domain-checks.sh`: PASS, including new primary action and group mapping checks plus all previous domain/export checks.
- `python3 still-tests/test-device-routes.py`: PASS; five shortcut keys found in the corresponding upstream preference XML and targeted legacy activities are declared. Static contract check only.
- `python3 still-tests/test-device-mockup.py`: PASS; eight settings categories, direct handoffs, setting selection, weather, exports, backup/forget safeguards, connected/disconnected/no-watch states, back navigation, desktop keyboard and mobile touch. Browser preview uses synthetic data and simulates device requests; no Bluetooth or health database access.
- `python3 still-tests/test-current-mockup.py`: PASS; previous chart/sleep/measurement and mobile interaction regressions against the new mockup.
- `bash still-tests/run-weather-checks.sh`, `python3 still-tests/test-release-tools.py`, `node still-watchface/tools/check_face.js`: PASS (local/synthetic checks only).
- Kotlin syntax parse: PASS, not Android type-checking.
- `bash still-tests/preflight.sh`: BLOCKED by missing Android SDK. No Android compile, actual APK, actual preference-screen navigation, Android gesture/permission or real watch validation in this environment.

On an SDK-equipped phone, validate all eight pages and return navigation, including Android Back, screen recreation, multiple watches, disconnected/busy status, no watch, large fonts and TalkBack. Test each reported shortcut against the device's actual settings, and verify original settings/controls still open and retain all functionality. Verify notification and integration permission flows. Settings cached-value acknowledgement, weather payload edge cases, workout/stress detail screens, reliable sync status and first-run pairing remain open. No functionality claim goes beyond the source and local checks above.
