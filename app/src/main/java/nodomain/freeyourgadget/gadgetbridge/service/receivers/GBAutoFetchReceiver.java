/*  Copyright (C) 2018-2025 Daniele Gobbetti, José Rebelo, Martin

    This file is part of Gadgetbridge.

    Gadgetbridge is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as published
    by the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    Gadgetbridge is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>. */
package nodomain.freeyourgadget.gadgetbridge.service.receivers;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import nodomain.freeyourgadget.gadgetbridge.BuildConfig;
import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.RecordedDataTypes;
import nodomain.freeyourgadget.gadgetbridge.util.GB;
import nodomain.freeyourgadget.gadgetbridge.util.GBPrefs;
import nodomain.freeyourgadget.gadgetbridge.util.preferences.DevicePrefs;


public class GBAutoFetchReceiver extends BroadcastReceiver {
    private static final Logger LOG = LoggerFactory.getLogger(GBAutoFetchReceiver.class);

    private static final String PREF_AUTO_FETCH_LAST_TIME = "auto_fetch_last_time";

    @Override
    public void onReceive(final Context context, final Intent intent) {
        LOG.info("Trigger auto fetch by {}", intent.getAction());
        for (GBDevice device : GBApplication.app().getDeviceManager().getSelectedDevices()) {
            fetchIfDue(device);
        }
    }

    /** Coalesce unlock, connection and foreground triggers for the same watch. */
    public static synchronized void fetchIfDue(final GBDevice device) {
        if (!device.isInitialized() || device.isBusy() || !device.getDeviceCoordinator().supportsDataFetching(device)) {
            return;
        }
        final Context context = GBApplication.getContext();
        final GBPrefs prefs = GBApplication.getPrefs();
        if (!prefs.getBoolean(GBPrefs.PREF_AUTO_FETCH_ENABLED, context.getResources().getBoolean(R.bool.auto_fetch_default_enabled))) {
            return;
        }

        final long now = System.currentTimeMillis();
        final int interval = prefs.getInt(GBPrefs.PREF_AUTO_FETCH_INTERVAL_LIMIT,
                context.getResources().getInteger(R.integer.auto_fetch_default_interval));
        final DevicePrefs devicePrefs = GBApplication.getDevicePrefs(device);
        final long lastRequest = devicePrefs.getLong(PREF_AUTO_FETCH_LAST_TIME, 0);
        final long lastFetchEnd = BuildConfig.PRIVATE_STILL ? devicePrefs.getLong(GB.PREF_LAST_REPORTED_FETCH_END, 0) : 0;
        final long minimumIntervalMs = Math.max(interval * 60_000L, BuildConfig.PRIVATE_STILL ? 1_000L : 0L);
        if (!fetchDue(now, lastRequest, lastFetchEnd, minimumIntervalMs)) {
            return;
        }

        LOG.debug("Auto-fetching from {}", device);
        markRequested(devicePrefs, now);
        GBApplication.deviceService(device).onFetchRecordedData(RecordedDataTypes.TYPE_SYNC);
    }

    public static void markRequested(final DevicePrefs prefs, final long now) {
        prefs.getPreferences().edit().putLong(PREF_AUTO_FETCH_LAST_TIME, now).apply();
    }

    static boolean fetchDue(final long now, final long lastRequest, final long lastFetchEnd, final long minimumIntervalMs) {
        // A clock correction or a backup from a phone with a future clock must not block a fetch.
        final long lastSync = Math.max(lastRequest <= now ? lastRequest : 0, lastFetchEnd <= now ? lastFetchEnd : 0);
        return now - lastSync >= minimumIntervalMs;
    }
}
