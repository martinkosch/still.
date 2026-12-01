// SPDX-License-Identifier: AGPL-3.0-or-later
import nodomain.freeyourgadget.gadgetbridge.externalevents.WeatherPayloadLimits;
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
        System.out.println("PASS: generic weather gzip round trip, legacy quoted text, malformed UTF-8, compressed/expanded limits, truncated gzip, depth and envelope checks");
    }
}
