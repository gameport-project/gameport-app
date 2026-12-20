package app.gameport.hook;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Writes one log line for each Steam ticket the game asked for, so that a refusal by the game's own servers can be told from a ticket that was stale, reused or never given. A line says what
 * the request was for (the session ticket, the one of a web service with its identity name, the encrypted app ticket), how long GamePort took to answer, what it answered, the size of the
 * ticket, how long it was since the last ticket given for the same request kind and identity, and whether the one given is the same as that last one (compared by a hash, never by value).
 * The ticket itself is never written.
 *
 * Plain Java, so it can be tested on a computer.
 */
final class TicketEvents {
    /** The marker the report looks for in the game's log. */
    static final String MARKER = "ticket-event";

    private static final class Last {
        final long atMs;
        final int hash;

        Last(long atMs, int hash) {
            this.atMs = atMs;
            this.hash = hash;
        }
    }

    private final Map<String, Last> last = new HashMap<>();

    /**
     * The line for one request: [kind] is session, web or encrypted, [identity] the name of the service a web ticket was asked for (empty for none), [answer] what GamePort said
     * (ok, none, blocked, played-without), [ticket] what was handed to the game (null for none).
     */
    synchronized String line(String kind, String id, String identity, long nowMs, long tookMs, String answer, byte[] ticket) {
        String key = kind + "|" + (identity == null ? "" : identity);
        Last before = last.get(key);
        int hash = ticket == null ? 0 : java.util.Arrays.hashCode(ticket);
        StringBuilder out = new StringBuilder(MARKER);
        out.append(" kind=").append(kind);
        out.append(" request=").append(id == null || id.trim().isEmpty() ? "-" : clean(id));
        out.append(" identity=").append(identity == null || identity.trim().isEmpty() ? "-" : clean(identity));
        out.append(" tookMs=").append(tookMs);
        out.append(" answer=").append(answer);
        out.append(" bytes=").append(ticket == null ? 0 : ticket.length);
        if (before == null) {
            out.append(" sinceLastMs=-");
            out.append(" sameAsLast=-");
        } else {
            out.append(String.format(Locale.ROOT, " sinceLastMs=%d", nowMs - before.atMs));
            out.append(" sameAsLast=").append(ticket != null && before.hash == hash ? "yes" : "no");
        }
        if (ticket != null) last.put(key, new Last(nowMs, hash));
        return out.toString();
    }

    /** Only letters, digits and a few signs: an identity or an id is a short name, and whatever else it holds is not written. */
    static String clean(String value) {
        StringBuilder out = new StringBuilder();
        String text = value.trim();
        for (int i = 0; i < text.length() && out.length() < 48; i++) {
            char c = text.charAt(i);
            out.append(Character.isLetterOrDigit(c) || c == '.' || c == '_' || c == '-' || c == ':' ? c : '_');
        }
        return out.toString();
    }
}
