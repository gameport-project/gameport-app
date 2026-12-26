package app.gameport.hook;

import android.content.Context;
import android.os.Bundle;

import java.util.List;

/** What a game asks about one of its leaderboards, passed on to GamePort, which has the connection to Steam. */
final class BoardCall implements GameCalls.Kind {
    private final Context context;

    BoardCall(Context context) {
        this.context = context;
    }

    @Override public CallFields answer(GameCalls.Question question) {
        CallFields asked = question.fields;
        Bundle extras = new Bundle();
        extras.putString("ask", asked.get("ask"));
        extras.putString("name", asked.get("name"));
        extras.putBoolean("make", asked.number("make", 0) != 0);
        for (String key : new String[] {"sort", "display", "request", "from", "to", "method", "score"}) extras.putInt(key, (int) asked.number(key, 0));
        List<String> users = asked.every("user");
        long[] ids = new long[users.size()];
        for (int i = 0; i < ids.length; i++) ids[i] = Long.parseUnsignedLong(users.get(i));
        extras.putLongArray("users", ids);
        List<String> kept = asked.every("detail");
        int[] details = new int[kept.size()];
        for (int i = 0; i < details.length; i++) details[i] = Integer.parseInt(kept.get(i));
        extras.putIntArray("details", details);

        Bundle got = Calls.call(context, Owner.cloud(context), "board", context.getPackageName(), extras);
        // An older GamePort does not know the question.
        String result = got == null ? null : got.getString("result");
        if (result == null) return GameCalls.failed("no answer");
        CallFields answer = new CallFields().add("result", result);
        for (String key : new String[] {"entries", "sort", "display", "rank", "before"}) if (got.containsKey(key)) answer.add(key, got.getInt(key));
        answer.add("changed", got.getBoolean("changed") ? 1 : 0);
        long[] players = got.getLongArray("ids");
        if (players == null) return answer;
        int[] ranks = got.getIntArray("ranks"), scores = got.getIntArray("scores"), counts = got.getIntArray("detailCounts"), all = got.getIntArray("details");
        long[] ugcs = got.getLongArray("ugcs");
        String[] names = got.getStringArray("names");
        int next = 0;
        for (int i = 0; i < players.length; i++) {
            CallFields row = new CallFields().add("id", Long.toUnsignedString(players[i])).add("rank", ranks[i]).add("score", scores[i]).add("ugc", Long.toUnsignedString(ugcs[i])).add("name", names[i]);
            for (int d = 0; d < counts[i]; d++) row.add("detail", all[next++]);
            answer.add("row", new String(row.bytes(), java.nio.charset.StandardCharsets.US_ASCII));
        }
        return answer;
    }
}
