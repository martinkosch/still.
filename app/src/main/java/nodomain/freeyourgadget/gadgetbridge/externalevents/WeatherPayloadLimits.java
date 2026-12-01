// SPDX-License-Identifier: AGPL-3.0-or-later
package nodomain.freeyourgadget.gadgetbridge.externalevents;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;

/** Resource bounds for the externally accessible generic weather contract. No Android dependencies. */
public final class WeatherPayloadLimits {
    public static final int MAX_COMPRESSED = 512 * 1024;
    public static final int MAX_EXPANDED = 2 * 1024 * 1024;
    public static final int MAX_LOCATIONS = 128;
    public static final int MAX_DAYS = 64;
    public static final int MAX_HOURS = 768;
    private WeatherPayloadLimits() {}

    public static String gunzip(byte[] bytes) throws IOException {
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_COMPRESSED) throw new IOException("Invalid compressed weather size");
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(bytes));
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) {
                if (n > MAX_EXPANDED - out.size()) throw new IOException("Weather expansion limit exceeded");
                out.write(buffer, 0, n);
            }
            String result = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(out.toByteArray())).toString();
            checkJsonEnvelope(result);
            return result;
        }
    }

    /** Bound nesting before org.json recursively parses untrusted data. Not a JSON parser. */
    public static void checkJsonEnvelope(String text) throws IOException {
        if (text == null || text.trim().isEmpty() || text.length() > MAX_EXPANDED) throw new IOException("Invalid weather JSON size");
        int depth = 0;
        char[] stack = new char[16];
        boolean started = false, ended = false;
        char quote = 0;
        boolean escaped = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (ended) {
                if (!Character.isWhitespace(c)) throw new IOException("Trailing weather JSON data");
                continue;
            }
            if (!started) {
                if (Character.isWhitespace(c)) continue;
                if (c != '[' && c != '{') throw new IOException("Invalid weather JSON root");
                started = true;
            }
            if (quote != 0) {
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == quote) quote = 0;
            } else if (c == '"' || c == '\'') { // org.json also accepts single-quoted strings
                quote = c;
            } else if (c == '/' || c == '#') {
                throw new IOException("Weather JSON comments are not accepted");
            } else if (c == '[' || c == '{') {
                if (depth >= stack.length) throw new IOException("Weather nesting limit exceeded");
                stack[depth++] = c;
            } else if (c == ']' || c == '}') {
                if (depth == 0 || stack[depth - 1] != (c == ']' ? '[' : '{')) throw new IOException("Invalid weather JSON envelope");
                if (--depth == 0) ended = true;
            }
        }
        if (!ended || depth != 0 || quote != 0) throw new IOException("Incomplete weather JSON");
    }
}
