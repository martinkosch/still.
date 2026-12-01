# still. Dev 5.6 — ongoing daily activity notification

Development source, not a compiled or hardware-verified Android release. This is based on the complete Dev 5.4 archive (`still-dev5.4-source.zip`). The later Dev 5.5 full source was not available in this environment; its notes and visual previews were available. Since the user explicitly replaced the home-widget idea with one ongoing notification, the two proposed Dev 5.5 custom home-screen widgets are not introduced here. Existing upstream widgets and all Dev 5.4 in-app functionality remain. No changes to health export schema, network permissions, Bluetooth protocol or health collection.

## Approved design

The existing mainline `DeviceCommunicationService` foreground notification, ID 1, retains its original connection-status channel and service lifetime. Its content is replaced with daily activity data, not a second notification. No clock/date, sleep metrics, watch name, connection/sync buttons, redundant branding, separator lines or custom background. A system header shows still. and the pulse mark from the user's supplied `still-watchfaces-v0.2.8(1).zip`, specifically `scripts/icons.py`; the steps, battery and clock/intensity geometry is taken from the same file. The calories, distance and floors icons use the approved preview geometry with the same stroke language. No font files are distributed.

- Expanded content has six equally weighted cells, order: steps / active kcal / battery; distance (km) / intensity (min) / floors. Collapsed content shows the first three available cells, without reordering them between states. Missing values are omitted and remaining cells occupy equal widths. If there are three or fewer, no extra custom expanded row is supplied. This is one adaptive style, not multiple notification types.
- Regular Android sans-serif (Roboto on stock Android), tabular digits, 20 sp values; 11 sp unit/label text. Battery percentage is `82\u00A0%` (actual non-breaking space), rendered with `RelativeSizeSpan(11/20)` for the space and percent sign; baseline stays aligned. Numbers use the current locale. The battery icon is 18 dp like the other metric icons, not a watch-status hero.
- Metric vectors: 18 dp on a 24-unit viewport, 1.65 stroke, round caps/joins; 6 dp icon-to-value spacing, 4 dp number-to-label separation, 16 dp between rows. Pulse asset: 24 dp, rendered at the Android system's header/status-bar size. No custom header. Android's notification text styles and theme tint are used, not a hardcoded light or dark card.
- Custom layouts use `RemoteViews` + `NotificationCompat.DecoratedCustomViewStyle`. Narrow screens (<360 dp), font scale >1.10, long values (>6 characters), startup/no data, and detected render errors use the standard notification template instead of risking clipped metrics. The preview illustrates the visual design, not actual SystemUI layout measurement.

## Real data availability

The notification reads a single selected watch's current local calendar day. When no selection was ever made and exactly one watch exists, that sole watch is used. It never falls back from an explicit missing selection or from a required-reselection state to a different watch. Multiple unselected watches require a selection in the app.

| KPI | Source and unit | Active 2 status in supplied backend |
| --- | --- | --- |
| Steps | Activity interval samples, same validation and sum as Today | Existing Huami provider; hardware not yet tested |
| Active kcal | ActivitySample.getActiveCalories() / 1000, recorded interval sum | Huami/Zepp OS coordinator does not advertise this daily field; omitted |
| Distance | ActivitySample.getDistanceCm() / 100000, recorded interval sum, km | Huami/Zepp OS coordinator does not advertise this daily field; omitted |
| Intensity min | Latest valid same-day PAI moderate + high minutes (not sum of successive cumulative readings) | Existing Zepp/Huami PAI data path; firmware must be tested |
| Floors | Reserved presentation cell; no common verified Active 2 daily floors provider | Omitted; no invented floor counts |
| Watch battery | Initialized watch's valid level 0–100; no stale disconnected battery | Existing device state |

The first release on this watch may therefore show only steps, intensity minutes and battery. Workout distance/calories are not substituted for whole-day totals. No guessed step length, inferred stairs, calorie formula, fabricated zero, or new BLE requests. Missing and zero are distinct. Totals represent saved intervals so far, not live readings or guaranteed complete coverage of the day. Duplicate/conflicting/future samples are filtered. Provider errors omit affected values; if all fail the notification uses a read-error title. An all-six illustrative example is available in the browser preview but never in the app's production data path. See `ActivityNotificationData.kt`, `ActivityNotificationReader.kt`, `StillActivityNotification.kt`.

## Lifecycle and privacy

- Start only when the existing service enters the foreground, stop/unregister when it is destroyed. DeviceManager updates are routed to this controller for the private mainline flavor. Other flavor notification paths remain unchanged. No new service, receiver in the manifest, scheduled job, exact alarm, sensor, database, network call, or additional BLE fetch.
- Existing local new-data events trigger a coalesced, single in-flight read-only query off the UI thread, scoped to today and the selected watch. Battery/inventory updates reuse the in-memory daily result and skip identical renders. Watch selection, date and timezone changes invalidate the old data immediately; late query results are discarded if the key/generation has changed. Local date/time changes, screen-on and an in-process midnight callback refresh date state without wake-up alarms. Sleep and workout queries are not included. Event delivery and native lifecycle are not verified; Android restrictions can delay updates.
- Silent, only-alert-once, ongoing, low importance; the existing channel/minimize setting is honored. A generic public lock-screen version contains no activity values, battery or watch identity. Android's actual lock-screen settings are authoritative, and its system may retain notification content. Tapping the explicit immutable activity PendingIntent opens current-day Today, including when the app is already open; no new sync command is sent. First-run setup is not bypassed. Android 14+ permits dismissal of many ongoing notifications; no attempt is made to override that or user notification preferences.

## Verification

Passed local Kotlin domain/export regression tests (including new notification selection, missing/zero, duplicate/conflict/future records, unit conversions, locale formatting and calendar rollover), Python export parsing, 11 notification XML resource/ID/style/source checks, browser preview at 320/390/800 CSS px with expand/collapse, missing-field state and light/dark mode, 10 release-tool fixtures, configuration and weather tests, static device-route checks and source privacy checks. These are domain, browser and source checks, not Android compilation or native notification tests. Preflight reports missing Android SDK (no build attempted), and the upstream snapshot lacks its pinned external submodule contents and Git history.

Required phone acceptance: compile mainline debug; check actual SystemUI custom layout on Android 12–current, light/dark, narrow/wide, font scaling, TalkBack and lock screen; test denied/disabled notifications, app/service start/stop, dismissal, restart, tapping from all tabs, watch switching/removal mid-read, midnight/time-zone changes, missing/zero/real records, and no new background fetches. Compare all recorded daily values with upstream for the exact watch firmware. Verify the merged private manifest and battery use. No APK is included.

Mainline version suffix `-still-dev.5.6`, versionCode 272. Build with `bash still-tests/preflight.sh` and `bash still-tests/build-debug.sh` after installing the specified toolchain. Apply the incremental patch from the Dev 5.4 project root, not from Dev 5.5.

Android reference: https://developer.android.com/develop/ui/views/notifications/custom-notification (native decorated templates, 48 dp collapsed content limit on some releases, theme-adaptive text). https://developer.android.com/about/versions/14/behavior-changes-all (ongoing notifications may be dismissed).
