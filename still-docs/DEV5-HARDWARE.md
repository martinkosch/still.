# still. — Dev 5 hardware verification record

All rows are **NOT RUN**. This is a repeatable checklist, not measured results. Run the same tests on the pinned original Gadgetbridge and still. using a known working Active 2 (round Standard or Premium/NFC) and record model and firmware separately. Never publish actual keys, health records, watch addresses or unredacted logs. Use test profiles and synthetic fixtures for import/deletion/permission exercises. Do not unpair or factory reset a working watch solely to test; ensure a working recovery path first.

## Test setup

| Field | Record locally |
|---|---|
| Date/time, time zone and tester | |
| Phone model, Android version/security patch | |
| Watch model/variant, firmware, Zepp OS version | |
| Upstream source commit/version and installed signer | |
| still. version, APK SHA-256, signer SHA-256 | |
| Watch/phone battery at start, tracking and AOD settings | |
| Provisioning method, confirmation that key is stored privately (never record key) | |
| Test case IDs, pass/fail, sanitized reproduction and evidence paths | |

Use statuses NOT RUN / PASS / FAIL / UNSUPPORTED (with device evidence). `Native` means redesigned source exists; `fallback` means the upstream code or route remains; neither is proof of runtime parity.

## Feature parity and verification

| ID | Capability | Source path / status | Procedure and expected result | Result |
|---|---|---|---|---|
| B01 | Build and launcher | Native | Clean debug install, sole still. launcher, no extra permissions on launch beyond needed features; restart. Test minified signed release separately. | NOT RUN |
| B02 | Pairing / authentication | Fallback, hardened entry | Use correct existing key; masked field and screenshot block; no session-key value in sanitized logs. Try invalid key only on test device; retry successfully. | NOT RUN |
| B03 | Reconnect / disconnect | Native request, upstream service | Toggle Bluetooth, disconnect, leave range, reconnect, restart phone, screen off/Doze. Verify status and successful data transfer, not only UI. | NOT RUN |
| B04 | Manual sync / backlog | Native request, upstream service | Record with disconnected phone overnight, reconnect, sync several days; compare record counts and timestamps against upstream. | NOT RUN |
| B05 | Quiet status notification | Upstream service, renamed | Low-importance channel, no sound/heads-up; minimize/disable channel and deny permission where supported; verify foreground service behavior and actual reconnection. | NOT RUN |
| H01 | Heart rate / resting HR | Native mapping | Compare latest, resting, timestamps and 24h chart to upstream; no interpolation of gaps. | NOT RUN |
| H02 | Steps/activity | Native mapping | Compare daily steps, explicit zero, partial sync and local midnight; inspect history. | NOT RUN |
| H03 | Sleep / naps | Native mapping | Compare duration, labeled stages and timeline; handle no sleep, late night, daytime naps and DST. | NOT RUN |
| H04 | HRV and SpO2 | Native mapping | Compare units and recorded values to upstream; confirm device-specific support; unavailable must not equal zero. | NOT RUN |
| H05 | Respiratory rate / temperature | Conditional mapping / limitations | Confirm actual providers and recorded samples, no implied skin-temp deviation when unsupported/unverified. | NOT RUN |
| H06 | History | Native + fallback | Week/month/year, day drilldown, date/time-zone change, missing data and large backlog; workout detail via upstream. | NOT RUN |
| D01 | Health monitoring settings | Native quick controls + fallback | Compare capability-reported HR interval, advanced sleep, SpO2, stress; read back actual watch value after request and reconnect. | NOT RUN |
| D02 | Display / AOD / other settings | Native AOD + fallback | Verify actual watch response, scheduled AOD and unsupported choices via original UI; no unconditional defaults. | NOT RUN |
| D03 | Watchfaces/apps/firmware | Fallback | Test known compatible local face/app install and interrupted safe transfer; verify incompatible file rejection. Do not flash firmware for casual tests; use a recoverable device and explicit consent. | NOT RUN |
| D04 | Alarms/reminders/calendar | Fallback | Add/remove on test watch; verify schedule/time-zone change and permissions. | NOT RUN |
| D05 | Notifications / calls / DND | Fallback | Test opt-in forwarding, allow/deny apps, quiet hours, content privacy, disabling and permission revocation. | NOT RUN |
| D06 | Media and find device | Fallback | Validate controls with supported player and watch; test find phone/watch. | NOT RUN |
| D07 | Other devices | Preserved upstream source | Exercise representative non-Active2 paths with known hardware/fixtures, including non-Zepp and unsupported capabilities. | NOT RUN |
| I01 | Breezy Weather | Native cache + upstream receiver | Enable intake; test actual renamed-package discovery, correct forecast/freshness/time and watch delivery. Disable intake and test rejection; synthetic malformed/oversized payload tests separate. | NOT RUN |
| I02 | Health Connect | Fallback | Explicit permission, supported health types/units, revoke and verify stop; no health sharing without consent. | NOT RUN |
| I03 | Sleep as Android / automation | Fallback | Verify package/intent contracts after rename and user opt-in. Test unrelated callers cannot access protected data. | NOT RUN |
| I04 | Network helper | Deliberately disabled mainline | Install helper on test phone, verify no still. bind/request and no Internet permission; separately check Bangle.js variant not shipped as still. | NOT RUN |
| P01 | Daily export | Native | Single selected watch, 1–31 dates, compare CSV/JSON values and units, missing/zero, no auth keys/identifiers, cancel picker, deny provider, no automatic cloud upload. | NOT RUN |
| P02 | Backup and restore | Fallback, warning | Dummy local backup and restore, explicit warning, no secret sharing, compatibility with upstream export; note backups are plaintext. Test failure/recovery without real data loss. | NOT RUN |
| P03 | Credential storage | Pending | Review all access paths and implement/test Keystore-backed strategy, import, upgrade, failure recovery, deletion. Current source still stores upstream plaintext preferences. | NOT RUN |
| P04 | Forget/delete | Native confirmation, fallback routine | Only on disposable data/watch; named confirmation, correct device only, optional folder deletion, no silent switch, recovery. | NOT RUN |
| P05 | Manifest and IPC privacy | Static gate + pending runtime | Inspect actual signed manifest, exported components, permission requests, backup rules and third-party caller tests. Test screen capture protections; review logs before sharing. | NOT RUN |
| P06 | Dashboard preferences | Native | Hide/reorder/restore, relaunch; unchanged collection/history/export. Large fonts/TalkBack, focus order, 48dp touch targets, stage labels independent of color. | NOT RUN |
| W01 | Watchface | Source only | Assigned unique developer ID, Zeus build, simulator, recognized ZAB, standard and NFC firmware. Normal/AOD rendering, 12/24h, midnight, counter bounds and safe uninstall. | NOT RUN |
| R01 | Battery/reliability | Pending | 48–72-hour matched upstream and still. runs, same settings/phone workload and stock watchface. Compare watch/phone drain and sync success. Repeat with still. face. | NOT RUN |
| R02 | Upgrade | Pending | Signed same-package/same-signer upgrade, no lost records/settings; different signer rejection; local import from upstream, never directly read its private app data. | NOT RUN |

## Battery and reliability comparison

Use the same device, firmware, tracking intervals, AOD, screen time, workout workload and phone usage. Record initial/final percentages, duration, number of attempted/successful syncs, disconnects, recovery times and missed data intervals. Record charge interruptions. Alternate runs or repeat to reduce day-to-day variability; a single run is not proof of improvement. Compare drain as percentage points per hour; record raw values. Agree acceptable regression bounds before testing, not after. A severe regression, missing records, pairing failure or unsafe data disclosure blocks release. Compare watchface battery separately so frontend and watchface effects are not confounded.

## Release record

- [ ] Pinned source and dependency/submodule provenance documented; build and tests pass.
- [ ] APK signature and static checks pass; compiled manifest/permissions/exports reviewed.
- [ ] Device matrix completed; unsupported/unverified capabilities disclosed; no fabricated data.
- [ ] Offline integration, pairing, backup, credential strategy, permissions and privacy reviewed.
- [ ] 48–72-hour baseline comparison meets pre-agreed thresholds.
- [ ] Release build installed and smoke-tested on target hardware, including an upgrade and restore.
- [ ] Watchface built and independently validated before offering its installable package.
- [ ] Corresponding source, AGPLv3/license/attribution, setup/privacy notes and known issues available.
- [ ] APK SHA-256 and public signer fingerprint recorded; no private key or personal data in release assets.

Until these are satisfied, label the build a development snapshot, not a production release.
