// SPDX-License-Identifier: AGPL-3.0-or-later
import org.still.companion.StillConfigRequests;
import org.still.companion.StillConfigRequests.Status;
import java.util.concurrent.atomic.AtomicLong;

public class ConfigRequestChecks {
    static void check(boolean b) { if (!b) throw new AssertionError(); }
    public static void main(String[] args) {
        AtomicLong time = new AtomicLong(100);
        var r = new StillConfigRequests(time::get);
        String a = "HEART_RATE_ALL_DAY_MONITORING", b = "STRESS_MONITORING";
        check(r.begin("a", "PASSWORD_TEXT", null, "1234") == null);
        check(r.begin("a", a, "60", "123") == null);
        r.report("a", a, "60"); r.report("b", a, "300");
        check(r.begin("a", a, "300", "60") == null);
        String token = r.begin("a", a, "60", "300"); check(token != null);
        check(r.view("a", a).reported().equals("60")); check(r.view("a", a).requested().equals("300"));
        check(r.view("a", a).status() == Status.WAITING && r.pending("a"));
        check(r.begin("a", b, "false", "true") == null);
        check(r.claim("b", token) == null);
        // An observation before dispatch does not resolve a pending change.
        r.report("a", a, "60"); check(r.pending("a"));
        check(r.claim("a", token) != null); check(r.claim("a", token) == null);
        r.report("b", a, "300"); r.report("a", b, "true"); check(r.pending("a"));
        r.report("a", a, "300"); check(!r.pending("a")); check(r.view("a", a).status() == Status.MATCH);
        check(r.view("a", a).reported().equals("300"));
        token = r.begin("a", a, "300", "60"); check(r.claim("a", token) != null);
        r.report("a", a, "300"); check(r.view("a", a).status() == Status.DIFFERENT);
        check(r.view("a", a).reported().equals("300"));
        token = r.begin("a", a, "300", "60"); check(r.claim("a", token) != null);
        time.addAndGet(15000); check(!r.pending("a") && r.view("a", a).status() == Status.TIMEOUT);
        r.report("a", a, "60"); check(r.view("a", a).status() == Status.NONE && r.view("a", a).reported().equals("60"));
        token = r.begin("a", a, "60", "300"); time.addAndGet(15000); check(r.claim("a", token) == null);
        token = r.begin("a", a, "60", "300"); r.report("a", a, "600"); check(r.claim("a", token) == null); check(r.view("a", a).status() == Status.NOT_SENT);
        token = r.begin("a", a, "600", "300"); r.notSent("a", token); check(r.view("a", a).status() == Status.NOT_SENT);
        token = r.begin("a", a, "600", "300"); r.reset("a"); check(r.claim("a", token) == null && r.view("a", a).reported() == null);
        check(r.view("b", a).reported().equals("300"));
        System.out.println("PASS: config allowlist, device isolation, stale expectations, single-use token, actual reports, mismatch, timeout, late reports, rejection and reconnect reset");
    }
}
