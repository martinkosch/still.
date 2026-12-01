// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;

/** Ephemeral, per-watch configuration readback state; never writes the upstream preference cache.
 * Zepp responses have no request ID. A matching report is an observation, not a causal ACK. */
public final class StillConfigRequests {
    public static final String PREFIX = "still.config.request.";
    public static final String ACTION_CHANGED = "org.still.companion.CONFIG_REPORT_CHANGED";
    public static final StillConfigRequests INSTANCE = new StillConfigRequests(() -> System.nanoTime() / 1_000_000L);
    private static final long TIMEOUT_MS = 15_000L;
    private static final Set<String> ARGS = Set.of("HEART_RATE_ALL_DAY_MONITORING", "SLEEP_HIGH_ACCURACY_MONITORING", "STRESS_MONITORING", "SPO2_ALL_DAY_MONITORING", "ALWAYS_ON_DISPLAY_MODE");
    public enum Status { NONE, WAITING, MATCH, DIFFERENT, TIMEOUT, NOT_SENT }
    public record View(String reported, String requested, Status status) {}
    public record Request(String token, String arg, String expected, String value, long started) {}
    private static final class WatchState {
        final Map<String, String> reports = new HashMap<>();
        final Map<String, View> results = new HashMap<>();
        Request pending;
        boolean dispatched;
    }
    private final Map<String, WatchState> watches = new HashMap<>();
    private final LongSupplier clock;
    public StillConfigRequests(LongSupplier clock) { this.clock = clock; }
    public static boolean allowedArg(String arg) { return arg != null && ARGS.contains(arg); }
    public static boolean allowedValue(String arg, String value) {
        if (!allowedArg(arg) || value == null) return false;
        return switch (arg) {
            case "HEART_RATE_ALL_DAY_MONITORING" -> Set.of("0", "-1", "60", "300", "600", "900", "1200", "1800", "2700", "3600").contains(value);
            case "ALWAYS_ON_DISPLAY_MODE" -> Set.of("off", "automatic", "always").contains(value);
            default -> value.equals("true") || value.equals("false");
        };
    }
    private void expire(WatchState w) {
        if (w.pending != null && clock.getAsLong() - w.pending.started() >= TIMEOUT_MS) finish(w, Status.TIMEOUT);
    }
    private void finish(WatchState w, Status status) {
        Request r = w.pending;
        if (r == null) return;
        w.results.put(r.arg(), new View(w.reports.get(r.arg()), r.value(), status));
        w.pending = null;
        w.dispatched = false;
    }
    public synchronized String begin(String device, String arg, String expected, String value) {
        if (device == null || !allowedValue(arg, value)) return null;
        WatchState w = watches.computeIfAbsent(device, k -> new WatchState());
        expire(w);
        if (w.pending != null || (w.reports.containsKey(arg) && !Objects.equals(expected, w.reports.get(arg)))) return null;
        String token = PREFIX + UUID.randomUUID();
        w.results.remove(arg);
        w.pending = new Request(token, arg, expected, value, clock.getAsLong());
        w.dispatched = false;
        return token;
    }
    /** A token is only usable on its original device, once, before the deadline. */
    public synchronized Request claim(String device, String token) {
        WatchState w = watches.get(device);
        if (w == null) return null;
        expire(w);
        if (w.pending == null || w.dispatched || !w.pending.token().equals(token)) return null;
        if (w.reports.containsKey(w.pending.arg()) && !Objects.equals(w.reports.get(w.pending.arg()), w.pending.expected())) {
            finish(w, Status.NOT_SENT); return null;
        }
        w.dispatched = true;
        return w.pending;
    }
    public synchronized void notSent(String device, String token) {
        WatchState w = watches.get(device);
        if (w != null && w.pending != null && w.pending.token().equals(token)) finish(w, Status.NOT_SENT);
    }
    public synchronized void report(String device, String arg, String value) {
        if (device == null || !allowedArg(arg) || value == null) return;
        // Unknown but parsed values must displace older reports; the UI labels them Unknown
        // and disables editing rather than showing an obsolete supported value.
        if (value.length() > 128) return;
        WatchState w = watches.computeIfAbsent(device, k -> new WatchState());
        expire(w);
        w.reports.put(arg, value);
        if (w.pending != null && w.dispatched && w.pending.arg().equals(arg)) {
            finish(w, w.pending.value().equals(value) ? Status.MATCH : Status.DIFFERENT);
        } else {
            // Later reports replace any previous outcome; never resurrect a timed-out request.
            w.results.remove(arg);
        }
    }
    public synchronized View view(String device, String arg) {
        WatchState w = watches.get(device);
        if (w == null) return new View(null, null, Status.NONE);
        expire(w);
        if (w.pending != null && w.pending.arg().equals(arg)) return new View(w.reports.get(arg), w.pending.value(), Status.WAITING);
        return w.results.getOrDefault(arg, new View(w.reports.get(arg), null, Status.NONE));
    }
    public synchronized boolean pending(String device) {
        WatchState w = watches.get(device);
        if (w == null) return false;
        expire(w);
        return w.pending != null;
    }
    public synchronized void reset(String device) { watches.remove(device); }
}
