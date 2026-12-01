# still. Dev 5.7 — six recorded-data notification metrics

Replaces the Dev 5.6 metric set, keeping the approved notification design, foreground service, notification channel, click behavior and privacy controls. No home-screen widget, new screen, BLE request, background job, permission or export change. Mainline version suffix `-still-dev.5.7`, versionCode 273.

## Data and units

Compact row: steps, intensity minutes, watch battery. Expanded row adds PAI earned today, today's recorded workout minutes and resting heart rate in bpm. Order is unchanged between the compact and expanded forms for available readings. No clock, date, dividers or new branding. The 20 sp numbers, 11 sp labels, 18 dp icons, 6 dp horizontal spacing, 16 dp row spacing and baseline-aligned smaller non-breaking ` %` are retained. The native notification header uses the existing pulse logo. The app supplies no custom background.

- Steps: sum of valid recorded activity intervals for the selected watch and local date, following the Today calculation.
- Intensity: latest valid same-day PAI moderate + high minutes, never a sum of cumulative snapshots.
- PAI today: `PaiSample.getPaiToday()`, latest valid same-day observation, shown rounded to a whole score; not the seven-day total.
- Workout minutes: elapsed time within today's local calendar boundaries for completed, recorded sessions, merging overlaps and duplicates. Includes pauses in the session span; not a measure of active exercise time. Whole minutes rounded down, with `<1` for a positive duration under a minute. No session records means unavailable, not a confirmed zero. No track parsing or file access.
- Resting heart rate: latest valid same-day measurement from the dedicated upstream resting heart rate provider. Not calculated from ordinary heart rate samples or sleep records. The watch may not supply a resting value on every day.
- Battery: existing valid initialized-device battery level, with non-breaking space before percent.

Daily PAI and intensity share one provider query. The workout query is scoped to the selected device and the current day; it includes completed sessions crossing midnight, clips their spans to today, and rejects future or invalid sessions. The existing coalesced off-main-thread refresh, selected-device isolation, midnight rollover and private lock-screen public version remain. Real zeros are preserved, missing readings omitted. No data are inferred from step length, heart-rate calorie equations or floor estimates. The unsupported calorie, distance and floor notification cells and icons are removed, not silently replaced by workout-only calorie or distance totals.

## Verification

Local Kotlin domain tests passed, including duplicate/future/conflicting samples, daily PAI, actual zeros, overlapping and midnight-crossing workouts, resting-rate validation, locale formatting and selected-watch isolation. Previous domain and export checks passed. Static notification resource and lifecycle checks, browser preview at 320/390/800 CSS px, light/dark mode and missing-data behavior, configuration, weather and release-tool tests passed. These do not establish native Android behavior.

Build preflight remains blocked by the missing Android SDK. The supplied upstream snapshot also lacks Git history and the pinned external submodule contents. Actual Active 2 firmware support, date semantics, update frequency, native rendering and battery impact require phone/watch testing. No APK is included. Resting-rate availability may depend on the watch's own algorithm, but this app does not read or require sleep records for the notification.

Build instructions remain in START-HERE.md. The incremental patch applies to the complete Dev 5.6 archive. The browser preview is illustrative, not live data or a native screenshot.
