package app.gameport.hook;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.net.TrafficStats;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.RandomAccessFile;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;
import java.util.zip.GZIPOutputStream;

/**
 * Collects what a problem report needs from inside the game, since an app only sees its own process, and hands it
 * to GamePort: the game's system log (the first lines, which hold the start, and the latest), the engine's own log
 * files, how the last runs ended with the crash trace Android kept for the game, the libraries really loaded, and
 * how the game was started. It keeps sending while the game runs, so a crash leaves something behind.
 */
final class SessionLog {
    private static final String TAG = "GPHook";
    private static final int HEAD_LINES = 1500;
    private static final int TAIL_LINES = 3500;
    private static final int MAX_ENGINE_FILES = 4;
    private static final int MAX_ENGINE_BYTES = 120_000;
    private static final int MAX_TRACE_BYTES = 1_500_000;
    /** The first minutes are the ones that explain a game that closes at once: send often, then rarely. */
    // Close together at first: an engine writes its log in bursts, and a game that fails does so within seconds of its start.
    // The first ones are very early: a game that dies within a few seconds of its start (seen on a Pico 4) left nothing behind when the first one was at two seconds.
    // A send costs nothing when nothing changed since the last one.
    private static final long[] EARLY_FLUSHES_MS = {500, 1_000, 1_500, 2_000, 3_000, 4_000, 6_000, 8_000, 10_000, 14_000, 20_000, 30_000, 40_000};
    private static final long LATER_FLUSH_MS = 30_000;

    private final Context context;
    /** When this process began, in wall-clock milliseconds: what tells a table of this run from the one the run before left. */
    private final long processStartMs = System.currentTimeMillis() - (android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime());
    /** The lines handed over, also the lock that guards them and [version]. */
    private final KeptLines lines = new KeptLines(HEAD_LINES, TAIL_LINES);

    /** What the game asked for natively and did not find, seen in its whole log and not only the lines kept (see [NativeGaps]). */
    private final NativeGaps nativeGaps = new NativeGaps();
    /** What the whole log says (exceptions, repeats, sign-in problems, session states, frame rate, steps), counted on every line and not only the kept ones (see [StreamDigest]). */
    private final StreamDigest digest = new StreamDigest();
    /** The runtime's once-a-second performance lines (frame rate, CPU and GPU levels), kept apart because they would flood the log. */
    private final ArrayDeque<String> performance = new ArrayDeque<>();
    private static final int PERFORMANCE_LINES = 180;
    /** How much data the game has received and sent, sampled every few seconds: tells whether a transfer that looks stuck moves at all. */
    private final ArrayDeque<String> network = new ArrayDeque<>();
    private static final int NETWORK_LINES = 300;
    private static final long NETWORK_EVERY_MS = 5_000;
    private int networkVersion;
    private int sentNetworkVersion = -1;
    /** What each thread of the game was doing at a few moments (state and processor time), to tell a game that waits from one that works when its log stops. */
    private final ArrayList<String> threads = new ArrayList<>();
    private static final long[] THREAD_SNAPSHOTS_MS = {8_000, 20_000, 45_000};
    private int threadsVersion;
    private int sentThreadsVersion = -1;
    /** Files of diagnostics from {@link Diagnostics}, by name: each is sent as a file of the report (diag-<name>.txt). */
    private final java.util.LinkedHashMap<String, String> diagnostics = new java.util.LinkedHashMap<>();
    private int diagnosticsVersion;
    private int sentDiagnosticsVersion = -1;
    private Handler handler;
    private final LogKeeper keeper;
    private int version;
    private int sentVersion = -1;
    private boolean exitSent;
    private int flushes;
    /** Counts the performance lines, so a flush knows they changed even when the main log is quiet. */
    private int performanceVersion;
    private int sentPerformanceVersion = -1;
    private String sentLibraries = "";
    /**
     * The calls the game made to Steam, as the shim's table says (see [SteamCalls]). The counts never stop growing, so the table is sent again when a new kind of call appears
     * and otherwise at most every two minutes, not at each flush: a quiet game would otherwise send its whole report every thirty seconds.
     */
    private static final long STEAM_CALLS_REFRESH_MS = 120_000;
    private int sentSteamKinds = -1;
    private long sentSteamCallsAt;
    private String previousRunCalls;
    private volatile String launchInfo = "";
    private String lastEngineDigest = "";
    private volatile boolean crashFlushed = false;
    /** The record kept in the game's own folder, which survives what the hand-overs to GamePort do not (see {@link BlackBox}). */
    private final BlackBox box;
    /** A hand-over to GamePort gives up waiting after this long: GamePort stopped by the headset, or not answering, must not stop the hand-overs that follow. */
    private static final long SEND_TIMEOUT_MS = 8_000;
    private final java.util.concurrent.ExecutorService sender = java.util.concurrent.Executors.newSingleThreadExecutor(new java.util.concurrent.ThreadFactory() {
        @Override public Thread newThread(Runnable task) {
            Thread thread = new Thread(task, "gameport-send");
            thread.setDaemon(true);
            return thread;
        }
    });
    /** The call to GamePort that is on its way, null when none: only one at a time. */
    private volatile java.util.concurrent.Future<Bundle> sending;

    SessionLog(Context context) {
        this.context = context.getApplicationContext();
        this.box = new BlackBox(this.context);
        this.keeper = new LogKeeper(new File(this.context.getExternalFilesDir(null), "gameport"));
    }

    /** How the game was started (action, categories, flags, extra names), recorded when its first screen is created. */
    void setLaunchInfo(String info) {
        launchInfo = info;
    }

    void start() {
        box.start();
        noteStartContext();
        noteUncaughtExceptions();
        // The layer's files about the controllers that the run before left are set apart before this run's layer writes its own (see ControllerFiles).
        File files = context.getExternalFilesDir(null);
        ControllerFiles.setPreviousApart(files == null ? null : new File(files, "gameport"));
        HandlerThread thread = new HandlerThread("gameport-log");
        thread.start();
        handler = new Handler(thread.getLooper());
        Thread reader = new Thread(new Runnable() {
            @Override public void run() { follow(); }
        }, "gameport-logcat");
        reader.setDaemon(true);
        reader.start();
        Thread perf = new Thread(new Runnable() {
            @Override public void run() { followPerformance(); }
        }, "gameport-perf");
        perf.setDaemon(true);
        perf.start();
        Thread net = new Thread(new Runnable() {
            @Override public void run() { followNetwork(); }
        }, "gameport-net");
        net.setDaemon(true);
        net.start();
        new Diagnostics(context, this).start();
        Thread snapshots = new Thread(new Runnable() {
            @Override public void run() { followThreads(); }
        }, "gameport-threads");
        snapshots.setDaemon(true);
        snapshots.start();
        scheduleNext();
    }

    /** What the device had at the start of the run, written in the record that is handed over after it: free space of the game's storage and the memory. */
    private void noteStartContext() {
        try {
            File files = context.getExternalFilesDir(null);
            long free = files == null ? -1 : files.getUsableSpace() / (1024 * 1024);
            ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
            ((ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(memory);
            box.note("start: storage free " + free + " MiB, memory available " + memory.availMem / (1024 * 1024) + " of " + memory.totalMem / (1024 * 1024) + " MiB, low memory " + memory.lowMemory);
        } catch (Throwable ignored) {
            // The record simply lacks the line.
        }
    }

    /**
     * A Java exception nobody catches ends the game with nothing said: its stack is kept in the black box and handed over at once (for at most a second and a half, the process
     * is about to end), then the handler that was there goes on as it would have. A game that sets its own handler later simply replaces this one. Never disturbs the game.
     */
    private void noteUncaughtExceptions() {
        try {
            final Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
                @Override public void uncaughtException(Thread thread, Throwable error) {
                    try {
                        String stack = Log.getStackTraceString(error);
                        if (stack.length() > 6_000) stack = stack.substring(0, 6_000);
                        box.note("uncaught exception in thread " + thread.getName() + ": " + stack.replace('\n', '|'));
                        putDiagnostic("uncaught-exception", "thread " + thread.getName() + "\n" + stack);
                        Thread sender = new Thread(new Runnable() {
                            @Override public void run() { try { flush(); } catch (Throwable ignored) { } }
                        }, "gameport-last-send");
                        sender.setDaemon(true);
                        sender.start();
                        sender.join(1_500);
                    } catch (Throwable ignored) {
                        // The game's own end goes on.
                    }
                    if (before != null) before.uncaughtException(thread, error);
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "the uncaught exceptions cannot be followed", t);
        }
    }

    /** Keeps a diagnostic file (replacing the one of the same name); it goes to GamePort with the next hand-over. */
    void putDiagnostic(String name, String text) {
        synchronized (diagnostics) {
            diagnostics.put(name, text);
            diagnosticsVersion++;
        }
    }

    /** Writes the state of every thread of the game (read from /proc, which a process may read for itself) at a few moments after its start. */
    private void followThreads() {
        try {
            long started = System.currentTimeMillis();
            for (long at : THREAD_SNAPSHOTS_MS) {
                long wait = at - (System.currentTimeMillis() - started);
                if (wait > 0) Thread.sleep(wait);
                StringBuilder text = new StringBuilder("after " + ((System.currentTimeMillis() - started) / 1000) + " s (tid, name, state S=sleeping R=running D=blocked, processor ticks user+system):\n");
                File[] tasks = new File("/proc/self/task").listFiles();
                if (tasks != null) {
                    Arrays.sort(tasks);
                    for (File task : tasks) {
                        try {
                            String stat = readSmall(new File(task, "stat"));
                            int open = stat.indexOf('('), close = stat.lastIndexOf(')');
                            if (open < 0 || close < open) continue;
                            String[] rest = stat.substring(close + 2).split(" ");
                            // After the name: state is field 0, utime field 11, stime field 12.
                            String state = rest.length > 0 ? rest[0] : "?";
                            long ticks = rest.length > 12 ? Long.parseLong(rest[11]) + Long.parseLong(rest[12]) : -1;
                            text.append(task.getName()).append(' ').append(stat, open + 1, close).append(' ').append(state).append(' ').append(ticks).append('\n');
                        } catch (Throwable ignored) {
                            // A thread that ended meanwhile.
                        }
                    }
                }
                synchronized (threads) {
                    threads.add(text.toString());
                    threadsVersion++;
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "the threads of the game cannot be listed", t);
        }
    }

    private static String readSmall(File file) throws java.io.IOException {
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[2048];
            int n = in.read(buffer);
            return n <= 0 ? "" : new String(buffer, 0, n, "UTF-8").trim();
        }
    }

    /**
     * Samples the bytes this game received and sent (the system's counters for its own uid, which any app may read). A line is kept when something moved, and
     * at least every half minute otherwise, so a quiet stretch shows as one.
     */
    private void followNetwork() {
        try {
            int uid = android.os.Process.myUid();
            long started = System.currentTimeMillis();
            long lastRx = TrafficStats.getUidRxBytes(uid);
            long lastTx = TrafficStats.getUidTxBytes(uid);
            if (lastRx == TrafficStats.UNSUPPORTED || lastTx == TrafficStats.UNSUPPORTED) {
                synchronized (network) { network.addLast("the system does not count this game's traffic"); networkVersion++; }
                // The memory is read from /proc, not from the traffic counters: it is still followed.
                while (true) {
                    Thread.sleep(NETWORK_EVERY_MS);
                    sampleMemory(started);
                }
            }
            long lastWritten = 0;
            while (true) {
                Thread.sleep(NETWORK_EVERY_MS);
                long rx = TrafficStats.getUidRxBytes(uid);
                long tx = TrafficStats.getUidTxBytes(uid);
                long now = System.currentTimeMillis();
                long moved = (rx - lastRx) + (tx - lastTx);
                if (moved > 0 || now - lastWritten >= 30_000) {
                    String line = ((now - started) / 1000) + " s: received " + rx + " B (+" + (rx - lastRx) + "), sent " + tx + " B (+" + (tx - lastTx) + ")";
                    synchronized (network) {
                        network.addLast(line);
                        if (moved > 0) networkVersion++;
                        if (network.size() > NETWORK_LINES) network.removeFirst();
                    }
                    lastWritten = now;
                }
                lastRx = rx;
                lastTx = tx;
                sampleMemory(started);
            }
        } catch (Throwable t) {
            Log.w(TAG, "the game's traffic cannot be followed", t);
        }
    }

    /** The memory the game holds and the device has left, read from /proc (an app may read its own): a game that leaks or is short of memory shows it over time. */
    private void sampleMemory(long started) {
        try {
            long resident = kbOf(readSmall(new File("/proc/self/status")), "VmRSS:");
            long available = kbOf(readSmall(new File("/proc/meminfo")), "MemAvailable:");
            if (resident < 0 || available < 0) return;
            if (digest.memory(System.currentTimeMillis(), started, resident, available)) synchronized (network) { networkVersion++; }
        } catch (Throwable ignored) {
            // Not readable on this system: the report simply has no memory lines.
        }
    }

    /** The number of a line such as "VmRSS:   123456 kB", or -1. */
    private static long kbOf(String text, String key) {
        int at = text.indexOf(key);
        if (at < 0) return -1;
        int start = at + key.length();
        while (start < text.length() && text.charAt(start) == ' ') start++;
        int end = start;
        while (end < text.length() && Character.isDigit(text.charAt(end))) end++;
        return end > start ? Long.parseLong(text.substring(start, end)) : -1;
    }

    /** Sends what is new now (the game left the screen or is closing). */
    void flushSoon() {
        if (handler != null) handler.post(new Runnable() {
            @Override public void run() { flush(); }
        });
    }

    /** Sends what is new on the calling thread; for the last moments of the process. */
    /** Keeps what every thread was doing as the process begins to end (diag-exit.txt of the report). */
    void noteExit() {
        try {
            putDiagnostic("exit", Diagnostics.atExit());
        } catch (Throwable ignored) {
            // The report simply has no such file.
        }
    }

    void flushNow() {
        flush();
    }

    private void scheduleNext() {
        long delay = flushes < EARLY_FLUSHES_MS.length
                ? EARLY_FLUSHES_MS[flushes] - (flushes == 0 ? 0 : EARLY_FLUSHES_MS[flushes - 1])
                : LATER_FLUSH_MS;
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                flushes++;
                flush();
                scheduleNext();
            }
        }, delay);
    }

    private static final int MAX_OBB_SIGNALS = 20;
    /** The lines of this run that say whether the engine found its expansion files ([ObbRule#signalOf]), the first ones only. */
    private final java.util.List<String> obbSignals = new java.util.ArrayList<>();

    private void noteObbSignal(String line) {
        String signal = ObbRule.signalOf(line);
        if (signal == null) return;
        synchronized (obbSignals) {
            if (obbSignals.size() < MAX_OBB_SIGNALS) obbSignals.add((line.length() >= 18 ? line.substring(0, 18) + " " : "") + signal);
        }
    }

    private static final int MAX_TICKET_EVENTS = 250;
    /** The lines of this run in which the hook said what each Steam ticket request came to (see TicketEvents): the report keeps them as they are. */
    private final java.util.ArrayDeque<String> ticketEvents = new java.util.ArrayDeque<>();

    private void noteTicketEvent(String line) {
        int at = line.indexOf(TicketEvents.MARKER + " ");
        if (at < 0 || !line.contains(TAG)) return;
        synchronized (ticketEvents) {
            ticketEvents.addLast((line.length() >= 18 ? line.substring(0, 18) + " " : "") + line.substring(at + TicketEvents.MARKER.length() + 1));
            if (ticketEvents.size() > MAX_TICKET_EVENTS) ticketEvents.removeFirst();
        }
    }

    private static final int MAX_LOBBY_EVENTS = 200;
    /** The lines of this run about Valve's Steam client, the lobbies and the network (see LobbyEvents): the report keeps them whatever the log loses. */
    private final java.util.ArrayDeque<String> lobbyEvents = new java.util.ArrayDeque<>();

    private void noteLobbyEvent(String line) {
        if (!LobbyEvents.is(line)) return;
        synchronized (lobbyEvents) {
            lobbyEvents.addLast(line);
            // The first ones tell of the start: the ones in the middle go.
            if (lobbyEvents.size() > MAX_LOBBY_EVENTS) {
                java.util.Iterator<String> at = lobbyEvents.iterator();
                for (int i = 0; i < 40; i++) at.next();
                at.next();
                at.remove();
            }
        }
    }

    private void follow() {
        try {
            // Everything from information up, minus the tags that only repeat themselves every second.
            Process process = new ProcessBuilder(
                    "logcat", "-v", "threadtime", "*:I",
                    "UE:V", "UE4:V", "Unity:V", "GPHook:V", "GPSteam:V", "libc:V",
                    "VrApi:S", "ClientSharedTelemetryStats:S", "TrafficStats:S", "Choreographer:S", "HeapTaskDaemon:S",
                    "OpenGLRenderer:S", "AdrenoGLES-0:S", "NetworkChangedManager:S")
                    .redirectErrorStream(true).start();
            BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), "UTF-8"));
            LogTimes times = new LogTimes(System.currentTimeMillis(), java.util.TimeZone.getDefault());
            String line;
            while ((line = reader.readLine()) != null) {
                box.line();
                if (beforeThisRun(times, line)) continue;
                // On a Pico the frame rate comes from GamePort's OpenXR layer (the same form as Meta's line), and the runtime says once what the system set for the application.
                if ((line.contains(" GPXR") && line.contains("FPS=")) || (line.contains("PxrPerformanceParams") && line.contains("package_name " + context.getPackageName()))) digest.frameRate(line);
                nativeGaps.scan(line);
                noteObbSignal(line);
                noteTicketEvent(line);
                noteLobbyEvent(line);
                // A line that came again and again is counted by the digest and not kept: it filled the kept lines in seconds and hid the rest of the run.
                if (!digest.scan(line)) continue;
                keeper.add(line);
                synchronized (lines) {
                    lines.add(line);
                    version++;
                }
                // A native crash writes this line from the crashing process, which then waits a moment for the crash dumper: that moment is enough to send the log
                // and the engine's own log files, which would be lost with the process otherwise.
                if (GraphicsCache.isGraphicsCrash(line) && line.contains("pid " + android.os.Process.myPid() + " (")) {
                    // Kept for the next start, which puts the shader caches aside (see GraphicsCache).
                    GraphicsCache.noteCrash(new File(context.getFilesDir(), "gameport/graphics_crashed"));
                }
                if (!crashFlushed && line.contains("Fatal signal ")) {
                    crashFlushed = true;
                    try { flush(); } catch (Throwable t) { Log.w(TAG, "the log cannot be sent at the crash", t); }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "the game's log cannot be followed", t);
        }
    }

    /**
     * The system log still holds what the earlier runs of this app wrote, and an app can read all of it: a line written before this process began (a little earlier is allowed,
     * the clock of the log and the one that dates the start are not the same) belongs to a run before and must not count in this one's log, steps or frame rate.
     */
    private boolean beforeThisRun(LogTimes times, String line) {
        long at = times.of(line);
        return at >= 0 && at < processStartMs - 2_000;
    }

    private void followPerformance() {
        try {
            Process process = new ProcessBuilder("logcat", "-v", "threadtime", "VrApi:I", "*:S").redirectErrorStream(true).start();
            BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), "UTF-8"));
            LogTimes times = new LogTimes(System.currentTimeMillis(), java.util.TimeZone.getDefault());
            String line;
            while ((line = reader.readLine()) != null) {
                if (beforeThisRun(times, line)) continue;
                digest.frameRate(line);
                synchronized (performance) {
                    performance.addLast(line);
                    performanceVersion++;
                    if (performance.size() > PERFORMANCE_LINES) performance.removeFirst();
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "the performance lines cannot be followed", t);
        }
    }

    private void flush() {
        String headText;
        String tailText;
        int at;
        // What is sent is more than the log: the libraries the game has loaded by now and the performance lines change without a line of the log,
        // and a game that logs little would leave them as they were a second after its start.
        String libraries = loadedLibraries();
        String librariesSignature = librariesSignature(libraries);
        int performanceAt;
        synchronized (performance) { performanceAt = performanceVersion; }
        int networkAt;
        synchronized (network) { networkAt = networkVersion; }
        int threadsAt;
        synchronized (threads) { threadsAt = threadsVersion; }
        int diagnosticsAt;
        synchronized (diagnostics) { diagnosticsAt = diagnosticsVersion; }
        String steamCalls = steamCalls();
        String ownSignature = ownLogSignature();
        synchronized (lines) {
            at = version;
            if (at == sentVersion && performanceAt == sentPerformanceVersion && networkAt == sentNetworkVersion && threadsAt == sentThreadsVersion && diagnosticsAt == sentDiagnosticsVersion && librariesSignature.equals(sentLibraries) && ownSignature.equals(sentOwnLogSignature) && steamCallsKinds(steamCalls) == sentSteamKinds && System.currentTimeMillis() - sentSteamCallsAt < STEAM_CALLS_REFRESH_MS && exitSent) return;
            headText = lines.startText();
            tailText = lines.endText();
        }
        Bundle extras = new Bundle();
        extras.putByteArray("headGz", gzip(headText));
        extras.putByteArray("logGz", gzip(tailText));
        StringBuilder perf = new StringBuilder();
        synchronized (performance) { for (String line : performance) perf.append(line).append('\n'); }
        extras.putByteArray("performanceGz", gzip(perf.toString()));
        StringBuilder traffic = new StringBuilder();
        synchronized (network) { for (String line : network) traffic.append(line).append('\n'); }
        extras.putByteArray("networkGz", gzip(traffic.toString()));
        StringBuilder snapshots = new StringBuilder();
        synchronized (threads) { for (String text : threads) snapshots.append(text).append('\n'); }
        extras.putByteArray("threadsGz", gzip(snapshots.toString()));
        StringBuilder diag = new StringBuilder();
        synchronized (diagnostics) {
            for (java.util.Map.Entry<String, String> file : diagnostics.entrySet()) diag.append('\u0001').append(file.getKey()).append('\n').append(file.getValue()).append('\n');
        }
        extras.putByteArray("diagGz", gzip(diag.toString()));
        extras.putString("launch", launchInfo);
        extras.putString("nativeGaps", nativeGaps.report());
        // What the game said about its expansion files (mounted, not found, its downloader started), kept with the naming rule's journal.
        StringBuilder obb = new StringBuilder();
        synchronized (obbSignals) { for (String line : obbSignals) obb.append(line).append('\n'); }
        extras.putString("obbSignals", obb.toString());
        StringBuilder tickets = new StringBuilder();
        synchronized (ticketEvents) { for (String line : ticketEvents) tickets.append(line).append('\n'); }
        extras.putString("ticketEvents", tickets.toString());
        StringBuilder lobbies = new StringBuilder();
        synchronized (lobbyEvents) { for (String line : lobbyEvents) lobbies.append(line).append('\n'); }
        extras.putString("lobbyEvents", lobbies.toString());
        // What the OpenXR layer left of the frame rate (asked, answered, accepted, observed): GamePort tells the player when a rate was refused or not kept.
        extras.putString("refreshReport", refreshReport());
        // What each action of the game answered (the layer's table, see xrlayer/action_trace.h): the report says which control does what.
        extras.putString("actions", actionsReport());
        // Every controller table of the game and what its controls did (xrlayer/controller_tables.h, controller_usage.h), and once the ones the run before left.
        addControllerFiles(extras);
        // What the Steam stand-in and the OpenXR layer wrote about the run and the one before (small key=value files of the game's gameport folder).
        addNativeFile(extras, "ticket-trace.txt", "ticketTrace");
        addNativeFile(extras, "ticket-trace.previous.txt", "ticketTracePrev");
        addNativeFile(extras, "xr_frame_counters.txt", "frameCounters");
        addNativeFile(extras, "xr_frame_counters.previous.txt", "frameCountersPrev");
        extras.putString("digest", digest.report());
        // How steady the run was, counted by the digest: the app shows it when the game closes, and sends it with the answer if the player agrees.
        extras.putInt("steadinessSeconds", digest.stabilitySeconds());
        extras.putInt("steadinessHeld", digest.stabilityHeldSeconds());
        extras.putInt("steadinessTarget", digest.stabilityTarget());
        // What the run measured, for the card of the game's page and the advice on the resolution: the size of image, the frame rate, the memory, how long the start took, and how long
        // the run had lasted when this was handed over (a game that stops answering leaves the last of these behind while the run goes on).
        int[] recommended = digest.recommendedImage();
        int[] image = digest.frameImage();
        // Last, so the first thirteen keep their places (a run of an older hook hands over those only): the image the layer gave the game for the player's choice ({0, 0} when nothing was chosen),
        // then whether the game uses space warp (1 or 0).
        int[] given = digest.givenImage();
        extras.putIntArray("runStats", new int[] {
            recommended[0], recommended[1], image[0], image[1],
            digest.fpsMedian(), digest.fpsLowTenth(), digest.fpsSamples(), digest.stabilityTarget(), digest.longestSlowStretch(),
            digest.peakResidentMb(), digest.minAvailableMb(), digest.startupSeconds(),
            (int) ((System.currentTimeMillis() - processStartMs) / 1000),
            given[0], given[1], digest.spaceWarp() ? 1 : digest.frameGenerationOff() ? 2 : 0, digest.foveation(),
        });
        extras.putString("steamCalls", steamCalls);
        extras.putString("libraries", libraries);
        // Which run this is: GamePort keeps the log of the run before when a new one begins.
        extras.putInt("pid", android.os.Process.myPid());
        String engine = engineLogs();
        String engineDigest = Integer.toHexString(engine.hashCode());
        if (!engineDigest.equals(lastEngineDigest) && !engine.isEmpty()) {
            extras.putByteArray("engineGz", gzip(engine));
            lastEngineDigest = engineDigest;
        }
        // The game's own log files (Unity's Player.log, Unreal's newest log): the system's log buffer is small and loses what these keep.
        addOwnLogs(extras);
        if (!exitSent) addPreviousExit(extras);
        // What the run before left in its record, handed over once (it is kept until GamePort has taken it).
        String boxBefore = box.previous();
        if (!boxBefore.isEmpty()) extras.putByteArray("blackBoxGz", gzip(boxBefore));
        // The game's own log of the run before, kept on disk (see LogKeeper): handed over once, with the same care.
        String logBefore = keeper.previous();
        if (!logBefore.isEmpty()) extras.putByteArray("prevLogcatGz", gzip(logBefore));
        // One hand-over at a time: while the one before still waits for GamePort, this one is not made (the next flush tries again), except at a crash, which must go at once.
        java.util.concurrent.Future<Bundle> inFlight = sending;
        if (!crashFlushed && inFlight != null && !inFlight.isDone()) {
            box.note("send skipped: the one before still waits for GamePort");
            return;
        }
        long sendStartedAt = android.os.SystemClock.elapsedRealtime();
        try {
            Bundle result = callGamePort(extras);
            long took = android.os.SystemClock.elapsedRealtime() - sendStartedAt;
            if (result == null) box.sendResult(false, took, "no answer");
            else box.sendResult(true, took, "");
            if (result != null) {
                if (!boxBefore.isEmpty()) box.previousHandedOver();
                if (!logBefore.isEmpty()) keeper.previousHandedOver();
                if (extras.containsKey("previousControllerTablesGz") || extras.containsKey("previousControllerUsageGz")) previousControllersHandedOver = true;
                sentVersion = at;
                sentPerformanceVersion = performanceAt;
                sentNetworkVersion = networkAt;
                sentThreadsVersion = threadsAt;
                sentDiagnosticsVersion = diagnosticsAt;
                sentLibraries = librariesSignature;
                sentOwnLogSignature = ownSignature;
                sentSteamKinds = steamCallsKinds(steamCalls);
                sentSteamCallsAt = System.currentTimeMillis();
                exitSent = true;
            }
        } catch (Throwable t) {
            box.sendResult(false, android.os.SystemClock.elapsedRealtime() - sendStartedAt, t.getClass().getSimpleName() + ": " + t.getMessage());
            Log.w(TAG, "could not hand the log to GamePort", t);
        }
    }

    /**
     * The hand-over itself, on a thread of its own that is waited for a few seconds only: a call that does not come back leaves this one free, and the next flush finds it still on its
     * way and waits its turn. At a crash it is made at once on the calling thread, as it always was.
     */
    private Bundle callGamePort(final Bundle extras) throws Exception {
        if (crashFlushed) return Calls.call(context, Owner.cloud(context), "log", context.getPackageName(), extras);
        java.util.concurrent.Future<Bundle> call = sender.submit(new java.util.concurrent.Callable<Bundle>() {
            @Override public Bundle call() {
                return Calls.call(context, Owner.cloud(context), "log", context.getPackageName(), extras);
            }
        });
        sending = call;
        try {
            return call.get(SEND_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            throw new java.io.IOException("GamePort did not answer in " + SEND_TIMEOUT_MS + " ms");
        } catch (java.util.concurrent.ExecutionException e) {
            throw e.getCause() instanceof Exception ? (Exception) e.getCause() : e;
        }
    }

    /** The frame-rate report of the OpenXR layer (file of the game's folder), or an empty text when the layer left none. */
    private String refreshReport() {
        try {
            File folder = new File(context.getExternalFilesDir(null), "gameport");
            byte[] file = readAll(new File(folder, "xr_refresh.txt"));
            return file == null ? "" : new String(file, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        }
    }

    /** The layer's controller files of the run before were handed over: they are not sent again in this run. */
    private volatile boolean previousControllersHandedOver;

    /** The layer's controller files, gzip-compressed (they can reach a few hundred kilobytes), this run's at every hand-over and the run before's until handed over once. */
    private static final int MAX_NATIVE_FILE_BYTES = 40_000;

    /** A small text file that native code left in the game's gameport folder, handed over as it is (at most 40 KB); nothing when there is none. */
    private void addNativeFile(Bundle extras, String name, String key) {
        try {
            File folder = new File(context.getExternalFilesDir(null), "gameport");
            byte[] file = readAll(new File(folder, name));
            if (file == null || file.length == 0) return;
            String text = new String(file, 0, Math.min(file.length, MAX_NATIVE_FILE_BYTES), "UTF-8");
            extras.putString(key, text);
        } catch (Throwable ignored) {
            // The report goes without it.
        }
    }

    private void addControllerFiles(Bundle extras) {
        try {
            File folder = new File(context.getExternalFilesDir(null), "gameport");
            byte[] tables = ControllerFiles.capped(readAll(new File(folder, ControllerFiles.TABLES)), ControllerFiles.MAX_BYTES);
            byte[] usage = ControllerFiles.capped(readAll(new File(folder, ControllerFiles.USAGE)), ControllerFiles.MAX_BYTES);
            if (tables != null && tables.length > 0) extras.putByteArray("controllerTablesGz", gzip(tables));
            if (usage != null && usage.length > 0) extras.putByteArray("controllerUsageGz", gzip(usage));
            if (previousControllersHandedOver) return;
            byte[] previousTables = ControllerFiles.capped(readAll(new File(folder, ControllerFiles.PREVIOUS_TABLES)), ControllerFiles.MAX_BYTES);
            byte[] previousUsage = ControllerFiles.capped(readAll(new File(folder, ControllerFiles.PREVIOUS_USAGE)), ControllerFiles.MAX_BYTES);
            if (previousTables != null && previousTables.length > 0) extras.putByteArray("previousControllerTablesGz", gzip(previousTables));
            if (previousUsage != null && previousUsage.length > 0) extras.putByteArray("previousControllerUsageGz", gzip(previousUsage));
        } catch (Throwable ignored) {
            // The report goes without them.
        }
    }

    /** The table of what each action answered, kept by the OpenXR layer in a file of the game's folder (at most a few kilobytes), or an empty text when the layer left none. */
    private String actionsReport() {
        try {
            File folder = new File(context.getExternalFilesDir(null), "gameport");
            byte[] file = readAll(new File(folder, "xr_actions.txt"));
            if (file == null) return "";
            // A table longer than 40,000 bytes is cut at the last whole line that fits, so a long one still tells what its first lines say.
            int length = file.length;
            if (length > 40_000) {
                length = 40_000;
                while (length > 0 && file[length - 1] != '\n') length--;
            }
            return new String(file, 0, length, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        }
    }

    /**
     * The table of the calls the game made to Steam, which the shim keeps in a file of the game's folder, and the one the run before left in its own (a game that was killed
     * leaves the table that says how far it got). Read by this process, which owns the folder.
     */
    private String steamCalls() {
        try {
            File folder = new File(context.getExternalFilesDir(null), "gameport");
            byte[] file = readAll(new File(folder, "steam-calls.bin"));
            // The stand-in renames the file of the run before when it starts, which can come after this reads: a table that began before this process is the run before's, not this run's.
            boolean ofThisRun = SteamCalls.startedMs(file) >= processStartMs;
            String current = ofThisRun ? SteamCalls.render(file) : "";
            if (previousRunCalls == null) {
                byte[] before = !ofThisRun && file != null && SteamCalls.startedMs(file) >= 0 ? file : readAll(new File(folder, "steam-calls.previous.bin"));
                previousRunCalls = SteamCalls.render(before);
            }
            if (previousRunCalls.isEmpty()) return current;
            return current + (current.isEmpty() ? "" : "\n\n") + "== The run before this one: the table it left in its file ==\n" + previousRunCalls;
        } catch (Throwable t) {
            return "";
        }
    }

    /** How many kinds of call the text lists (one per line): a call never leaves the table, so a larger number means a new kind appeared. */
    private static int steamCallsKinds(String text) {
        int lines = 0;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) == '\n') lines++;
        return lines;
    }

    private static byte[] readAll(File file) {
        if (!file.isFile() || file.length() > 400_000) return null;
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] bytes = new byte[(int) file.length()];
            int done = 0;
            while (done < bytes.length) {
                int n = in.read(bytes, done, bytes.length - done);
                if (n < 0) break;
                done += n;
            }
            return done == bytes.length ? bytes : Arrays.copyOf(bytes, done);
        } catch (Throwable t) {
            return null;
        }
    }

    private static byte[] gzip(String text) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            GZIPOutputStream zip = new GZIPOutputStream(out);
            zip.write(text.getBytes("UTF-8"));
            zip.close();
            return out.toByteArray();
        } catch (Throwable t) {
            return new byte[0];
        }
    }

    private static byte[] gzip(byte[] bytes) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            GZIPOutputStream zip = new GZIPOutputStream(out);
            zip.write(bytes);
            zip.close();
            return out.toByteArray();
        } catch (Throwable t) {
            return new byte[0];
        }
    }

    /**
     * What tells that the game has loaded another library: the code files only. The other mappings (memory shared with the graphics driver, caches)
     * come and go all the time, and would make every look a change.
     */
    private static String librariesSignature(String libraries) {
        StringBuilder out = new StringBuilder();
        for (String line : libraries.split("\n")) {
            if (line.endsWith(".so") || line.endsWith(".apk") || line.endsWith(".jar") || line.endsWith(".dex") || line.endsWith(".vdex")
                    || line.endsWith(".odex") || line.endsWith(".oat") || line.endsWith(".art")) out.append(line).append('\n');
        }
        return out.toString();
    }

    /** The files this process has mapped (game libraries, GamePort's shim, the OpenXR runtime in use): one path per line. */
    private static String loadedLibraries() {
        TreeSet<String> paths = new TreeSet<>();
        try (BufferedReader reader = new BufferedReader(new FileReader("/proc/self/maps"))) {
            String line;
            while ((line = reader.readLine()) != null) {
                int slash = line.indexOf('/');
                if (slash > 0) paths.add(line.substring(slash));
            }
        } catch (Throwable t) {
            return "(not readable)";
        }
        StringBuilder out = new StringBuilder();
        for (String path : paths) out.append(path).append('\n');
        return out.toString();
    }

    private static final int MAX_OWN_LOG_BYTES = 150_000;
    private String lastOwnLogDigest = "";
    private String lastOwnLogPrevDigest = "";
    private String sentOwnLogSignature = "";

    /**
     * The game's own current log and the one before it: Unity's Player.log and Player-prev.log, or, for Unreal, the newest log of the project's Saved/Logs folder written since this
     * run began and the next newest of that folder. Never any other .log file. Null where there is none.
     */
    private File[] ownLogFiles() {
        File files = context.getExternalFilesDir(null);
        if (files == null) return new File[] {null, null};
        File current = new File(files, "Player.log");
        File previous = new File(files, "Player-prev.log");
        if (current.isFile()) return new File[] {current, previous.isFile() ? previous : null};
        List<File> unreal = new ArrayList<>();
        collect(files, 0, 0L, unreal);
        for (int i = unreal.size() - 1; i >= 0; i--) {
            String path = unreal.get(i).getPath().replace('\\', '/');
            if (!path.contains("/Saved/Logs/")) unreal.remove(i);
        }
        Collections.sort(unreal, new java.util.Comparator<File>() {
            @Override public int compare(File a, File b) { return Long.compare(b.lastModified(), a.lastModified()); }
        });
        File now = null;
        int next = 0;
        if (!unreal.isEmpty() && unreal.get(0).lastModified() >= processStartMs - 5_000) {
            now = unreal.get(0);
            next = 1;
        }
        return new File[] {now, unreal.size() > next ? unreal.get(next) : null};
    }

    /** What tells that the own log changed since it was handed over: the size and the time of change of each file. */
    private String ownLogSignature() {
        try {
            StringBuilder out = new StringBuilder();
            for (File file : ownLogFiles()) if (file != null) out.append(file.getName()).append(':').append(file.length()).append(':').append(file.lastModified()).append(';');
            return out.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private String ownLogText(File file, boolean current) {
        if (file == null || !file.isFile()) return "";
        return "===== " + file.getName() + (current ? " (the log of this run)" : " (the log before the one of this run)") + ", " + file.length() + " bytes, last " + MAX_OWN_LOG_BYTES
                + " kept, file changed at " + file.lastModified() + "; this run: pid " + android.os.Process.myPid() + ", began at " + processStartMs + ", read at " + System.currentTimeMillis() + "\n"
                + tailOf(file, MAX_OWN_LOG_BYTES);
    }

    /** The game's own logs, handed over when they changed. Read again at every hand-over, and so at the last one (the shutdown), which holds the last seconds before the end. */
    private void addOwnLogs(Bundle extras) {
        try {
            File[] files = ownLogFiles();
            String now = ownLogText(files[0], true);
            String digest = Integer.toHexString(now.substring(now.indexOf('\n') + 1 > 0 ? now.indexOf('\n') + 1 : 0).hashCode());
            if (!now.isEmpty() && !digest.equals(lastOwnLogDigest)) {
                extras.putByteArray("ownLogGz", gzip(now));
                lastOwnLogDigest = digest;
            }
            String before = ownLogText(files[1], false);
            String beforeDigest = Integer.toHexString(before.substring(before.indexOf('\n') + 1 > 0 ? before.indexOf('\n') + 1 : 0).hashCode());
            if (!before.isEmpty() && !beforeDigest.equals(lastOwnLogPrevDigest)) {
                extras.putByteArray("ownLogPrevGz", gzip(before));
                lastOwnLogPrevDigest = beforeDigest;
            }
        } catch (Throwable t) {
            Log.w(TAG, "the game's own log could not be read", t);
        }
    }

    /** The newest log files the game's engine wrote in the game's own folders (Unreal's Saved/Logs, for one), their last lines. */
    private String engineLogs() {
        try {
            List<File> found = new ArrayList<>();
            File[] roots = {context.getExternalFilesDir(null), context.getFilesDir(), context.getCacheDir()};
            long since = System.currentTimeMillis() - 3L * 24 * 3600 * 1000;
            for (File root : roots) if (root != null) collect(root, 0, since, found);
            // Unity's own log has its place in the report already (see addOwnLogs).
            for (int i = found.size() - 1; i >= 0; i--) {
                String name = found.get(i).getName();
                if (name.equals("Player.log") || name.equals("Player-prev.log")) found.remove(i);
            }
            Collections.sort(found, new java.util.Comparator<File>() {
                @Override public int compare(File a, File b) { return Long.compare(b.lastModified(), a.lastModified()); }
            });
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < Math.min(MAX_ENGINE_FILES, found.size()); i++) {
                File file = found.get(i);
                out.append("===== ").append(file.getAbsolutePath()).append(" (").append(file.length()).append(" bytes)\n");
                out.append(tailOf(file, MAX_ENGINE_BYTES)).append('\n');
            }
            return out.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private static void collect(File directory, int depth, long since, List<File> out) {
        if (depth > 7) return;
        File[] children = directory.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) {
                // GamePort's own save backups are not the engine's.
                if (!child.getName().startsWith("gameport")) collect(child, depth + 1, since, out);
            } else if (child.getName().endsWith(".log") && child.lastModified() >= since && child.length() > 0) {
                out.add(child);
            }
        }
    }

    private static String tailOf(File file, int bytes) {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            long length = in.length();
            long start = Math.max(0, length - bytes);
            in.seek(start);
            byte[] buffer = new byte[(int) (length - start)];
            in.readFully(buffer);
            return new String(buffer, "UTF-8");
        } catch (Throwable t) {
            return "(not readable)";
        }
    }

    /** How the last runs of this game ended, as Android recorded it, and the native crash trace when there was one. */
    private void addPreviousExit(Bundle extras) {
        if (Build.VERSION.SDK_INT < 30) {
            extras.putString("previousExit", "");
            return;
        }
        try {
            ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            List<ApplicationExitInfo> exits = manager.getHistoricalProcessExitReasons(context.getPackageName(), 0, 5);
            StringBuilder out = new StringBuilder();
            StringBuilder traces = new StringBuilder();
            int tracesKept = 0;
            boolean traced = false;
            for (ApplicationExitInfo info : exits) {
                out.append("time=").append(info.getTimestamp())
                        .append(" pid=").append(info.getPid())
                        .append(" reason=").append(reasonName(info.getReason()))
                        .append(" status=").append(info.getStatus())
                        .append(" importance=").append(info.getImportance())
                        .append(" pss=").append(info.getPss())
                        .append(" rss=").append(info.getRss())
                        .append(" description=").append(info.getDescription())
                        .append('\n');
                int reason = info.getReason();
                // Horizon reports some native crashes as "signaled" with the fault signal as status.
                boolean fault = reason == ApplicationExitInfo.REASON_SIGNALED && Arrays.asList(4, 6, 7, 8, 11).contains(info.getStatus());
                boolean interesting = reason == ApplicationExitInfo.REASON_CRASH_NATIVE || reason == ApplicationExitInfo.REASON_ANR || reason == ApplicationExitInfo.REASON_CRASH
                        || reason == ApplicationExitInfo.REASON_INITIALIZATION_FAILURE || fault;
                if (interesting) {
                    byte[] trace = readTrace(info);
                    // A native crash is written with pieces of the memory: for a run that had the account's session, they are taken out, and a trace that cannot be cleaned is left out.
                    if (trace != null && trace.length > 0 && (reason == ApplicationExitInfo.REASON_CRASH_NATIVE || fault) && SteamHost.couldHoldSession(context, info.getTimestamp())) {
                        trace = looksLikeText(trace) ? null : TombstoneFilter.withoutMemory(trace);
                        if (trace == null) {
                            traces.append("### time=").append(info.getTimestamp()).append(" pid=").append(info.getPid()).append(" reason=").append(reasonName(reason)).append(" trace=left out (the official Steam client was on)\n");
                            continue;
                        }
                    }
                    if (trace != null && trace.length > 0) {
                        // A trace in text (an ANR's, and the crash dump of some systems) is kept as its first lines for each of the last three runs; a binary one (Android's own tombstone) goes whole, once.
                        if (tracesKept < 3) {
                            traces.append("### time=").append(info.getTimestamp()).append(" pid=").append(info.getPid()).append(" reason=").append(reasonName(reason)).append(" bytes=").append(trace.length).append('\n');
                            if (looksLikeText(trace)) traces.append(firstLines(new String(trace, java.nio.charset.StandardCharsets.UTF_8), 60));
                            else traces.append("(binary tombstone, read in crash-summary.txt when it is the newest crash)\n");
                            tracesKept++;
                        }
                        if (!traced && !looksLikeText(trace) && (reason == ApplicationExitInfo.REASON_CRASH_NATIVE || reason == ApplicationExitInfo.REASON_ANR || fault)) {
                            extras.putByteArray("traceGz", gzip(trace));
                            extras.putLong("traceTime", info.getTimestamp());
                            extras.putString("traceKind", reasonName(reason));
                            traced = true;
                        }
                    } else if (tracesKept < 3) {
                        traces.append("### time=").append(info.getTimestamp()).append(" pid=").append(info.getPid()).append(" reason=").append(reasonName(reason)).append(" trace=none (the system gave no trace stream)\n");
                        tracesKept++;
                    }
                }
            }
            extras.putString("previousExit", out.toString());
            extras.putString("exitTraces", traces.toString());
        } catch (Throwable t) {
            extras.putString("previousExit", "");
        }
    }

    /** Whether a trace is text: no zero byte and mostly printable characters at its start (Android's own tombstone is a protocol buffer, which starts with a control byte). */
    static boolean looksLikeText(byte[] trace) {
        int n = Math.min(trace.length, 400);
        if (n == 0) return false;
        int printable = 0;
        for (int i = 0; i < n; i++) {
            int b = trace[i] & 0xff;
            if (b == 0) return false;
            if (b == '\n' || b == '\t' || b == '\r' || (b >= 0x20 && b < 0x7f)) printable++;
        }
        return printable * 100 / n >= 95;
    }

    static String firstLines(String text, int lines) {
        StringBuilder out = new StringBuilder();
        int at = 0;
        for (int i = 0; i < lines && at < text.length(); i++) {
            int end = text.indexOf('\n', at);
            if (end < 0) end = text.length();
            out.append(text, at, end).append('\n');
            at = end + 1;
        }
        return out.toString();
    }

    private static byte[] readTrace(ApplicationExitInfo info) {
        try (InputStream in = info.getTraceInputStream()) {
            if (in == null) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16 * 1024];
            int read;
            while ((read = in.read(buffer)) >= 0 && out.size() < MAX_TRACE_BYTES) out.write(buffer, 0, read);
            return out.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    private static String reasonName(int reason) {
        switch (reason) {
            case ApplicationExitInfo.REASON_EXIT_SELF: return "EXIT_SELF";
            case ApplicationExitInfo.REASON_SIGNALED: return "SIGNALED";
            case ApplicationExitInfo.REASON_LOW_MEMORY: return "LOW_MEMORY";
            case ApplicationExitInfo.REASON_CRASH: return "CRASH";
            case ApplicationExitInfo.REASON_CRASH_NATIVE: return "CRASH_NATIVE";
            case ApplicationExitInfo.REASON_ANR: return "ANR";
            case ApplicationExitInfo.REASON_INITIALIZATION_FAILURE: return "INITIALIZATION_FAILURE";
            case ApplicationExitInfo.REASON_PERMISSION_CHANGE: return "PERMISSION_CHANGE";
            case ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE: return "EXCESSIVE_RESOURCE_USAGE";
            case ApplicationExitInfo.REASON_USER_REQUESTED: return "USER_REQUESTED";
            case ApplicationExitInfo.REASON_USER_STOPPED: return "USER_STOPPED";
            case ApplicationExitInfo.REASON_DEPENDENCY_DIED: return "DEPENDENCY_DIED";
            case 14: return "FREEZER";
            case 15: return "PACKAGE_STATE_CHANGE";
            case 16: return "PACKAGE_UPDATED";
            default: return "OTHER_" + reason;
        }
    }
}
