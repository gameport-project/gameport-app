package app.gameport.hook;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Answers what the game's Steam stand-in cannot do by itself: a web request, a score to send or to read. The two are in the same process and talk through files in the
 * private folder of the game (described in the stand-in's {@code gp_hook_calls.h}). A question is taken as soon as it is seen, then answered on a thread of its own.
 */
final class GameCalls {
    /** Answers the questions of one kind. */
    interface Kind {
        /** Works out the answer of [question]; what it returns is the end of the answer. A failure is told to the game as one. */
        CallFields answer(Question question) throws Exception;
    }

    /** A question being answered. */
    static final class Question {
        final String id;
        final CallFields fields;
        private final File dir;
        private volatile boolean cancelled;
        private volatile Runnable whenCancelled;

        Question(File dir, String id, CallFields fields) {
            this.dir = dir;
            this.id = id;
            this.fields = fields;
        }

        /** The content sent with the question, or null when there is none. */
        File body() {
            return fields.get("body") == null ? null : file("body");
        }

        /** Where the content of the answer goes, as it comes. */
        File data() {
            return file("data");
        }

        void head(CallFields head) throws IOException {
            put(dir, id + ".head", head.bytes());
        }

        boolean cancelled() {
            return cancelled;
        }

        /** What stops the work at once when the game lets go of the question. */
        void onCancel(Runnable stop) {
            whenCancelled = stop;
            if (cancelled) stop.run();
        }

        private void cancel() {
            cancelled = true;
            Runnable stop = whenCancelled;
            if (stop != null) stop.run();
        }

        private File file(String what) {
            return new File(dir, id + "." + what);
        }

        private void clear() {
            for (String what : new String[] {"request", "body", "head", "data", "done", "cancel"}) file(what).delete();
        }
    }

    private static final int THREADS = 8;
    private static final long BUSY_MS = 15, QUIET_MS = 60, QUIET_AFTER_MS = 5_000;

    private final File dir;
    private final Map<String, Kind> kinds;
    private final Map<String, Question> open = new ConcurrentHashMap<>();
    // One set of threads for each kind: long web requests do not hold up a score, which the game waits for a few seconds only.
    private final Map<String, ThreadPoolExecutor> workers = new ConcurrentHashMap<>();
    private long lastSeen = System.nanoTime();

    GameCalls(File dir, Map<String, Kind> kinds) {
        this.dir = dir;
        this.kinds = kinds;
        for (String kind : kinds.keySet()) workers.put(kind, threads(THREADS));
        workers.put("", threads(THREADS));
        // Scores go one after the other, in the order the game gave them.
        workers.put("upload", threads(1));
    }

    private static ThreadPoolExecutor threads(int most) {
        ThreadPoolExecutor workers = new ThreadPoolExecutor(most, most, 20, TimeUnit.SECONDS, new LinkedBlockingQueue<Runnable>(), new ThreadFactory() {
            @Override public Thread newThread(Runnable work) {
                Thread thread = new Thread(work, "gameport-call");
                thread.setDaemon(true);
                return thread;
            }
        });
        workers.allowCoreThreadTimeOut(true);
        return workers;
    }

    /** Clears what an earlier run left, then says that this process (number [process]) listens. False when the folder cannot be used. */
    boolean open(int process) {
        try {
            dir.mkdirs();
            File[] left = dir.listFiles();
            if (left == null) return false;
            for (File file : left) file.delete();
            put(dir, "hook.ready", Integer.toString(process).getBytes("US-ASCII"));
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** Looks for questions until the thread is interrupted. */
    void listen() {
        while (!Thread.currentThread().isInterrupted()) {
            boolean busy;
            try {
                busy = look() || !open.isEmpty();
            } catch (RuntimeException e) {
                busy = false;
            }
            if (busy) lastSeen = System.nanoTime();
            try {
                Thread.sleep(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - lastSeen) < QUIET_AFTER_MS ? BUSY_MS : QUIET_MS);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    /** Takes the questions and the cancellations that are there. */
    boolean look() {
        String[] names = dir.list();
        if (names == null) return false;
        // The folder gives them in any order; their numbers grow, so the shorter one is the earlier one.
        java.util.Arrays.sort(names, new java.util.Comparator<String>() {
            @Override public int compare(String a, String b) {
                return a.length() != b.length() ? Integer.compare(a.length(), b.length()) : a.compareTo(b);
            }
        });
        boolean found = false;
        for (String name : names) {
            if (name.endsWith(".request")) {
                found = true;
                take(name.substring(0, name.length() - ".request".length()));
            } else if (name.endsWith(".cancel")) {
                found = true;
                String id = name.substring(0, name.length() - ".cancel".length());
                Question question = open.get(id);
                if (question == null) new Question(dir, id, new CallFields()).clear();
                else question.cancel();
            }
        }
        return found;
    }

    private void take(String id) {
        File request = new File(dir, id + ".request");
        CallFields fields;
        try {
            fields = CallFields.parse(Files.readAllBytes(request.toPath()));
        } catch (IOException e) {
            return; // taken back by the game
        }
        final Question question = new Question(dir, id, fields);
        open.put(id, question);
        // Gone means taken: the game waits for the answer from here on.
        if (!request.delete()) {
            open.remove(id);
            return;
        }
        ThreadPoolExecutor own = workers.get("upload".equals(fields.get("ask")) ? "upload" : String.valueOf(fields.get("kind")));
        (own != null ? own : workers.get("")).execute(new Runnable() {
            @Override public void run() {
                work(question);
            }
        });
    }

    private void work(Question question) {
        CallFields end;
        try {
            Kind kind = kinds.get(String.valueOf(question.fields.get("kind")));
            end = question.cancelled() ? null : kind == null ? failed("unknown kind") : kind.answer(question);
        } catch (Throwable t) {
            end = failed(t.getClass().getSimpleName());
        }
        try {
            if (!question.cancelled() && end != null) {
                question.file("body").delete();
                put(dir, question.id + ".done", end.bytes());
            }
        } catch (IOException e) {
            // No room for the answer: the game gives up on it by itself.
        } finally {
            open.remove(question.id);
        }
        // The game may have let go of it at the very end: what it left is cleared here or by the next look.
        if (question.cancelled()) question.clear();
    }

    static CallFields failed(String why) {
        return new CallFields().add("result", "failed").add("why", why);
    }

    /** Puts a file in place whole: the other side never sees a part of it. */
    private static void put(File dir, String name, byte[] content) throws IOException {
        File aside = new File(dir, name + ".tmp");
        try (FileOutputStream out = new FileOutputStream(aside)) {
            out.write(content);
        }
        if (!aside.renameTo(new File(dir, name))) {
            aside.delete();
            throw new IOException("cannot put " + name);
        }
    }
}
