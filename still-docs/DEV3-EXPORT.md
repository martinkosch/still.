# Dev 3 — export contract and verification

**Status:** source implementation; the Kotlin domain/serialization tests passed with synthetic fixtures. Android runtime, database integration and hardware are not verified. These exports are daily summaries, not a complete native backup or medical record.

## Use the new export

1. Open Device > Data management > Export health data. Check the named watch in the dialog. When several watches exist, choose the intended one in Device first. Device addresses are not included in the exported file or saved in activity state.
2. Enter first and last local dates (inclusive), 1–31 consecutive dates; or use the 1d / 7d / 30d presets ending on the date last selected in the health view. Future dates and dates outside the existing signed epoch-second provider range are rejected. The displayed time zone is captured for the date range.
3. Choose CSV or JSON and Review export. The preview reports the count of daily metric rows, rows with recorded values, and any read-error rows. The export only writes after Choose location and successful document-picker selection.
4. Select an on-device folder if the file should remain local. The filename contains only the date range and extension. The selected Android document provider can access the file; a cloud provider may upload it. The output is unencrypted UTF-8 health data. Store it privately, encrypt it at rest if needed, and delete external copies separately when no longer wanted.

If a read fails completely, no export file is created. If individual metrics cannot be read, ERROR rows remain in the file and are counted in the review. The date range is read a day at a time; it is not an atomic historical snapshot if new sync data arrives during the operation. Device selection is exact and preparation fails if the chosen watch disappears before a subsequent day's read. Existing records on a disconnected watch may still be exported. A failed/interrupted document write may leave an empty or partial file. An activity recreation discards the in-memory prepared data; a delayed picker result without matching prepared data is not written. Check the final document after saving.

## Schema version 3 (Dev 5.2.6)

Schema 3 retains schema 2 fields and sleep semantics, adding the STRESS metric identifier. Schema 2 revised the SLEEP value to total recorded non-overlapping sleep on the wake date rather than only the longest session in schema 1. Treat the schemas as semantically different; fixed row-count readers must update.

Both formats use the same nine metric identifiers for every day. JSON stores export metadata once and daily records in `rows`. CSV repeats the metadata in every row, with the following headers:

```
schema_version,exported_at_utc,device_model_code,time_zone,local_date,day_start_utc,day_end_utc_exclusive,metric,value,unit,availability,recorded_at_utc,source
```

| Field | Meaning |
| --- | --- |
| `schema_version` | Integer 3 |
| `exported_at_utc` | UTC ISO-8601 instant when preparation completed |
| `device_model_code` | Stable upstream DeviceType enum name, not a unique identifier or user alias |
| `time_zone` | ZoneId used for the local calendar boundaries |
| `local_date` | ISO local date, YYYY-MM-DD |
| `day_start_utc` | Inclusive start of that local date as UTC ISO-8601 instant |
| `day_end_utc_exclusive` | Exclusive start of the next local date (may be 23 or 25 hours later) |
| `metric` | Stable Metric enum name below |
| `value` | Finite numeric value, or blank CSV / null JSON |
| `unit` | Unit of the value; present even when unavailable |
| `availability` | AVAILABLE / MISSING / UNSUPPORTED / UNVERIFIED / ERROR |
| `recorded_at_utc` | UTC recorded timestamp when supplied by the mapped metric, otherwise blank/null |
| `source` | Upstream/provider or aggregation description if present |

JSON also has `kind: daily_summaries`, `first_local_date`, `last_local_date`, and `rows`. Numeric strings in the CSV use locale-independent decimal points; fields are quoted with RFC 4180 escaping and CRLF records. Potential spreadsheet formula prefixes on nonnumeric text are neutralized with a leading apostrophe in CSV; JSON preserves the original text. Unicode, including the degree symbol, is UTF-8. The allowlisted export does not include Bluetooth addresses, names/aliases, settings/preferences, keys, notification content, raw heart-rate samples, sleep segments, workouts, or raw sensor data. A file can still be sensitive even without unique identifiers.

| Metric | Unit | Daily summary |
| --- | --- | --- |
| HEART | bpm | Latest valid recorded activity HR for the local day (not live HR or a daily mean) |
| RESTING | bpm | Latest valid upstream resting-HR sample |
| HRV | ms | Latest valid upstream HRV sample |
| STEPS | steps | Sum of valid recorded interval counts; conflicting duplicates omitted |
| SLEEP | min | Sum of recorded non-overlapping asleep intervals in sessions ending on that local date; includes additional sessions and unclassified asleep, excludes awake/gaps; timestamp is last session end |
| OXYGEN | % | Latest valid upstream SpO2 sample |
| RESPIRATION | /min | Latest valid upstream respiratory-rate sample; source identifies sleep-only capability when applicable |
| TEMPERATURE | °C | Skin-temperature deviation remains unverified/unsupported; no fabricated value |
| STRESS | /100 | Latest valid watch stress sample (1–100); upstream zero/invalid sentinels excluded; device estimate, not a diagnosis |

`AVAILABLE` means a finite value was mapped. `MISSING` means no valid recorded value, not a measured zero. `UNSUPPORTED` reflects upstream capability, not independent firmware proof. `UNVERIFIED` means no validated mapping. `ERROR` means the metric provider read failed or sleep records conflict. Sleep stages and other manufacturer estimates are not clinical measurements. The mapped sources and status must be compared to original Gadgetbridge on the same watch and firmware before relying on them. These exports are not intended for restoring the upstream database; use the existing full backup/restore if necessary.

## Privacy boundaries

- No new storage or internet permission is required for the document picker. The private mainline manifest must be verified after compilation. The new export path skips the settings and weather reads; the underlying upstream provider behavior is not a full security audit.
- Dashboard visibility is a private UI preference, not a change to watch data collection or export content. The new preference file contains presentation options only. It is not included in the original upstream full-backup format; expect to reconfigure it after a full restore or reinstall.
- The former optional general screen-protection flag was removed in Dev 5.1. Credential entry protection remains.
- Existing upstream full backups include global/device preferences and the database. Those backups may expose authentication keys in plaintext. They are preserved for interoperability and migration, but are **not encrypted by this implementation**. There is no new encryption or Keystore migration for existing credentials. Treat them as sensitive, keep private, and protect them with external encryption. The existing controls remain accessible, including direct legacy navigation that can bypass the new warning.
- The forget action delegates to the original deletion implementation. It removes device-specific preferences (including credentials stored there), database records and cache, and unpairs the watch. Optional removal of the upstream device export folder requires separate selection; other external copies, backups and previously shared data are not removed. It does not promise secure erasure or factory reset. The original code may report errors or incomplete filesystem deletion; check its result. Clearing app storage in Android removes local app state, not independent documents or data already shared with other apps.

## Android verification

Before using real records, compile and verify the actual private APK with `bash still-tests/build-debug.sh`, install on a test phone and run the following. Record Android version, watch model, firmware and upstream build. Start with a disposable test dataset/pairing. Do not delete the only copy of a real dataset.

| Test | Expected result |
| --- | --- |
| Clean install, upgrade Dev 2, app relaunch | Launcher remains still.; default layout for new install; existing database and pairing remain with same package/signature |
| Hide, reorder, restore cards; restart app | Layout saved, heart/resting stay fixed; hidden metrics still accessible in History and export; no watch settings modified |
| Multi-watch selection | Named watch correct; disappearing explicit selection shows unavailable, never another watch's data; manually select another |
| Exports, empty/zero/missing/error metrics | CSV and JSON parse; 9 rows/day; values match corresponding Today cards and units; null differs from zero; error count shown |
| Spring/fall local time changes | UTC bounds span 23/25 hours when appropriate; days and timestamps agree with source |
| Document picker cancel and denied/unwritable destination | No success message unless stream closed successfully; no app-private temporary copy; failed writes warn about possible partial document |
| Rotate/recreate during prepare/picker/write | No wrong-device or stale export; cancelled in-memory payload; inspect potentially empty/partial file after interruption |
| Credential entry, restart, recent apps | Verify credential-entry protection; no whole-dashboard privacy switch |
| Permissions and notification access shortcuts | Open Android settings; return to app and verify actual changes; no new broad permissions |
| Disconnect and reconnect | Existing service state changes; pairing and records retained; explicit disconnect removes last-connected entry |
| Forget confirmation and cancel (disposable pairing) | Cancel leaves data; actual deletion only after acknowledgement; busy/unavailable target rejected; optional upstream export-folder deletion respects choice; verify records/prefs/bonding and re-provisioning |
| Legacy backup/restore | Explicit sensitive-backup warning; verify compatible restoration on isolated data only; never publish the backup |

Run the pure checks on a development machine with Kotlin CLI, Java and Python 3:

```bash
bash still-tests/run-domain-checks.sh
python3 still-tests/check-apk-manifest.py --self-test
```

These tests validate domain behavior and both formats with synthetic fixtures. They do not execute Android Compose, device queries, Android file writes or a physical watch.
