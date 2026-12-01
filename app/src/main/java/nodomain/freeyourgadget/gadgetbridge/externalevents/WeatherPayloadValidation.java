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
    // Use the same six-hour freshness and fifteen-minute clock tolerance as the UI.
    public static boolean fresh(long timestamp, long nowSeconds) {
        return timestamp > 0 && timestamp <= nowSeconds + 900 && nowSeconds - timestamp <= 6 * 3600;
    }
    public static boolean mayReplace(long timestamp, long previous, long nowSeconds) {
        return fresh(timestamp, nowSeconds) && (previous > nowSeconds + 900 || timestamp >= previous);
    }
    public static boolean sameLocation(String first, String second) {
        // The generic broadcast has no authenticated provider or stable location ID.
        String a = first == null ? "" : first.trim();
        String b = second == null ? "" : second.trim();
        return a.equalsIgnoreCase(b);
    }
    public static double boundedNumber(Object raw, double low, double high, boolean integral) throws IOException {
        if (!(raw instanceof Number n)) throw new IOException("Invalid weather number");
        double value = n.doubleValue();
        if (!Double.isFinite(value) || value < low || value > high || (integral && value != Math.rint(value)))
            throw new IOException("Weather number outside supported bounds");
        return value;
    }
    public static int optionalTemperature(Object raw, boolean supplied) throws IOException {
        if (!supplied) return 0;
        if (raw instanceof Number n && n.doubleValue() == 0) return 0; // upstream unknown sentinel
        return currentTemperature(raw);
    }
    public static void temperatureRange(int min, int max) throws IOException {
        if (min != 0 && max != 0 && min > max) throw new IOException("Reversed temperature range");
    }
    public static int forecastTimestamp(Object raw) throws IOException {
        return (int) boundedNumber(raw, 1, Integer.MAX_VALUE, true);
    }
}
