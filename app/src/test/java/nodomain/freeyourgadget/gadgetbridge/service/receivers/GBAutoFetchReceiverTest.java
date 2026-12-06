// SPDX-License-Identifier: AGPL-3.0-or-later
package nodomain.freeyourgadget.gadgetbridge.service.receivers;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GBAutoFetchReceiverTest {
    @Test
    public void keepsOneIntervalSinceLastRequestOrCompletion() {
        final long now = 1_800_000_000_000L;
        final long interval = 15 * 60_000L;
        assertTrue(GBAutoFetchReceiver.fetchDue(now, 0, 0, interval));
        assertFalse(GBAutoFetchReceiver.fetchDue(now, now - 1_000, 0, interval));
        assertFalse(GBAutoFetchReceiver.fetchDue(now, now - interval, now - 30_000, interval));
        assertTrue(GBAutoFetchReceiver.fetchDue(now, now - interval, 0, interval));
        assertTrue(GBAutoFetchReceiver.fetchDue(now, now + 60_000, now + 60_000, interval));
    }
}
