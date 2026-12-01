// SPDX-License-Identifier: AGPL-3.0-or-later
import nodomain.freeyourgadget.gadgetbridge.externalevents.WeatherPayloadLimits;
import nodomain.freeyourgadget.gadgetbridge.externalevents.WeatherPayloadValidation;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.GZIPOutputStream;

public class WeatherPayloadChecks {
    private static byte[] gzip(byte[] data) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(out)) { gz.write(data); }
        return out.toByteArray();
    }
    interface Check { void run() throws IOException; }
    static void rejects(Check check) throws IOException {
        try { check.run(); } catch (IOException expected) { return; }
        throw new AssertionError("Expected rejection");
    }
    public static void main(String[] args) throws IOException {
        String payload = "[{\"location\":\"Test {city} \\\"quote\\\"\",\"currentTemp\":288,\"forecasts\":[{\"maxTemp\":289}]}]";
        byte[] compressed = gzip(payload.getBytes(StandardCharsets.UTF_8));
        if (!payload.equals(WeatherPayloadLimits.gunzip(compressed))) throw new AssertionError("round trip");
        WeatherPayloadLimits.checkJsonEnvelope("{'location':'Test [city]','currentTemp':288}");
        rejects(() -> WeatherPayloadLimits.gunzip(null));
        rejects(() -> WeatherPayloadLimits.gunzip(new byte[WeatherPayloadLimits.MAX_COMPRESSED+1]));
        rejects(() -> WeatherPayloadLimits.gunzip(new byte[]{1,2,3}));
        rejects(() -> WeatherPayloadLimits.gunzip(Arrays.copyOf(compressed, compressed.length-3)));
        rejects(() -> WeatherPayloadLimits.gunzip(gzip(new byte[]{(byte)0xC0, (byte)0xAF})));
        byte[] bomb = new byte[WeatherPayloadLimits.MAX_EXPANDED+1]; Arrays.fill(bomb,(byte)' ');
        rejects(() -> WeatherPayloadLimits.gunzip(gzip(bomb)));
        rejects(() -> WeatherPayloadLimits.checkJsonEnvelope("[".repeat(17)+"]".repeat(17)));
        rejects(() -> WeatherPayloadLimits.checkJsonEnvelope("[{\"x\":\"unclosed"));
        rejects(() -> WeatherPayloadLimits.checkJsonEnvelope("[]]"));
        rejects(() -> WeatherPayloadLimits.checkJsonEnvelope("[/*comment*/{}]"));
        rejects(() -> WeatherPayloadLimits.checkJsonEnvelope(" "));
        rejects(() -> WeatherPayloadLimits.checkJsonEnvelope("{} {}"));
        rejects(() -> WeatherPayloadLimits.checkJsonEnvelope("{]"));
        rejects(() -> WeatherPayloadLimits.checkJsonEnvelope("{} garbage"));
        rejects(() -> WeatherPayloadLimits.checkJsonEnvelope("true"));
        WeatherPayloadLimits.checkJsonEnvelope("  [{\"currentTemp\":288}] \n");
        if (WeatherPayloadValidation.currentTemperature(288) != 288) throw new AssertionError("temperature");
        for (Object bad : new Object[] { null, "288", 0, 20, 351, 288.5, Double.NaN, Double.POSITIVE_INFINITY })
            rejects(() -> WeatherPayloadValidation.currentTemperature(bad));
        long now = 1_800_000_000L;
        if (WeatherPayloadValidation.observationTime(null, false, now) != now) throw new AssertionError("receipt fallback");
        if (WeatherPayloadValidation.observationTime(now + 900, true, now) != now + 900) throw new AssertionError("clock tolerance");
        for (Object bad : new Object[] { null, "1800000000", -1, 0, now + 901, now * 1000, now + 0.5, Double.NaN })
            rejects(() -> WeatherPayloadValidation.observationTime(bad, true, now));
        if (!WeatherPayloadValidation.fresh(now - 21600, now) || WeatherPayloadValidation.fresh(now - 21601, now)) throw new AssertionError("freshness boundary");
        if (WeatherPayloadValidation.mayReplace(now - 1, now, now) || !WeatherPayloadValidation.mayReplace(now, now, now) || !WeatherPayloadValidation.mayReplace(now, now + 9999, now)) throw new AssertionError("out of order");
        if (!WeatherPayloadValidation.sameLocation(" Aachen ", "aachen") || WeatherPayloadValidation.sameLocation("Aachen", "Berlin")) throw new AssertionError("location matching");
        if (WeatherPayloadValidation.optionalTemperature(0, true) != 0 || WeatherPayloadValidation.optionalTemperature(null, false) != 0) throw new AssertionError("unknown optional temperature");
        rejects(() -> WeatherPayloadValidation.optionalTemperature("0", true));
        rejects(() -> WeatherPayloadValidation.temperatureRange(295, 290));
        rejects(() -> WeatherPayloadValidation.forecastTimestamp(0));
        rejects(() -> WeatherPayloadValidation.forecastTimestamp(2.5));
        rejects(() -> WeatherPayloadValidation.boundedNumber(101, -1, 100, true));
        rejects(() -> WeatherPayloadValidation.boundedNumber(Double.NaN, -1, 500, false));
        rejects(() -> WeatherPayloadValidation.boundedNumber("35", -1, 100, true));
        System.out.println("PASS: stale and out-of-order observations, optional temperature sentinel, reversed ranges, forecast numeric bounds");
        System.out.println("PASS: required Kelvin observation and timestamp validation; one complete JSON envelope");
        System.out.println("PASS: generic weather gzip round trip, legacy quoted text, malformed UTF-8, compressed/expanded limits, truncated gzip, depth and envelope checks");
    }
}
