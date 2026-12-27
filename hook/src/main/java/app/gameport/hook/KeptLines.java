package app.gameport.hook;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;

/**
 * The lines of the game's log that go into the report: the first ones, which hold the start, and the latest. The voice lines of the Steam stand-in come every few seconds for as long as the
 * game runs: they have a place of their own, so that they neither push the others out nor are pushed out by a game that logs a lot, and the latest are the ones kept.
 *
 * Not safe across threads: the caller holds a lock.
 */
final class KeptLines {
    private static final class Line {
        final long number;
        final String text;

        Line(long number, String text) {
            this.number = number;
            this.text = text;
        }
    }

    /** Half an hour of the voice lines, one every five seconds. */
    static final int VOICE_LINES = 360;

    private final int startLines;
    private final int endLines;
    private final ArrayList<Line> start = new ArrayList<>();
    private final ArrayDeque<Line> end = new ArrayDeque<>();
    private final ArrayDeque<Line> voice = new ArrayDeque<>();
    private long next;

    KeptLines(int startLines, int endLines) {
        this.startLines = startLines;
        this.endLines = endLines;
    }

    void add(String text) {
        Line line = new Line(next++, text);
        if (StreamDigest.isVoice(text)) addLatest(voice, line, VOICE_LINES);
        else if (start.size() < startLines) start.add(line);
        else addLatest(end, line, endLines);
    }

    private static void addLatest(ArrayDeque<Line> lines, Line line, int most) {
        lines.addLast(line);
        if (lines.size() > most) lines.removeFirst();
    }

    /** The first lines, with the voice lines that came among them. */
    String startText() {
        return merged(start, 0, startEnds());
    }

    /** The latest lines, with the voice lines that came after the first ones. */
    String endText() {
        return merged(end, startEnds(), Long.MAX_VALUE);
    }

    /** The number of the first line that no longer belongs to the start: none while the run fits in it. */
    private long startEnds() {
        return end.isEmpty() ? Long.MAX_VALUE : start.get(start.size() - 1).number + 1;
    }

    /** [lines] and the voice lines from [from] up to [until], in the order they came. */
    private String merged(Collection<Line> lines, long from, long until) {
        StringBuilder out = new StringBuilder();
        Iterator<Line> spoken = voice.iterator();
        Line waiting = nextWithin(spoken, from, until);
        for (Line line : lines) {
            for (; waiting != null && waiting.number < line.number; waiting = nextWithin(spoken, from, until)) out.append(waiting.text).append('\n');
            out.append(line.text).append('\n');
        }
        for (; waiting != null; waiting = nextWithin(spoken, from, until)) out.append(waiting.text).append('\n');
        return out.toString();
    }

    private static Line nextWithin(Iterator<Line> lines, long from, long until) {
        while (lines.hasNext()) {
            Line line = lines.next();
            if (line.number >= from && line.number < until) return line;
        }
        return null;
    }
}
