# Local companion snapshot bridge — interface v1

**Implemented:** phone schema-1 preparation/encoding, a bounded chunk/acknowledgement sender, watch validation/receiver, and a temporary-file/readback/rename storage adapter. These have offline tests, including actual Kotlin packets and JavaScript replies. **Still missing:** the verified authenticated Bluetooth channel adapters that connect still. to the Active 2 mini-program, real device acceptance and synchronization UI/scheduling. No remote endpoint or background BLE service is added. See [the application transfer protocol and offline checks](BRIDGE-PROTOCOL.md).

## Payload

Write UTF-8 JSON to the Dashboards mini-program's private `/data/snapshot-v1.json` (read with `@zos/fs` relative filename `snapshot-v1.json`). Provisional mini-program ID: 19082006. Max size 16 KiB. Example for tests only; timestamps must be real UTC seconds at runtime:

```json
{
  "schema": 1,
  "weather": {
    "observedAt": 1796033520,
    "tempC": 8,
    "feelsLikeC": 5,
    "lowC": 4,
    "highC": 10,
    "windKmh": 12,
    "rainPct": 20,
    "condition": "partly-cloudy"
  },
  "hrv": {
    "kind": "nightly",
    "measuredAt": 1796020920,
    "ms": 56
  },
  "sleep": {
    "endedAt": 1796020920,
    "avgHrBpm": 54,
    "hrvMs": 56
  }
}
```

Each top-level metric object may be absent. The `weather.feelsLikeC` and `sleep` additions in 0.2.1 are optional and retain schema 1 compatibility. `feelsLikeC` is the provider-reported apparent temperature in Celsius, not watch skin temperature and not a substitute for `tempC`. Convert from Kelvin if the received WeatherSpec uses Kelvin, and reject missing/sentinel values before conversion. If the sharing payload omits apparent temperature, use Breezy Weather's local data-sharing interface if supported, or leave it absent. `sleep.endedAt` is the actual session end in UTC seconds; `avgHrBpm` and `hrvMs` must describe that session, not daytime or resting HR. Either may be omitted. Expire after 36 hours, and only display when the end time agrees within 15 minutes with the inferred latest occurrence of the native sleep end minute. Zepp does not expose an absolute session date in `getInfo`; verify the inference across date/DST changes on hardware before using it. Numbers are JSON numbers, not strings. Weather timestamp is the actual observation/forecast issuance time, not the last Bluetooth transfer. Daily high/low apply to the user's local date; when that date changes, the phone should invalidate or replace the forecast. Current implementation hides the weather object after six hours and allows up to 120 seconds of clock skew. HRV must be a genuine nightly value in ms (not Zepp stress, not a fabricated HRV estimate) with actual measurement/session-end timestamp; hidden after 36 hours. If unavailable, omit it. Range checks are defensive, not assertions about clinical normality. Allowed condition strings: clear, partly-cloudy, cloudy, rain, snow, fog, storm, unknown. Invalid field values become missing. Invalid schema, unreadable file and stale timestamps yield no corresponding data. Host tests use synthetic fixtures; the runtime contains no fallback demo data.

## Android integration tasks

- [ ] Inspect current Gadgetbridge Zepp application messaging/transfer capabilities on the Active 2. Do not assume third-party mini-program communication works just because watchface installation or native weather sync works.
- [ ] Choose a local authenticated transfer into the app's own data directory, via a documented Zepp file/messaging interface or a tested Gadgetbridge protocol implementation. If unavailable, consider a dedicated mini-program page transport with explicit synchronization; do not activate continuous widget Bluetooth sessions. Verify all permissions.
- [x] Map accepted generic weather data to the schema in Kotlin, preserving field presence, timestamps and units. The allowlisted payload excludes location/address and credentials. Native watch weather sync remains separate; actual Breezy delivery/fields still need verification.
- [ ] Map optional apparent temperature from the Breezy Weather payload, verifying the exact field and units on the installed version. Do not copy actual temperature into a missing feels-like field.
- [x] Implement session-matched overnight pulse and median HRV aggregation from existing recorded samples. Sparse/missing measurements are omitted; actual device data and session matching remain unverified.
- [ ] Read actual nightly HRV from Gadgetbridge if model/firmware-specific data is available. Preserve meaning, unit and session timestamp. If unavailable, leave absent.
- [x] Implement bounded size/schema checks, temporary-file/readback/rename replacement, duplicate handling and persisted replay/freshness receipts. Only fixed private filenames are used. Independent observation timestamps remain unchanged. Actual native filesystem behavior still needs acceptance.
- [x] Host-test absent/malformed/stale data, clock skew/expiry, partial transfers, cancellation, storage failures and replay/commit retries after restart. These do not replace device disconnect, firmware lifecycle, date/DST and app-update tests. No new internet permission or weather fetch is added.
- [ ] Verify on the physical watch and adjust for actual firmware permissions and API behavior. Until this bridge is built, the native Home weather and the stock Weather app are the practical offline alternatives.


## Optional detail-only fields — current in 0.2.3

The file name and `schema: 1` remain unchanged. As of 0.2.3, the old `pressureHistory` field is ignored by the display parser; the current sender does not produce it and the new receiver rejects unrecognized top-level fields. The phone should not collect or send local barometer or altitude readings. No weather-provider pressure is needed. The old payload without detail fields remains readable; extra pages show missing data. These fields are parsed only when a detail page opens. **The authenticated device channel still needs implementation and verification.** The new histories are not automatically provided by stock Gadgetbridge or Breezy Weather. Do not start new continuous measurements solely to populate a chart.

Example extension (merge into the existing top-level object; example timestamps/values are synthetic, deliberately abbreviated):

```json
{
  "forecast": {
    "issuedAt": 1796033520,
    "localDate": "2026-11-30",
    "sunriseMinute": 480,
    "sunsetMinute": 1000,
    "hours": [
      {"at": 1796036400, "tempC": 8, "feelsLikeC": 5, "rainPct": 10, "windKmh": 12},
      {"at": 1796040000, "tempC": 9, "feelsLikeC": 6, "rainPct": 20, "windKmh": 14}
    ]
  },
  "nightHistory": {
    "generatedAt": 1796035260,
    "throughDate": "2026-11-30",
    "nights": [
      {"date": "2026-11-29", "endedAt": 1795936320, "durationMin": 438, "hrvMs": 59},
      {"date": "2026-11-30", "endedAt": 1796022720, "durationMin": 462,
       "hrvMs": 56, "avgHrBpm": 54, "respPerMin": 14.2, "skinTempDeltaC": 0.2}
    ]
  }
}
```

- **Forecast:** UTC seconds `issuedAt` from provider, not sync time; expires after six hours. `hours` up to 24 timestamped entries; app draws the next 12 hours relative to watch time. Temperature and feels-like °C, precipitation probability 0–100 percent (not mm). Optional `hours[].windKmh` (0–300 km/h) is provider forecast sustained wind speed, not gust speed. The forecast detail shows the last cached current wind from `weather.windKmh` and the maximum of valid hourly wind samples between now and +12h inclusive. No interpolation or assumption of full coverage; an older schema-1 snapshot without hourly wind remains valid, with a dash for the forecast maximum. Local calendar `localDate` and sunrise/sunset minute offsets 0–1439 must refer to that date. Date is displayed explicitly and only accepted within ±1 day of the current UTC date to accommodate time zones; the writer must invalidate/replace the previous day's values at local midnight and not use the wrong location. No extrapolation, no invented rain probabilities. Real observation and forecast objects are independent.
- **Night history:** one primary overnight sleep session per **local wake date** (not naps), `YYYY-MM-DD`; `endedAt` actual UTC seconds. `throughDate` is the last local calendar date in the seven-date display window, including missing nights. `generatedAt` expires after 36 hours, independent of forecast; no refresh of stale health data merely because weather sync occurred. Night records at most 14, only seven calendar dates displayed. Send `durationMin` excluding awake where available, genuine nightly HRV in ms, optional actual overnight mean HR (bpm), nightly mean respiration (/min), and optional **skin-temperature deviation from personal baseline** in °C (not absolute skin temperature, not body temperature). If only absolute skin temperature is exposed, omit `skinTempDeltaC`. The app uses explicit date keys and UTC day arithmetic to place gaps even during DST; the phone is responsible for matching measurement sessions and correct local wake dates. The watch checks plausible date/UTC correspondence, not sleep-session truth. The most recent date is labeled even if missing; do not silently fill it from a different night.
- Each numeric field may be omitted independently. Duplicate timestamps or duplicate dates are rejected rather than overwritten arbitrarily. Invalid dates, malformed, expired or future observations are discarded. Historical means include only available entries. No data from any of these fields is sent outside the device. Total file size remains 16 KiB; choose bounded samples and never embed arbitrary payloads.

### Additional Android work

- [ ] Export up to 12 hours of actual Breezy Weather forecast, apparent temperature and optional hourly wind speed, with source issuance and timezone-aware sunrise/sunset. Preserve missing fields.
- [ ] Export the latest seven local wake dates using Gadgetbridge's actual sleep sessions and validated nightly HRV, respiratory rate, and skin-temperature baseline delta only if model-specific data exists.
- [ ] Test schema-1 backward compatibility, data freshness, DST, local date rollover, missing nights, partial forecasts, duplicate timestamps, source units and atomic file replacement. Retain the previous v1 base fields independently of the optional extension.
