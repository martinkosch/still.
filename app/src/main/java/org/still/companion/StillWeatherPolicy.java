// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion;

import android.content.Context;

/** Only gates the generic weather broadcast; other upstream weather integrations are unchanged. */
public final class StillWeatherPolicy {
    private StillWeatherPolicy() {}
    public static boolean acceptGenericWeather(Context context) {
        String id = context.getPackageName();
        if (!id.equals("org.still.companion") && !id.startsWith("org.still.companion.")) return true;
        return context.getSharedPreferences("still_ui", Context.MODE_PRIVATE).getBoolean("accept_generic_weather", false);
    }
}
