# still. — UI design reference

A calm, minimalist Android companion for the Amazfit Active 2. Inspired by Forest: understated, nature-toned, data-focused and entirely local. Preserve Gadgetbridge's proven communication backend, but replace its user-facing interface with Jetpack Compose.

## Visual language

- Dark forest-green theme by default; flat, softly rounded surfaces, generous spacing and subtle dividers. Avoid gradients except for the faint fill under charts.
- Use Android's system sans-serif (Roboto), large medium-weight metric values, small muted labels, and tabular digits where useful. No decorative typography.
- Use a compact lowercase `still.` wordmark. Thin, consistent outline icons; no unnecessary illustrations or animations.
- Layout: 16 dp screen padding, 12–16 dp card padding, 8–12 dp gaps, 12–20 dp corner radii. Prefer a two-column metric grid and full-width charts.

| Token | Color |
|---|---|
| Background | `#151F19` |
| Card surface | `#202D24` |
| Primary text | `#DBE6D9` |
| Accent / connected state / charts | `#91B69A` |
| Chart stroke | `#92B69C` |
| Secondary labels | `#A1B5A5` |
| Muted text / dates | `#91A698` |
| Inactive navigation | `#70877A` |
| Dividers | `#34473B` |
| Sleep: awake / REM / light / deep | `#CDD2BC` / `#9BBCAD` / `#628F80` / `#436E61` |

## Navigation

Three persistent bottom tabs with icons and labels: **Today** (home), **History** (chart), **Device** (watch). Active tab in primary text; inactive tabs muted. No drawer or additional top-level destinations.

## Today

- Header: `still.`, Bluetooth connection icon, watch battery percentage and battery icon.
- Date and quiet heading: **Your day.**
- Full-width heart-rate card: current/latest bpm prominently displayed, resting bpm in a secondary label, thin sage-green 24-hour line chart with subtle area fill and time ticks (00:00, 06:00, 12:00, 18:00, 24:00).
- Two-column grid, in this order: HRV (ms), steps, sleep duration (h/min), blood oxygen (%), respiration (/min), skin-temperature deviation (°C). Each card has a small label and outline icon, a large value, and a subdued unit.
- Full-width **Last night** card: compact four-level sleep-stage timeline, bedtime and wake time, deep and REM duration summaries. Label the stages clearly; do not rely on color alone.

## History

- Heading: **Your trends.**
- Week / Month / Year segmented selector (default: Week).
- Full-width trend cards for resting heart rate, HRV and sleep duration. Each shows the period summary, unit and simple sage-green chart. Expand to additional verified measurements later.
- Tapping a metric should open its detailed history; keep navigation shallow.

## Device

- Heading: **Your watch.** Watch icon, model name, connection status, battery and last successful synchronization timestamp.
- Simple settings rows with current value on the right, subtle dividers, and controls or detail views on tap:
  - Heart rate interval (default target: 1 minute)
  - Advanced sleep monitoring (on)
  - SpO₂ monitoring (automatic, configurable)
  - Stress monitoring (on)
  - Notifications (off)
  - Always-on display (off, configurable)
  - Watchfaces (manage/install locally)
  - Export data (CSV / JSON)
- Include pairing, manual sync and authentication-key management here, not on the health dashboard.

## Product rules

- No gamification, scores invented by the app, social feed, advertisements, AI coaching or motivational clutter.
- No account within still., internet permission, analytics, telemetry or automatic cloud backup. Initial Zepp provisioning is a separate process.
- Local database, direct Bluetooth synchronization, optional local Health Connect integration, user-controlled exports.
- Show real units, timestamps and connection state. Distinguish stale, missing and unsupported data; never substitute fake values or silently interpolate measurement gaps. Manufacturer estimates (e.g. sleep stages) are not clinical measurements.
- Use Gadgetbridge's existing Zepp implementation and database initially, behind a Kotlin repository interface. Compose + Flow for UI; simplify the backend only after reliable synchronization.

**Status:** Design reference, not a finished implementation. The prototype used illustrative readings. Verify Active 2-specific HRV, respiratory rate, skin temperature, SpO₂ and live-data capabilities before exposing them as available. Spacing, typography and detail navigation are proposed implementation defaults.
