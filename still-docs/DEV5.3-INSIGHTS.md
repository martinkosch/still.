# still. Dev 5.3 — recorded health insights

Based on the exact Dev 5.2.7 source archive. Mainline version 269, suffix `-still-dev.5.3`. This is source, domain tests and a browser reconstruction, not an Android-compiled release.

## Information architecture

Today retains its original health cards and Main sleep. A collapsed **Vitals** section compares the selected date's main sleep with the previous 28 calendar days; **More measurements** only appears for recorded wrist temperature, PAI, moderate/high intensity minutes or workout VO2 max. History retains the eight original trends and Workouts entry. Two collapsed groups, **Sleep & temperature** and **Fitness & activity**, contain additional recorded trends. They are omitted if none of their fields has a value in the selected period. All new History charts use the existing interactive selection component; no new tab or redesign of Device. Existing full Gadgetbridge settings and workouts remain available.

## Vitals method

- Isolate the explicitly selected watch; load the reference only when the section is expanded. No extra Bluetooth reads, sensor scheduling, persistent database or export of derived baseline statistics. Run provider/database reads on the IO dispatcher. Check cancellation between sessions. Reference re-evaluates for the selected watch, local date, time zone and health revision.
- Use the existing deduplicated and validated sleep sessions ending on a local date. Select main sleep by longest recorded asleep time (at least three hours for this view); include only actual provider intervals classified as asleep. Exclude awake and missing intervals, invalid/conflicting samples, timestamps after the current clock, other watches and other sessions. Main-sleep duration is used only if the session has complete temporal coverage; no extra sleep is added to this metric. The existing Today and exported **Total sleep** still includes additional recorded sessions.
- For heart rate, HRV, SpO2, respiration and explicitly wrist-located skin temperature, take the median of recorded measurements during actual asleep intervals. These are observed samples, not time-weighted all-night estimates. Dense heart-rate and wrist-temperature readings need at least three samples spanning 30 minutes. Sparse sensors need at least one valid sample; the UI shows the number of readings, and does not infer a full night of coverage. Aggregate HRV or SpO2 readings reported at wake time rather than inside a recorded sleep interval are deliberately excluded.
- Compare with one corresponding median (or duration) per night for the previous 28 local dates, excluding the selected date. Require at least 14 eligible nights for each metric independently. Typical range is the linearly interpolated empirical 10th–90th percentile; baseline is the median. Above/below usual refers to the observed range, not health, risk, clinical normality or treatment. No combined score, demographic norms, medical alert or readiness inference. Display rounded values and sample/night counts; no padding or imputation of missing nights. Wrist temperature difference is current sleep median minus historical sleep median, not a deviation in body/core temperature.
- Baseline is current query result, not a persisted historically frozen score. Time zone changes, firmware/provider behavior and imported records can change it. Actual Active 2 sample cadence, precision and comparability must be verified. No personal bands over historical charts in this increment; that would require computing a baseline as of each individual date.

## Additional daily fields

| Field | Upstream source | Display / validation |
| --- | --- | --- |
| WRIST_TEMPERATURE | TemperatureSample provider; Huami fetch code stores Celsius as raw/100 and sets TYPE_SKIN and LOCATION_WRIST | Latest valid Celsius reading per local day; require both explicit type and location, 10–45 C. Deviation appears only in Vitals with sufficient baseline. History temperature reads are bounded in seven-local-day chunks and retain latest daily values. The previous TEMPERATURE deviation enum remains an unavailable legacy field rather than being silently redefined. |
| SLEEP_SCORE | supportsSleepScore + getSleepScoreProvider | Latest valid watch score 1–100 per local day, watch estimate; not attributed to an individual session. |
| PAI | supportsPai + getPaiSampleProvider | Latest stored total PAI; never sum across days or samples. Zero is valid. |
| INTENSITY | supportsPaiTime + same PAI provider; Huami fetch labels duration fields minutes | Latest stored moderate + high minutes, unweighted, not Apple exercise-ring minutes. Reject negative or >1500 total. No extra summation across samples. |
| VO2 | BaseActivitySummaryDao, same device ID, completed workout end in range; ActivitySummaryEntries.MAXIMUM_OXYGEN_UPTAKE, UNIT_ML_KG_MIN | Latest valid recorded workout estimate for each local end date, 1–100 ml/kg/min. No carry-forward on missing days, no invented cardio-fitness data. |

Only expose native provider values that pass validation, and hide new groups with no data. Existing first-run, watch selection, permissions, exports and offline controls remain. Individual sensors and summary fields may not actually be available on Active 2 firmware; capability declarations and parser code do not prove this.

## Sleep and workout detail

Main sleep details add recorded asleep/session ratio (only when all intervals are accounted for), recorded awake duration where known, and count of internal recorded awake intervals between asleep intervals. This is not a clinical sleep-efficiency measure based on independently measured time in bed. Watch sleep score remains a separate latest daily estimate; no additional sleep score is computed.

Workout statistics are collapsed and only present fields with valid numeric values and exact upstream units. ZeppOsActivitySummaryParser maps MAXIMUM_OXYGEN_UPTAKE, WORKOUT_LOAD, TRAINING_EFFECT_AEROBIC, TRAINING_EFFECT_ANAEROBIC, PACE_AVG_SECONDS_KM, CADENCE_AVG, STRIDE_AVG, ELEVATION_GAIN and CALORIES_BURNT. Pace must be seconds/km (not swimming seconds/100m), cadence spm, stride cm, elevation gain m, active calories kcal. Training-effect numeric proto3 defaults lack presence bits; omit ambiguous zero values for these optional workout fields, so a genuine zero may also be absent. Reject out-of-range values. Retain the existing linked charts and upstream detail screen. Load is per workout, not Apple-style acute/chronic load or recovery status. No normative VO2 comparison without demographic context, no invented HR recovery or readiness. Bedtime consistency, cumulative training-load reference, recovery time and stage percentages are not added in this increment. Existing upstream features remain accessible.

## Exports

Daily CSV/JSON schema version 4 has 14 metric rows per local date (previous 9 plus five above), same row format, source label, time zone, UTC timestamp and availability. Personal reference ranges and workout-specific extra fields are display-only, not raw records in this daily export. Backup and export behavior unchanged otherwise; no credentials, aliases, raw routes or sensor streams in these summaries. Existing local full backups remain available with their warnings.

## Verification

- Pure Kotlin domain checks: previous regressions plus asleep-only interval filtering, conflicting and missing samples, 14-night threshold, percentile and past-date isolation, sparse measurements, sleep efficiency/interruptions, positive and invalid workout fields and supplementary export values. Independent Python parses both CSV and JSON fixtures and verifies equivalent fields.
- Six previous browser suites and a new mobile Vitals/fitness test: collapsed groups, available/missing dates, dynamic readings, sleep and workout detail, focus handling and interactive history. Browser mockup uses deterministic illustrative samples, not device data; generated screenshots are not native screenshots.
- Java configuration and weather checks, settings route checks, 10 release-tool fixture tests, and source privacy invariants. Watchface mock checks unchanged.
- Android preflight: JDK 21 exists; Android SDK missing. No Android compilation, instrumentation, actual Active 2 sync or battery tests. Verify new provider calls and native Compose layout/gesture behavior in the first compiled build. Actual VO2, PAI, wrist temperature and sleep score availability must be checked on the target firmware. Reference calculation and grouped UI are not a medical device or Apple-equivalent algorithm.

Run `bash still-tests/run-domain-checks.sh`, `python still-tests/test-vitals-mockup.py`, and `bash still-tests/preflight.sh`. Build with `bash still-tests/build-debug.sh` in a properly provisioned environment. Retain upstream AGPL notices and source distribution obligations.
