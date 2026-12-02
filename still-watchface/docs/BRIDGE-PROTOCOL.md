# Offline snapshot transfer preparation

The phone sender, watch receiver and filesystem adapter are implemented and host-tested. **The adapter between these application messages and the Active 2's authenticated Zepp messaging channel is not implemented or verified.** Nothing sends over Bluetooth automatically. No service endpoint, file-transfer URL or private-directory route has been guessed.

`DashboardTransfer.kt` contains the Kotlin codec and sender. `GadgetbridgeRepository.sendDashboardSnapshot()` combines the existing data preparation with an explicitly supplied `DashboardTransferLink`. It rechecks the selected watch before every request and after every acknowledgement. The link must identify the selected device and Dashboards app ID **19082006**. Health data remains off by default; the future caller must obtain consent before enabling it. There is no new user-facing sync control or background caller yet.

On the watch, `dashboards/app.js` prepares `globalData.snapshotReceiver` without opening a Bluetooth connection or reading/writing a file. A future verified adapter can pass an application packet to `receive()` and return its reply. It must route only authenticated messages for this mini-program, reset pending state on disconnect, and detach callbacks on destruction. The app already resets the receiver on destruction. This receiver is not a general file server.

## Application packet format, version 1

This is our application protocol, **not** the undocumented Zepp service envelope. All integer fields are little endian. Requests and replies use the same fixed header:

| Byte offset | Size | Meaning |
| --- | --- | --- |
| 0 | 4 | ASCII `STL1` (protocol/version magic) |
| 4 | 1 | Message type |
| 5 | 1 | Reserved, must be zero |
| 6 | 2 | Payload byte count |
| 8 | 4 | Nonzero unsigned transfer ID |
| 12 | 4 | Total size, byte offset or error code, according to type |
| 16 | 4 | Snapshot CRC32, acknowledged type or zero, according to type |
| 20 | 8 | Snapshot transfer revision: UTC Unix milliseconds, positive and <= 2^53−1 |
| 28 | 0–1024 | Payload; allowed only for DATA |

The snapshot is schema-1 UTF-8 JSON, at most 16 KiB, from the existing allowlisted phone encoder. No device address, credentials or arbitrary path appears in these messages. The sender defaults to 256-byte data chunks; this is an application chunk size, not an assertion about the device's BLE MTU. The future channel adapter must accommodate the complete application message through its verified framing/fragmentation.

| Type | Value | Offset field | Argument field | Payload |
| --- | --- | --- | --- | --- |
| BEGIN | 1 | Total JSON byte count | Whole-snapshot CRC32 | Empty |
| DATA | 2 | Starting byte offset | Zero | Next 1–1024 bytes |
| COMMIT | 3 | Total JSON byte count | Whole-snapshot CRC32 | Empty |
| ABORT | 4 | Zero | Zero | Empty |
| ACK | 5 | Accepted byte count (zero for ABORT) | Request type acknowledged | Empty |
| ERROR | 6 | Error code | Zero | Empty |

The sender waits for an acknowledgement after each packet. It makes at most three attempts for a missing reply, with a maximum five-second coroutine timeout and two-minute overall deadline. Exceptions and coroutine cancellation propagate; a concrete link must honor cancellation and cancel its underlying I/O. An ACK for another transfer/revision/type or an unexpected byte count fails the operation. Only the COMMIT ACK reports success.

BEGIN can return the already accepted byte count for a matching pending transfer. Identical DATA retries are acknowledged without appending twice; conflicting duplicates and gaps are rejected. COMMIT checks size, checksum, strict UTF-8, schema, component freshness and timestamp ordering before touching the live file. CRC32 detects corruption; authentication is the channel adapter's responsibility.

Error codes: 1 invalid frame, 2 busy, 3 expired/clock skew, 4 out of order, 5 integrity failure, 6 invalid snapshot, 7 storage failure, 8 stale/replayed snapshot, 9 unknown transfer. Undecodable headers are dropped without a reply because their correlation fields cannot be trusted. The sender treats a missing reply as a bounded timeout.

## File replacement and freshness

The receiver buffers at most one 16 KiB transfer. It has no refresh timer or sensor activity. It checks expiry when receiving a packet and discards state on reset. Transfer revisions must be within two minutes of watch time, so clock agreement needs hardware acceptance. A reused revision with different content fails closed; a new snapshot should use a new millisecond revision.

The adapter writes only the fixed `snapshot-v1.pending`, reads it back to detect a partial write, then calls native `renameSync` to replace `snapshot-v1.json`. It never deletes the live file first. A failed write/readback/rename does not receive a COMMIT ACK. Pending-file cleanup is best effort. The filesystem calls, error behavior and atomic overwrite semantics are modeled in host tests and still require validation on the actual firmware.

The stored schema-1 file includes reserved `_bridge` receipt metadata: transfer revision, checksum, original input byte count and greatest accepted timestamp per component. The display parser ignores this extra field. The receiver rejects `_bridge` on incoming snapshots and generates it locally. A completed retry can be acknowledged after an app restart without another write. Older revisions and older component timestamps cannot overwrite accepted data, including after an empty replacement. An unreadable or corrupt stored receipt fails closed; native missing-file behavior must also be verified on hardware.

Snapshots replace displayed values as a whole: **omitted components are cleared**, not merged with previous readings. Timestamp watermarks remain private even when displayed components are cleared. Weather updates preserve the actual supplied HRV/sleep timestamps rather than refreshing them to transfer time. A future caller with health sharing enabled should prepare the latest complete authorized snapshot for each update; disabling health sharing should send a new snapshot without health objects. No health consent is inferred from pairing.

The live file including its receipt must remain within the display parser's 16 KiB bound. A payload near that limit can be rejected once receipt overhead is included. Normal bounded weather/seven-night output is much smaller. Expired or malformed incoming components reject the replacement; existing display-side expiry still hides old data in the retained cache.

## Reproduce the offline checks

From the Android repository root, using the images and dependency caches already prepared:

```bash
STILL_OFFLINE=1 bash tools/android/run gradle --offline \
  :app:testMainlineDebugUnitTest --tests 'org.still.companion.DashboardTransferTest'
bash tools/watchface/run test
bash tools/watchface/run bridge-test
bash tools/watchface/run build dashboards
bash tools/watchface/run verify
```

The Android tests emit synthetic fixtures under `app/build/still-verification/dashboard-transfer/`. They use the actual Kotlin snapshot encoder and sender. `bridge-test` mounts only that directory read-only into the offline watchface container, passes the real packets through the JavaScript receiver/filesystem adapter, and compares every reply byte to Kotlin's expected acknowledgement. Weather-only, weather plus nightly health, and empty snapshots are covered. Nothing places synthetic snapshots in live watch assets.

Additional tests cover wrong watch/app, changed selection, cancellation, timeout, malformed acknowledgements, buffer mutation, wire corruption, duplicate/gapped chunks, interrupted transfers, storage failures, receipt recovery, stale data and replay after restart. The watch report is `still-watchface/dist/bridge-tests.json`; build/test logs are under `.build-env/logs/`. These are host simulations, not a Zepp simulator or a device test.

Local verification on 2026-12-02: **12 Android sender tests, 17 receiver/storage host cases and three Kotlin/JavaScript fixture exchanges (31 request/reply pairs) passed**. The existing 30 face cases and 160 dashboard scenarios also passed. Official Zeus rebuilt Dashboards with the idle receiver, and all six final installer archives and SHA-256 checks passed. Android bridge source compiled during unit testing; the APK previously installed on the phone predates this addition.

## Remaining work with the watch

1. Establish one authenticated, app-specific message exchange through the existing paired connection. Verify Zepp framing, app-ID routing, response handling, fragmentation limits and whether the app must be open. Implement the concrete `DashboardTransferLink` and watch channel adapter from that evidence.
2. Verify the watch's filesystem signatures, missing-file errors, overwrite/rename behavior and clock units. Then prove a manual weather-only commit and read it from Outside after closing/reopening Dashboards.
3. Check actual Breezy fields/units and actual synchronized HRV samples in milliseconds. Compare session dates, median HRV and overnight values against phone/watch records. Missing measurements stay absent.
4. Add manual synchronization UI, health-sharing consent and confirmed delivery status once the concrete path works. Add automatic scheduling only after disconnect/reconnect, stale replay, interrupted commit and lifecycle tests pass on hardware. Check battery impact.
