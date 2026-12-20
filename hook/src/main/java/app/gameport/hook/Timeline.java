package app.gameport.hook;

import java.util.ArrayDeque;
import java.util.Locale;

/**
 * The events around a run that can end or break a game, one line each, in the order they came: {@code +<seconds since the start of the run> <event> <detail>}. Only the latest
 * [capacity] lines are kept. A refusal or a kill that comes right after a pause or a change of network shows at a glance.
 *
 * Plain Java, so it can be tested on a computer.
 */
final class Timeline {
    private final long startedMs;
    private final int capacity;
    private final ArrayDeque<String> lines = new ArrayDeque<>();
    private int dropped;

    Timeline(long startedMs, int capacity) {
        this.startedMs = startedMs;
        this.capacity = capacity;
    }

    /** Adds one event at [nowMs]; returns the whole text after it. */
    synchronized String add(long nowMs, String event, String detail) {
        lines.addLast(String.format(Locale.ROOT, "+%.2f %s %s", (nowMs - startedMs) / 1000.0, event, detail == null ? "" : detail).trim());
        while (lines.size() > capacity) {
            lines.removeFirst();
            dropped++;
        }
        return text();
    }

    synchronized String text() {
        StringBuilder out = new StringBuilder();
        if (dropped > 0) out.append("(").append(dropped).append(" older event(s) left out)\n");
        for (String line : lines) out.append(line).append('\n');
        return out.toString();
    }
}
