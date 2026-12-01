# Dev 5.2.2 — audit step 2: measurement correctness

**Status: source candidate, not an Android-compiled build.** Mainline app ID `org.still.companion` retained, version suffix `-still-dev.5.2.2`, versionCode 263. Based on exact Dev 5.2.1 source. No database or Bluetooth schema change; no new tracking, internet permission or privacy controls.

## Health definitions

- **Total sleep (Today, History and export):** sum of the provider's recorded asleep intervals across distinct non-overlapping sleep sessions ending on the selected local date, including unclassified asleep (`SLEEP_ANY`). Awake intervals and unrecorded gaps do not count. The longest session by time asleep is Main sleep; other sessions are Additional sleep, since the provider does not necessarily distinguish naps from split sleep or shift-work sleep. Today displays the main timeline and individual additional-session time/duration rows; the sleep detail displays each timeline and allows independent scrubbing. Date and time are visible for cross-midnight sessions; ambiguous repeated local hours include UTC offset. The upstream may already have estimated or synthesized stages; no claim of raw or clinical sleep-stage accuracy. The phone's local zone defines the wake date; these totals may differ from Zepp's sleep-day rules.
- Same-stage overlapping or duplicate intervals are merged, equal normalized sessions deduplicated. Conflicting stage intervals or distinct overlapping sessions make affected days ERROR rather than double-counting or guessing a revision. The repository requests nearby sessions at date/period edges for consistent overlap checks; existing provider lookback and revision behavior still apply. Unknown stage gaps are not labeled as sleep. Fully unclassified asleep is shown as its own stage and does contribute to sleep duration; absent classified stages say Not reported when the session is incomplete/unclassified, or 0 min when it is completely classified. An entirely empty/awake-only session is not evidence of a zero-sleep day. History leaves days with no usable total blank, even when other days in that period are available (per-day error markers are not implemented).
- **Measurement times:** dashboard HRV, SpO2 and respiratory rate show the actual provider sample timestamp in the selected day's time zone. Resting HR has its timestamp. Steps show Through (last recorded interval), and sleep Last session ended rather than implying the summary itself is an instant measurement. History continues to show daily summary date and its selected actual value, not a rolling average. HRV values display up to one decimal rather than always rounding to an integer. Sensor readings are estimates, not continuous live signals or clinical measurements.
- **Respiration:** label Sleeping respiratory rate if upstream declares sleep respiratory rate but not general respiratory rate (as in the supplied Zepp OS coordinator); otherwise use Respiration. Export source identifies the sleep-only data. Capability flags are not physical firmware verification.
- **Skin-temperature deviation:** remove placeholder from both health tabs and dashboard customization, including previously saved layouts. It is not implemented; restore the card only when a valid baseline and device-specific mapping exist. Declared unsupported optional metrics are also omitted from populated health views. Missing/error values for supported metrics still have explicit status. The primary heart-rate card remains fixed. Export retains all eight stable metric IDs, including unverified/unsupported temperature, regardless of UI visibility.

## Export compatibility

Schema version is now **2** (same CSV columns, JSON fields and eight metric identifiers). SLEEP changes from longest session only in schema 1 to total recorded sleep sessions ending on that local date in schema 2; `recorded_at_utc` for SLEEP is the end of the last included session. Source describes the aggregation. Consumers must not silently combine schema 1 sleep totals with schema 2 totals as equivalent. All other metric units/aggregation and file privacy boundaries are retained. The export path discards both main and additional raw session timelines before serializing daily summaries. This revision does not encrypt exports or change the legacy backup format.

## Tests and limitations

From the project root:

```sh
bash still-tests/run-domain-checks.sh
python3 still-tests/test-metric-mockup.py
bash still-tests/run-weather-checks.sh
python3 still-tests/test-release-tools.py
node still-watchface/tools/check_face.js
bash still-tests/preflight.sh
```

Tests cover main/additional totals, DST, sessions ending exactly at midnight, duplicate and overlapping sessions and stages, unclassified sleep, gaps and measured zero stages, respiration labels, dashboard preference migration, and CSV/JSON schema 2 parsing. Browser regression includes main/additional sleep details, unspecified stage, no unsupported temperature placeholder, timestamp labels and the previous direct scrub, calendar and touch checks. The browser uses synthetic data only. Weather, release-tool and watchface mock tests remain green. Android preflight still fails for missing Android SDK. No APK, no hardware test and no runtime validation of the new repository or Compose screen. A successful local Kotlin domain compile does not type-check the Android code. On an SDK-equipped phone compare main sleep/extra sessions, wake dates and stage durations against the original provider and verify real timestamp and layout behavior, especially DST and non-round device capabilities. The existing Device/pairing/state/weather/acknowledgement/workout/stress audit findings are unchanged and are separate future increments. Native haptics, zoom/pan and workload/performance tests remain pending.
