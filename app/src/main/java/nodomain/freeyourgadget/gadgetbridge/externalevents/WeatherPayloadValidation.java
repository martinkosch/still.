// SPDX-License-Identifier: AGPL-3.0-or-later
package nodomain.freeyourgadget.gadgetbridge.externalevents;

import java.io.IOException;

/** Validate required current observations before replacing any cached weather. */
public final class WeatherPayloadValidation {
    private WeatherPayloadValidation() {}
    public static int currentTemperature(Object raw) throws IOException {
        if (!(raw instanceof Number n)) throw new IOException("Missing numeric current temperature");
        final double value = n.doubleValue();
        // WeatherSpec temperatures are integer Kelvin, not degrees Celsius.
        if (!Double.isFinite(value) || value < 180 || value > 350 || value != Math.rint(value))
            throw new IOException("Invalid current temperature");
        return (int) value;
    }
    public static int observationTime(Object raw, boolean supplied, long nowSeconds) throws IOException {
        if (!supplied) {
            // Legacy providers may omit the timestamp: preserve documented receipt-time semantics.
            if (nowSeconds <= 0 || nowSeconds > Integer.MAX_VALUE) throw new IOException("Invalid receipt time");
            return (int) nowSeconds;
        }
        if (!(raw instanceof Number n)) throw new IOException("Invalid observation timestamp");
        double value = n.doubleValue();
        if (!Double.isFinite(value) || value != Math.rint(value) || value <= 0 || value > Integer.MAX_VALUE || value > nowSeconds + 900)
            throw new IOException("Invalid observation timestamp");
        return (int) value;
    }
}
