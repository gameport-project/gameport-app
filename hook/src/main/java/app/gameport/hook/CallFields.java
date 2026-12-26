package app.gameport.hook;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** What the game's Steam stand-in and the hook tell each other: lines "key, tab, value", the value in hexadecimal so that it can hold anything. A key can come several times. */
final class CallFields {
    private final List<String> keys = new ArrayList<>();
    private final List<String> values = new ArrayList<>();

    CallFields add(String key, String value) {
        keys.add(key);
        values.add(value);
        return this;
    }

    CallFields add(String key, long value) {
        return add(key, Long.toString(value));
    }

    /** The first value of [key], or null. */
    String get(String key) {
        int at = keys.indexOf(key);
        return at < 0 ? null : values.get(at);
    }

    long number(String key, long none) {
        String value = get(key);
        try {
            return value == null ? none : Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return none;
        }
    }

    List<String> every(String key) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < keys.size(); i++) if (keys.get(i).equals(key)) out.add(values.get(i));
        return out;
    }

    byte[] bytes() {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < keys.size(); i++) {
            out.append(keys.get(i)).append('\t');
            for (byte b : values.get(i).getBytes(StandardCharsets.UTF_8)) {
                out.append(Character.forDigit((b >> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
            }
            out.append('\n');
        }
        return out.toString().getBytes(StandardCharsets.US_ASCII);
    }

    static CallFields parse(byte[] text) {
        CallFields out = new CallFields();
        for (String line : new String(text, StandardCharsets.US_ASCII).split("\n")) {
            int tab = line.indexOf('\t');
            if (tab < 0 || (line.length() - tab - 1) % 2 != 0) continue;
            ByteArrayOutputStream value = new ByteArrayOutputStream();
            boolean good = true;
            for (int i = tab + 1; i < line.length() && good; i += 2) {
                int high = Character.digit(line.charAt(i), 16);
                int low = Character.digit(line.charAt(i + 1), 16);
                good = high >= 0 && low >= 0;
                if (good) value.write(high << 4 | low);
            }
            if (good) out.add(line.substring(0, tab), new String(value.toByteArray(), StandardCharsets.UTF_8));
        }
        return out;
    }
}
