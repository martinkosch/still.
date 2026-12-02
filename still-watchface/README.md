# still. — watchfaces + dashboards

**Version 0.2.8 · compiled development candidate** · Amazfit Active 2 Round standard/premium · 466 × 466 · API target 4.2.

![Home and four secondary widgets](previews/dashboards-collection.png)

A quiet home watchface, with focused, swipeable dashboards for health and environmental data. Essential and Analog remain unchanged; Health, Everyday and Home now use the approved icon-first visual language. Everything runs locally. No network requests, phone account or telemetry in the watchface/mini-program code. The watch itself still needs its separate initial provisioning; Gadgetbridge setup for Amazfit can require a Zepp account and authentication key.

**Local status (2026-12-02):** all five faces and the separate Dashboards app compile with official Zeus 1.10.3 in an isolated container. The 30 face runtime cases and 160 dashboard scenarios pass. Generated installers are under `dist/<project>/<project>.zab`; checksums and archive verification are in `dist/SHA256SUMS` and `dist/verification.json`. No simulator or physical-watch test has run. The custom weather/HRV snapshot transport remains unfinished (see §3). Generated packages are local, ignored build outputs; the source archive itself is not an installer.

**Offline bridge preparation:** the phone sender, watch receiver and safe-replacement filesystem adapter are implemented, with chunk retries, commit acknowledgements and persisted replay/freshness checks. Kotlin-generated packets and expected replies pass through the real JavaScript receiver in host tests. Dashboards initializes an idle receiver; no Bluetooth listener or automatic transfer is connected. The authenticated channel adapter, real firmware filesystem behavior, sync UI and data-source acceptance remain pending. See [protocol, limits and reproducible offline checks](docs/BRIDGE-PROTOCOL.md).

## 1. Collection and navigation

| Installable project | Contents |
| --- | --- |
| `faces/home` | Main screen: date, native weather temperature, centered time, last pulse, steps, battery bar; time-only AOD |
| `dashboards` | One native mini-program, with four Secondary Widgets: Pulse, Outside, Vitals, Sleep, and seven detailed application pages |
| `faces/essential` | Original minimal digital face, date, battery bar |
| `faces/analog` | Unbranded Braun-inspired analog dial, date, yellow seconds hand |
| `faces/health` | Time, pulse, steps, weather temperature range |
| `faces/everyday` | Time, weather, date, battery and pulse |

Select **Home** (or any of the original faces). After installing `dashboards`, use the watch's native widget settings to add **Pulse → Outside → Vitals → Sleep** in that order. On supported firmware the route is Settings → Preferences → Widget, or press and hold an existing widget and use its edit controls. Swipe left from the watchface to reach the widgets; a physical button returns to the main face. System navigation is retained, not intercepted by our code. Remove/reorder other stock widgets as desired.

- Pulse: latest cached HR, central time, today's actual minute history, resting HR and maximum of available samples. Tap graph or value to open the larger chart with min/mean/max, sample counts and 1h / 6h / day ranges. Missing minutes produce gaps rather than interpolation. The graph covers midnight to now; stats are based on recorded minute readings, not an estimate of every beat.
- Outside: weather condition, current and feels-like temperatures, daily high/low, local time, wind speed, precipitation probability and weather data age. Tap the readings to open details, including a 12-hour temperature/apparent-temperature/rain forecast, sunrise and sunset, and a shortcut to the stock weather app. Outside does not access the local barometer or derived altitude; **custom weather snapshot delivery from the phone is not implemented yet**. Home still uses the native watchface weather cache. See §3.
- Vitals: most recent available SpO₂ (past 24h), resting HR, last stress score, last sleep duration; nightly HRV only from a validated local companion snapshot. Tap metrics for details, including reading age for HRV and SpO₂ when timestamps are available and a seven-night HRV trend, respiration and skin-temperature deviation (if supplied by the companion). All fields are estimates or last recorded values, not clinical or continuous live measurements.
- Sleep: last recorded sleep duration and score, centered time, four-row stage timeline (awake, REM, light, deep), deep/REM totals when full stage coverage is available. Tap for a larger timeline, stage totals, and optional overnight average pulse/HRV and a seven-night summary of duration and nightly HRV. Native `Sleep.getInfo()`, `getStage()` and `getStageConstantObj()` provide the data; no new sleep algorithm. Stage estimates are not clinical measurements. Midnight crossing is normalized, unknown or conflicting epochs remain gaps. The API does not expose a session date, so session matching for optional companion summaries is provisional and must be checked on the actual watch.
- All four dashboards use a central clock and no AOD; the watchface handles AOD. The widgets refresh once during construction, on focus, and at most once per minute while focused. Timers stop on pause/destruction. No optical sensor starts, GPS starts, barometer reads or listeners or persistent background service. System firmware remains responsible for regular health recording.
- English and German labels; 24h/12h according to watch settings. Outside uses fixed metric units (°C, km/h). The existing native watchface weather widgets follow firmware temperature preferences; validate on hardware.

The four glance dashboards and their primary detail pages use the same header component. Each pair keeps the same title, latest reading, icon, unit, subtitle, and vertical position. Home and the four widgets share the same 108 px light clock glyphs and coordinates. Home AOD follows the revised active clock position and size; the four other AODs are unchanged. Essential and Analog are unchanged.

### Icon and text alignment

In v0.2.8 the shared design tokens in `shared/design.json` generate `dashboards/shared/style.js` and common clock assets. Titles use 21 px type; primary readings use 42 px type at y=105, with 44 px hero icons (52 × 45 px weather condition tile), 10 px spacing and 18 px supporting text at y=143. Pulse uses a small inline bpm unit on both pages; Sleep moves the moon next to its duration on both pages. Explicit physiology labels remain. All paired headers are produced by `header(kind)` rather than separately tuned layouts. Secondary detail pages use the same title position and style. Home and the four widgets use identical clock assets and center at y=233. Native Health, Everyday and Home place data icons immediately left of values, using reserved maximum-width bitmap slots rather than dynamic text measurement. Fixed native slots can shift the optical group center with value length; verify on-device. Generic weather glyphs on native watchfaces do not claim a current condition.

- Icons use the Tabler Outline v3.55.0 SVG subset in `shared/icons/`, with its common 24 × 24 grid, 2-unit strokes and retained MIT license; the apparent-temperature hand remains yellow. The design viewer renders those vectors directly. Native `IMG` widgets use generated PNG compatibility exports from the same masters. See `shared/icons/README.md`; direct SVG support on the Active 2 has not been established. No emoji/font dependency or animated icons.
- Native Health, Home and Everyday use fixed leading icons and left-aligned native bitmap digits with room for maximum tested values. All icons are normal-mode only.
- Dashboard/detail rows measure each text token at runtime with the documented `getTextLayout` API, lay the icon and text out together via `prop.MORE`, and vertically center visible icon tiles. A conservative width fallback handles measurement errors. Positions adapt to different values and languages. Weather condition artwork is centered by actual ink bounds. No separate plot legend is reintroduced; the existing forecast hand remains directly beside its first valid curve height.
- Keep precise labels and units: HRV, SpO₂, stress, resting pulse, min/avg/max, sleep stages, sample counts and time ranges. Other obvious labels become icons. Navigation, chart data, refresh cadence, permissions, and companion schema are unchanged.

### Detail pages

Outside is now weather-only. Wind and rain probability replace local pressure and estimated altitude. The barometer permission, pressure chart and pressure-history contract were removed. If pressure is ever wanted, use explicitly labeled Breezy Weather provider pressure rather than watch measurements; no pressure field is required or displayed in this release.

![Extended detail views](previews/details-collection.png)

| Enter from | Details | Data source |
| --- | --- | --- |
| Pulse | Tap 1h, 6h or day; min/mean/max and number of actual readings for selected range. Short windows use an adaptive y-axis. | Native minute-level heart-rate history, no extra sensor reads when changing range. |
| Outside → Hourly | Next 12 hours: air temperature (solid white), apparent temperature (dashed yellow with hand pictogram aligned to the first valid feels-like value in the plot gutter; no separate legend), precipitation probability, last cached wind and maximum available hourly wind in the next 12h, sunrise/sunset and forecast age. | Optional local companion forecast with real timestamps. |
| Vitals → Night trends | Seven local wake dates, HRV graph and average; most recent date's respiratory rate and skin-temperature deviation from personal baseline. | Optional local companion nightly summaries. |
| Sleep → 7 nights | Seven-night sleep duration bars, mean and coverage count, nightly HRV graph and mean. | Optional local companion nightly summaries. |

Pulse time windows are restricted to **today's** native history. After midnight a 1h/6h selection may be shorter; actual left axis time is displayed. The top pulse value is the latest firmware value, not necessarily measured at the graph endpoint. Stats apply only to the plotted readings. Night charts preserve missing dates and show means over valid samples only, not over seven assumed readings. Forecasts are predictions, not measurements. Long gaps in the weather series (>75 minutes) are not bridged. Details read a snapshot on opening and do not install timers, background sensors or new network permissions. See the [companion contract](docs/COMPANION-SNAPSHOT.md) for all optional fields.

## 2. Build and install

Use the separate pinned Node 22 / Zeus 1.10.3 container. From the **Android repository root** on Linux x86_64 with Docker:

```sh
bash tools/watchface/run image
bash tools/watchface/run check
bash tools/watchface/run test
bash tools/watchface/run build all
bash tools/watchface/run verify
```

Only image creation downloads dependencies. Tests, compilation and verification run without network access or a Zepp login. Node/Zeus stay in this image; no Android SDK, emulator, global npm install or host home is needed. Runtime uses your UID/GID, two CPUs, 2 GiB RAM, a read-only container filesystem and temporary `/tmp`. Only this collection, read-only tooling and the ignored `.build-env/watchface/home/` are mounted. The generated assets are included; no Python or fonts are needed to compile.

Use `build home` or `build dashboards` to build one project. The wrapper calls the real `zeus build`, then `zeus prune --ip` to remove compiler intermediates, and copies each installable bundle to `dist/<project>/<project>.zab`. Verification checks ZIP CRCs, nested package MD5, IDs, versions, all eight targets, permissions, API versions, route/widget bytecode and included assets/previews. It rejects a bundled demo snapshot. The final bundles retain every explicitly configured target after pruning. `verify` rechecks existing outputs and writes an inventory and SHA-256 list; single-project commands write these inside that project's output directory. This is structural verification, not execution on Zepp OS.

The first local compiler run reported one nonfatal Dashboards icon warning: its 96 × 96 app icon is below the recommended 124 × 124 minimum. The existing artwork is retained; launcher appearance remains part of hardware acceptance. Compiler and test logs are under `.build-env/logs/watchface-*.log`.

The five watchfaces use the existing native watchface globals and widget API. The Dashboards mini-program uses modern `@zos/*` ES module APIs, minimum API 3.0, target 4.2. All eight Active 2 Round deviceSource IDs from the existing validated target list are included. Square Active 2 and Active 3 are excluded. Numeric app IDs 19082001–19082006 are provisional and must be checked for conflicts before installation/distribution. All six app IDs are retained. Essential and Analog retain version code 4 / 0.2.1; Health, Everyday, Home and Dashboards use version code 11 / 0.2.8. For an existing v0.2.7 installation, rebuild/update those four packages; keep Essential and Analog.

1. Before installing, pair with Gadgetbridge and confirm ordinary health and Breezy Weather synchronization. Keep a working stock face and do not reset/unpair unnecessarily.
2. Record watch firmware, device source, Gadgetbridge and Zeus versions. First install `dist/home/home.zab` via Gadgetbridge's file/app installer. Do not select a firmware flashing screen. Test time, date, weather, battery, pulse, AOD and rollback to a stock face.
3. Install the separate `dist/dashboards/dashboards.zab`. Accept only requested health permissions. Verify that Pulse, Outside, Vitals and Sleep actually appear in the system's widget list. Add them in your preferred order.
4. Swipe, tap and return to the watchface. Confirm graph values against the native heart rate app, weather against Breezy Weather (including age, wind, rain probability and sunrise/sunset), and Vitals and Sleep against stock health readings. Test missing-data and stale-data behavior.
5. If installation fails, retain exact error/logs and try official `zeus dev` simulator or official `zeus preview` developer installation if appropriate. Neither successful Gadgetbridge ZAB registration of custom secondary widgets nor runtime access to all these readings is established for this physical device yet.

## 3. The weather and HRV bridge: important distinction

Zepp announced in 2023 that its mini-program weather sensor API would return undefined, while watchface weather APIs remain available. Therefore Home uses the existing native data widgets; Outside does **not** make HTTP requests or assume access to that same cache. `dashboards/shared/sensors.js` reads a small `snapshot-v1.json` in the mini-program's private data directory. `dashboards/shared/data.js` validates freshness and values. The application sender/receiver and file replacement are now prepared and offline-tested, but the authenticated Bluetooth channel has not been implemented or verified (see [bridge contract](docs/COMPANION-SNAPSHOT.md)). Until that connection works, Outside displays dashes and SYNC NEEDED for unavailable weather (including feels-like). Its detail page can open native weather. Vitals shows a dash for HRV. Sleep shows native stage estimates and duration where available; the optional session-matched overnight average pulse and HRV in its detail page remain missing until delivery works. No dummy values or demo snapshots ship in live app assets. Preview values are synthetic test fixtures only.

This deliberate limitation keeps the project offline rather than secretly introducing a weather web service. Breezy Weather may use external forecast providers separately; our planned Android app receives weather locally. No personal health data should be sent to a weather provider.

## 4. Rebuild and test the source

```sh
python -m pip install Pillow CairoSVG
python scripts/generate.py
python scripts/dashboard-assets.py
node tests/mock-runtime.cjs
node --experimental-vm-modules tests/dashboards.cjs
python scripts/render.py
python scripts/render-dashboards.py
python tests/icon-alignment.py
python tests/design-consistency.py
```

Node 22 was used for host tests. Inter Display Light/Regular/Medium must be installed locally for asset generation (set `STILL_FONT_DIR` to the font directory; no raw font files are included). The watchface PNGs and shared digit/weather artwork are bundled. Dashboard dynamic measurement text uses the watch's system font, so the Inter-based host render approximates its typography. The precomputed test glyph advance table is only a mock; no font files are bundled. Actual native positioning still needs hardware verification. Mock previews are generated from the actual source's widget calls and draw commands. They are not Zepp simulator or real watch screenshots.

Source organization:

```
faces/                        # five standalone watchface projects
shared/design.json            # colors, device targets and stable IDs
shared/runtime.js             # common native watchface runtime
scripts/generate.py            # native face assets and project generator
scripts/dashboard-assets.py    # dashboard bitmap digits and weather icons
scripts/icons.py               # PNG compatibility exports from shared/icons/*.svg
dashboards/app.json            # one mini-program, 4 native Secondary Widgets
dashboards/shared/data.js      # validated cache + minute graph helpers
dashboards/shared/sensors.js   # local sensor and file adapters
dashboards/shared/ui.js        # shared visual components and detailed pages
dashboards/shared/lifecycle.js # focus-only refresh
scripts/build.cjs              # builds via real Zeus (when available)
tests/                        # executable host mocks and output snapshots
previews/                     # exact-size renders + overview sheets
docs/                         # companion bridge and prior version references
```

## 5. Integrate with still. Android later

Retain Gadgetbridge's backend and weather integration. Bundle only officially compiled, device-tested ZABs with their respective previews, app IDs, version, supported deviceSources and checksums. Install via existing watchface/app transfer implementation. Implement the minimal, local snapshot transport as a separately tested feature (not assumed to be available in unmodified Gadgetbridge). Preserve user control of widget arrangement and watchface choice. Never silently substitute fabricated health data. See [Validation](VALIDATION.md) for all outstanding tests. Previous version documentation is retained under `docs/v0.1.1-*` and `docs/v0.2.0-*` for reference. Schema 1 remains backward compatible. The legacy `pressureHistory` object is ignored since 0.2.3; do not generate or send it. Previous 0.2.1 and 0.2.2 documentation is retained under `docs/v0.2.1-*` and `docs/v0.2.2-*` for historical reference.

## References

- [Supported devices and resolution](https://docs.zepp.com/docs/reference/related-resources/device-list/)
- [Native watchface project](https://docs.zepp.com/docs/watchface/app-json/) · [Zeus CLI](https://docs.zepp.com/docs/guides/tools/cli/)
- [Secondary Widget registration](https://docs.zepp.com/docs/guides/framework/device/secondary-widget/) · [Widget design/preview requirements](https://docs.zepp.com/docs/designs/customization/widget/) · [Mini-program manifest](https://docs.zepp.com/docs/reference/app-json/)
- [HeartRate](https://docs.zepp.com/docs/reference/device-app-api/newAPI/sensor/HeartRate/) · [Sleep](https://docs.zepp.com/docs/reference/device-app-api/newAPI/sensor/Sleep/) · [BloodOxygen](https://docs.zepp.com/docs/reference/device-app-api/newAPI/sensor/BloodOxygen/) · [Stress](https://docs.zepp.com/docs/reference/device-app-api/newAPI/sensor/Stress/)
- [Text measurement](https://docs.zepp.com/docs/v2/reference/device-app-api/newAPI/ui/getTextLayout/) · [Widget positioning](https://docs.zepp.com/docs/reference/device-app-api/newAPI/ui/setProperty/)
- [Canvas](https://docs.zepp.com/docs/reference/device-app-api/newAPI/ui/widget/CANVAS/) · [local file read](https://docs.zepp.com/docs/reference/device-app-api/newAPI/fs/readFileSync/) · [2023 weather API adjustment](https://github.com/orgs/zepp-health/discussions/83)
- [Gadgetbridge Zepp OS support](https://gadgetbridge.org/basics/topics/zeppos/)

Original project license selection is deferred; respect upstream AGPL obligations if incorporating code into the Gadgetbridge fork.

- [Breezy Weather features and feels-like temperature](https://github.com/breezy-weather/breezy-weather) · [Gadgetbridge weather sharing](https://gadgetbridge.org/internals/development/weather-support/)

0.2.4 adds optional hourly `forecast.hours[].windKmh` in schema 1. The displayed 12H MAX is the highest available forecast wind-speed sample in the next 12 hours, not gust speed or a guarantee of full-hour coverage. Missing/invalid samples are ignored; without hourly wind, the forecast maximum is a dash. Existing current wind uses `weather.windKmh` independently. No local wind or pressure measurements. Previous 0.2.3 docs are retained under `docs/v0.2.3-*`.

Historical 0.2.5 was a forecast-only visual refinement: the left gutter hand marker aligns with the first valid apparent-temperature point, is omitted if none exists, and leaves later missing-data gaps intact. The separate legend is removed and the temperature plot is taller. No data schema changes. The five faces, four widgets and other detail screens were unchanged in that release. Prior 0.2.5 documents are retained under `docs/v0.2.5-*`.
