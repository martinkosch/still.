# Dev 5.2.1 — first audit correction: interactive timelines

**Status: source candidate only. Native Android compilation and watch testing remain blocked.** Based on the supplied Dev 5.1 archive. Mainline application ID `org.still.companion`, version suffix `-still-dev.5.2.1`, versionCode `262`. The package identity and existing data/backend are retained. The static APK verification script expects 262 by default.

## Changes

- History has an independent calendar anchor. Weeks are Monday–Sunday, months have their real lengths, years include leap days. Left/right moves whole periods; Current returns to the current period. The current period has empty future slots, not fabricated data. The default card headline is the latest recorded daily summary inside that period, not the period mean.
- History values retain their actual semantics: heart rate is the mean of valid activity samples for that local day (explicitly titled Average heart rate); steps are the sum of recorded step intervals, sleep is the longest session ending on that day (Main sleep duration), resting HR/HRV/SpO2/respiration are the latest valid daily sample. Day selection uses the calendar date, not the raw sample timestamp of a daily aggregation. Today still uses actual latest readings; its date remains independent and follows local midnight and time-zone changes when not browsing a past day (30-second clock check and resume refresh).
- A reusable Compose timeline provides tap and horizontal drag selection, crosshair, selected-point value and timestamp above the chart, persistent selection after release, and Latest reset. History selects individual local date slots even across daylight-saving changes. Daily charts select original samples rather than chart-decimated points. Snap tolerance is 5 minutes for HR and 15 minutes for sparse provider metrics; unrecorded locations outside that tolerance show no recorded value. A selection near a real point shows that point's actual time, not an interpolated value. Lines break at missing days or daily time-series gaps over 5 minutes. Step/sleep daily histories are bars, with a thin baseline mark for recorded zero. Vertical scroll remains available. Accessibility actions allow moving through dates or samples and clearing selection.
- Native Today heart-rate and sleep-stage timelines and detailed recorded resting HR/HRV/SpO2/respiration charts share the interaction. Sleep scrubbing shows the recorded stage interval, its start and end and duration. No new sensor, polling task or Bluetooth connection. History's detail dialog displays only the selected metric's period chart and provenance, not an unrelated Today reading. Daily detail is separate. The repository retains existing data and providers and uses a separate calendar query span; activity history reads at most seven days per chunk. Future calendar dates are not included in the normal historical query. Duplicate conflicting time samples are excluded. Export schema is unchanged; raw timeline samples are discarded before keeping export summaries.
- The full HTML browser mockup now derives illustrative values, date navigation, charts and sleep-stage durations from consistent synthetic day data. Desktop drag, mobile touch, keyboard selection and missing days are interactive. The default current week may contain only one day (the simulated date is Monday, 30 Nov 2026); use Previous period to view a complete week. Device, legacy handoffs, and existing dialogs remain from Dev 5.1.

## Verification

Run from the project root:

```sh
bash still-tests/run-domain-checks.sh
bash still-tests/run-weather-checks.sh
python3 still-tests/test-release-tools.py
node still-watchface/tools/check_face.js
# Optional browser test: install Python playwright and Chromium; set CHROMIUM_PATH if needed.
python3 still-tests/test-timeline-mockup.py
bash still-tests/preflight.sh
```

Pure Kotlin and Python domain tests exercise leap years, true calendar boundaries, DST, equal local day slots, selection endpoints, missing and measured-zero days, conflict rejection, exact sample selection, unrecorded gaps and sleep stage boundaries, with existing export/domain regression coverage. Browser tests exercise direct drag, mobile tap, clearing selection, independent date state, date-specific example values, missing date, keyboard selection, details, sleep stage inspection and an existing Device weather flow. Kotlin syntax parsing is not Android type-checking or Compose runtime verification. The local preflight is blocked by the missing Android SDK. No APK is provided.

## Scope and next audit increments

The first increment deliberately does not change all health aggregation definitions, settings, weather parsing, credential storage, pairing, workouts or stress. Main sleep still excludes naps; the Today temperature placeholder and respiration label still require the next metric-correctness pass. HRV/SpO2/respiration chart availability depends on actual samples, and no new raw step/workout timeline is exposed in this increment. Optional haptics, zoom/pan, synchronized multi-metric workout charts, chart selection across navigation/recreation, complete TalkBack behavior, native gesture/scroll arbitration and performance on year-long datasets require later work or Android testing. Dates and timestamps use the phone's selected zone; the history grouping and aggregation still require comparison with original Gadgetbridge on the same watch. No claims are made about the watch's firmware-specific measurements. The existing Device screen, first-run flow, cache acknowledgement and weather validation issues identified in the audit remain outstanding.

On an SDK-equipped machine, run the preflight and `bash still-tests/build-debug.sh`. On the phone verify tap/drag at both ends of a chart, sparse points, empty and current partial periods, DST changes, vertical scroll versus horizontal drag, large font sizes and TalkBack actions. Compare displayed values and dates with the underlying provider records and original Gadgetbridge. Do not treat the browser preview as a native screenshot.
