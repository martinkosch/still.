# still. — Dev 5.8

Private forest-green Android companion based on the supplied Gadgetbridge source.

**Development candidate: not an APK, not yet Android-compiled, signed or hardware-verified.**

Start with [build instructions, status, limitations and verification](still-docs/START-HERE.md). The original Gadgetbridge README, license and source remain in this project. Includes native quick settings, configurable Today cards, single-watch daily CSV/JSON exports, disconnect/forget controls and direct data-management rows, local weather intake and a matching Active 2 round watchface source project. Legacy controls remain available. Full backups can contain credentials; see the guide.

Dev 5 adds authentication-entry and logging hardening, private network-helper guards, an optional manual CI workflow, build/signing/verification scripts, a source manifest inventory and a release/hardware checklist. See [release preparation](still-docs/DEV5-RELEASE.md) and [hardware verification](still-docs/DEV5-HARDWARE.md). Keystore migration remains pending.

Dev 5.1 simplifies Device settings: no privacy slogan, no separate privacy panel or whole-dashboard screenshot toggle. Export, backup, permissions and confirmed forget-watch actions remain directly accessible. Credential protections, offline restrictions and warnings remain unchanged.

Dev 5.2.1 is the first audit-correction increment: calendar History and reusable interactive timelines. Today has an independent date; tap/drag chart data to inspect recorded values and timestamps. See [the increment notes and remaining checks](still-docs/DEV5.2.1-TIMELINES.md) and [the browser mockup](still-docs/mockup-dev5.2.1.html).

Dev 5.2.2 corrects sleep aggregation and measurement labels: main and additional sleep, unclassified asleep, recorded sample times, sleep-only respiration, hidden unimplemented temperature, and schema 2 daily exports. See [measurement notes](still-docs/DEV5.2.2-METRICS.md) and [browser mockup](still-docs/mockup-dev5.2.2.html).

Dev 5.2.3 simplifies Device: one status card, eight settings pages, capability-gated preference shortcuts and single full-settings fallbacks. See [Device notes](still-docs/DEV5.2.3-DEVICE.md) and [browser mockup](still-docs/mockup-dev5.2.3.html).

Dev 5.2.4 separates watch inventory from health queries, persists explicit watch selection, introduces minimal first-run setup, and exposes pending connection requests, backend busy state and actual per-watch data-report timestamps without asserting successful transfers. See [app state notes](still-docs/DEV5.2.4-LIFECYCLE.md) and [browser mockup](still-docs/mockup-dev5.2.4.html).

Dev 5.2.5 validates required generic weather observations before committing a forecast and separates native quick-setting requests from watch-reported values. See [weather and configuration readback notes](still-docs/DEV5.2.5-READBACK.md) and [browser mockup](still-docs/mockup-dev5.2.5.html).

Dev 5.2.6 adds native period-scoped workout history, shared timestamp selection for recorded heart rate, speed and elevation, and stress cards/history. Daily export schema 3 includes stress. See [workout and stress notes](still-docs/DEV5.2.6-WORKOUTS.md) and [previous interactive mockup](still-docs/mockup-dev5.2.6.html).

Dev 5.2.7 is a corrections-only increment: shared timeline selection, explicit workout gaps, current-day and loading labels, weather validation and freshness, request feedback, and browser modal focus. See [bug-fix notes](still-docs/DEV5.2.7-FIXES.md) and [previous interactive mockup](still-docs/mockup-dev5.2.7.html). No new features.

Dev 5.3 adds a collapsed Vitals section with personal sleep-period references, five supplemental daily metrics, compact sleep details, and optional recorded workout statistics. See [health insight notes](still-docs/DEV5.3-INSIGHTS.md) and [previous interactive mockup](still-docs/mockup-dev5.3.html). No new tabs, database, sensor polling or network permissions. Daily export schema 4.

Dev 5.4 adds optional explicitly reviewed upstream profile inputs, local scientific reference context in metric details, and expandable overnight trends with personal reference bands. See [reference notes](still-docs/DEV5.4-REFERENCES.md) and [current interactive mockup](still-docs/mockup-dev5.4.html). No new network permission or export schema change.

Dev 5.6 replaces the existing mainline foreground-service notification with a compact daily-activity view and an expanded six-slot layout. The approved notification replaces the proposed Dev 5.5 home widgets; this archive is based on the last complete Dev 5.4 source. No additional home widget, BLE polling, service, network permission, or export schema change. See [notification notes](still-docs/DEV5.6-NOTIFICATION.md) and [browser preview](still-docs/notification-dev5.6.html).

Dev 5.7 replaces the speculative calorie, distance and floor notification fields with daily PAI, recorded workout duration and resting heart rate, retaining steps, intensity minutes and battery. See [notification notes](still-docs/DEV5.7-NOTIFICATION.md) and [browser preview](still-docs/notification-dev5.7.html). No new service, home widget or sleep dependency. Missing values are omitted; hardware and Android build verification remain outstanding.

Dev 5.8 is the offline integration handoff: the supplied v0.2.8 watchface collection replaces the old draft, the existing installer validates nested candidates, native Breezy weather freshness is enforced, and the optional custom dashboard wire-format producer is implemented and host-tested. Actual private-file transport, Android/Zeus compilation and hardware testing remain outstanding. Sleep remains available and empty when unrecorded. See [integration handoff](still-docs/DEV5.8-INTEGRATION.md).
