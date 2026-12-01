# still. Dev 5.4 — profile and reference context

Development source and interactive browser mockup, not a compiled or hardware-verified Android release. This increment adds context to existing measurements rather than more dashboard cards, scores or notifications.

## Optional profile

Device > App settings > Profile opens a compact review of the existing Gadgetbridge profile (birth date, sex, height, weight, step length). Edit watch profile opens the original AboutUserPreferencesActivity and retains its existing device configuration behavior. The still. review itself does not change settings or transmit profile information. Use these details explicitly confirms the displayed valid birth date and, if recognized, sex. Missing age/sex is never replaced with upstream default-valued getters. Only matching confirmed raw values are used. Editing/importing different values invalidates the corresponding confirmation; review again. Stop personalized comparisons clears confirmation. The exact reviewed birth date and sex are retained locally as confirmation metadata in existing app-private preferences; the upstream profile remains the single source of profile settings. Profile settings are global upstream, not per watch. Compare only your own records. Height, weight and step length remain upstream watch-estimation inputs, not reference-table inputs. No name or new profile database. No added Internet permission.

## Evidence in existing metric details

- VO2 max: age at the selected recording date (not current age), sex, 20–89 years only. A recorded estimate is required. Display reference group median and P25–P75 (middle 50%) in mL/kg/min. Exact decade bins, no interpolation, ranking, diagnostic labels, or inferred percentile. Laboratory tests differ from watch estimates; do not treat these as equivalent.
- Sleep: adult age-group guidance, not a medical reference range. 18–60: at least 7 hours; 61–64: 7–9 hours; 65+: 7–8 hours. No age-specific recommendation for missing/unconfirmed age or children. Daily recorded sleep does not establish sleep adequacy.
- Steps: around 7,000 daily steps as population-level research context, not a goal, limit or universal prescription. Observational associations do not establish causality.
- Intensity minutes: WHO adult weekly guidance, 150–300 minutes moderate or 75–150 vigorous activity, or equivalent combination. The watch's intensity categories are not validated as equivalent to WHO definitions; no goal progress is computed from them.
- Each reference has expandable source and method text. Tables and descriptions are embedded in local source and do not require a network request. No new demographic fields in daily export (schema 4).

### Source provenance

1. Kaminsky LA et al., Updated Reference Standards for Cardiorespiratory Fitness Measured with Cardiopulmonary Exercise Testing: Data from the Fitness Registry and the Importance of Exercise National Database (FRIEND), Mayo Clinic Proceedings, 2022; DOI https://doi.org/10.1016/j.mayocp.2021.08.020. Study co-author James E. Peterman's FRIENDanalysis published table, 2022 treadmill CPX, RER >= 1.10: https://rdrr.io/github/JimPeterman/FRIENDanalysis/src/R/FRIENDpercentile.R . P25/P50/P75 transcribed from the 14 decade/sex groups in that specific table; no synthetic values.
2. CDC, About Sleep, May 2024: https://www.cdc.gov/sleep/about/index.html . Adult groups draw on AASM/SRS consensus (2015) and National Sleep Foundation (2015).
3. Ding D et al., Daily steps and health outcomes in adults: a systematic review and dose-response meta-analysis, Lancet Public Health, 2025; DOI https://doi.org/10.1016/S2468-2667(25)00164-1 .
4. WHO guidelines on physical activity and sedentary behaviour, 2020: https://www.who.int/publications/i/item/9789240015128 .

## Overnight personal reference charts

Expand Vitals, then an individual measurement. The chart uses the exact per-night metric values used by Vitals, based on the recorded asleep intervals (main sleep). Missing nights remain gaps; no daytime-average substitution. The chart includes the selected day plus up to 28 preceding days. Its shaded band is the selected night's historical reference (previous 28 days, minimum 14 available nights for that metric, 10th–90th percentiles). It is a static band anchored to the selected date, not a retrospectively changing baseline for every plotted point. Median and band are descriptive; an observation outside the band is not necessarily unhealthy. The method is a local design choice, not a clinically validated algorithm or Apple Vitals reproduction. No new sensor polling or background data collection; reuse existing bounded nightly calculations. No alerts or combined score.

## Verification

Passed local Kotlin domain suite (including all 14 FRIEND groups, exact birthday boundaries, missing/unconfirmed/changed profile values, adult guidance, reference band inputs, sleep, weather, workout, lifecycle and export regression tests). Eight browser suites passed against the Dev 5.4 mockup, including explicit confirmation, historical age changes, missing values, source expansion, chart-linked references and clearing profile. Browser example data and profile editor are illustrative, not Android screenshots. Configuration/weather checks, release-tool fixture tests, settings-route checks and selected source privacy invariants also passed. Android SDK preflight remains blocked by missing SDK; native Compose compilation, real profile editor roundtrip, permissions, BLE, physical-watch metric availability and runtime interactions remain unverified. No APK is included. Mainline suffix -still-dev.5.4, versionCode 270; upstream identity and export schema unchanged.
