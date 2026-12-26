package app.gameport.hook;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Looper;
import android.util.Log;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Map;

/**
 * What a report needs to tell many kinds of trouble apart, gathered once in the game's own process and handed over as files of the report (see
 * {@link SessionLog#putDiagnostic}): when the screens of the game came and went, whether the game can write where it keeps its data, whether the device reaches the
 * servers online games use, and what each thread was doing at a few moments. Nothing here changes what the game does, and nothing leaves the device but the report
 * the player sends.
 */
final class Diagnostics {
    private static final String TAG = "GPHook";
    private static final long[] STACK_MOMENTS_MS = {1_500, 3_000, 5_000, 10_000, 20_000, 40_000, 80_000};
    /** Servers that online games of the headsets reach: a connection to the port 443 only (no request is made), to tell a blocked or broken network from a service that refuses. */
    private static final String[] HOSTS = {"api.epicgames.dev", "api.steampowered.com", "api.gameanalytics.com", "www.google.com"};

    private final Context context;
    private final SessionLog sink;
    private final long started = System.currentTimeMillis();

    Diagnostics(Context context, SessionLog sink) {
        this.context = context.getApplicationContext();
        this.sink = sink;
    }

    void start() {
        watchScreens();
        later("storage", 3_000, new Runnable() { @Override public void run() { sink.putDiagnostic("storage", storage()); } });
        later("network", 4_000, new Runnable() { @Override public void run() { network(); } });
        later("stacks", STACK_MOMENTS_MS[0], new Runnable() { @Override public void run() { stacks(); } });
    }

    private void later(String name, final long afterMs, final Runnable work) {
        Thread thread = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    Thread.sleep(afterMs);
                    work.run();
                } catch (Throwable t) {
                    Log.w(TAG, "a diagnostic stopped", t);
                }
            }
        }, "gameport-diag-" + name);
        thread.setDaemon(true);
        thread.start();
    }

    private String since() {
        return String.format(java.util.Locale.US, "%6.2f s", (System.currentTimeMillis() - started) / 1000.0);
    }

    private final Timeline timeline = new Timeline(started, 150);
    private String lastNetwork = "";

    /** Adds one event to the timeline and hands the whole timeline over (it replaces the earlier one). */
    private void event(String event, String detail) {
        try {
            sink.putDiagnostic("timeline", timeline.add(System.currentTimeMillis(), event, detail));
        } catch (Throwable ignored) {
        }
    }

    /**
     * One timeline of what can end or break a game: its screens (created, resumed, paused, ended), the focus of its window, the screen of the device turning off and on, the network
     * (available, lost, validated, which kind, never a network name or an address), the heat, the battery saver, and the system asking for memory back.
     */
    private void watchScreens() {
        if (!(context instanceof Application)) return;
        final java.util.Set<Integer> watched = new java.util.HashSet<>();
        ((Application) context).registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            private void note(Activity activity, String event) { event("activity-" + event, activity.getClass().getSimpleName()); }
            @Override public void onActivityCreated(Activity a, Bundle b) { note(a, "created"); }
            @Override public void onActivityStarted(Activity a) { note(a, "started"); }
            @Override public void onActivityResumed(Activity a) {
                note(a, "resumed");
                try {
                    if (watched.add(System.identityHashCode(a))) {
                        final String name = a.getClass().getSimpleName();
                        a.getWindow().getDecorView().getViewTreeObserver().addOnWindowFocusChangeListener(new android.view.ViewTreeObserver.OnWindowFocusChangeListener() {
                            @Override public void onWindowFocusChanged(boolean hasFocus) { event("focus", name + " " + (hasFocus ? "gained" : "lost")); }
                        });
                    }
                } catch (Throwable ignored) {
                }
            }
            @Override public void onActivityPaused(Activity a) { note(a, "paused"); }
            @Override public void onActivityStopped(Activity a) { note(a, "stopped"); }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) { note(a, "destroyed" + (a.isFinishing() ? " (finishing)" : "")); }
        });
        watchSystem();
    }

    private void watchSystem() {
        try {
            android.content.IntentFilter filter = new android.content.IntentFilter();
            filter.addAction(android.content.Intent.ACTION_SCREEN_OFF);
            filter.addAction(android.content.Intent.ACTION_SCREEN_ON);
            filter.addAction(android.content.Intent.ACTION_USER_PRESENT);
            filter.addAction(android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
            filter.addAction(android.content.Intent.ACTION_BATTERY_LOW);
            filter.addAction(android.content.Intent.ACTION_BATTERY_OKAY);
            android.content.BroadcastReceiver receiver = new android.content.BroadcastReceiver() {
                @Override public void onReceive(Context c, android.content.Intent intent) {
                    String action = intent.getAction() == null ? "?" : intent.getAction();
                    String detail = "";
                    if (android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED.equals(action)) {
                        android.os.PowerManager power = (android.os.PowerManager) context.getSystemService(Context.POWER_SERVICE);
                        detail = power != null && power.isPowerSaveMode() ? "on" : "off";
                    }
                    event("system", action.substring(action.lastIndexOf('.') + 1).toLowerCase(java.util.Locale.ROOT) + (detail.isEmpty() ? "" : " " + detail));
                }
            };
            if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            else context.registerReceiver(receiver, filter);
        } catch (Throwable t) {
            Log.w(TAG, "the screen and power events cannot be followed", t);
        }
        try {
            ConnectivityManager manager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            manager.registerDefaultNetworkCallback(new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(android.net.Network network) { event("network", "available"); }
                @Override public void onLost(android.net.Network network) { lastNetwork = ""; event("network", "lost"); }
                @Override public void onCapabilitiesChanged(android.net.Network network, NetworkCapabilities caps) {
                    String now = (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "wifi" : caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? "cellular"
                            : caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ? "ethernet" : "other")
                            + (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ? "+vpn" : "")
                            + (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ? " validated" : " not-validated");
                    if (!now.equals(lastNetwork)) {
                        lastNetwork = now;
                        event("network", "changed " + now);
                    }
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "the network changes cannot be followed", t);
        }
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                android.os.PowerManager power = (android.os.PowerManager) context.getSystemService(Context.POWER_SERVICE);
                power.addThermalStatusListener(new java.util.concurrent.Executor() {
                    @Override public void execute(Runnable r) { r.run(); }
                }, new android.os.PowerManager.OnThermalStatusChangedListener() {
                    @Override public void onThermalStatusChanged(int status) { event("thermal", "status " + status); }
                });
            }
        } catch (Throwable t) {
            Log.w(TAG, "the heat cannot be followed", t);
        }
        try {
            ((Application) context).registerComponentCallbacks(new android.content.ComponentCallbacks2() {
                @Override public void onTrimMemory(int level) { event("memory", "trim level " + level); }
                @Override public void onLowMemory() { event("memory", "low memory"); }
                @Override public void onConfigurationChanged(android.content.res.Configuration newConfig) { }
            });
        } catch (Throwable t) {
            Log.w(TAG, "the memory warnings cannot be followed", t);
        }
    }

    private String granted(String permission) {
        return context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED ? "granted" : "not granted";
    }

    /** Whether the game can read and write where it keeps its files and the expansion files, tried with a small file of its own that is removed at once. */
    private String storage() {
        StringBuilder t = new StringBuilder();
        t.append("READ_EXTERNAL_STORAGE: ").append(granted("android.permission.READ_EXTERNAL_STORAGE")).append('\n');
        t.append("WRITE_EXTERNAL_STORAGE: ").append(granted("android.permission.WRITE_EXTERNAL_STORAGE")).append('\n');
        if (Build.VERSION.SDK_INT >= 30) {
            try { t.append("all files access: ").append(Environment.isExternalStorageManager()).append('\n'); } catch (Throwable ignored) { }
        }
        File[] places = {context.getFilesDir(), context.getCacheDir(), context.getExternalFilesDir(null), context.getObbDir(), Environment.getExternalStorageDirectory()};
        String[] names = {"internal files", "cache", "external files (Android/data)", "expansion files (Android/obb)", "shared storage root"};
        for (int i = 0; i < places.length; i++) {
            File place = places[i];
            t.append('\n').append(names[i]).append(": ");
            if (place == null) { t.append("none\n"); continue; }
            t.append(place.getPath()).append('\n');
            t.append("  exists=").append(place.exists()).append(" read=").append(place.canRead()).append(" write=").append(place.canWrite())
                    .append(" free=").append(place.getUsableSpace() / (1024 * 1024)).append(" MB\n");
            t.append("  write test: ").append(writeTest(place)).append('\n');
            String[] children = place.list();
            if (children != null) {
                Arrays.sort(children);
                t.append("  holds ").append(children.length).append(" entries");
                int shown = 0;
                for (String child : children) {
                    if (shown++ >= 25) { t.append(" ..."); break; }
                    t.append(shown == 1 ? ": " : ", ").append(child);
                }
                t.append('\n');
            }
            // The expansion files as the game itself sees them (its own rights, not GamePort's): a folder it cannot open or a file it cannot read is a game that starts without them.
            if (i == 3) appendFiles(t, place, "  ", 0);
        }
        return t.toString();
    }

    /**
     * Where the game keeps files that look like saves, in its private data and in the shared storage, whatever the rules of Steam say: every file under both folders of the game whose
     * path says "save" or ends in ".sav", with its size and date, at most 200 lines. Written beside the other files of GamePort (`saves_where.txt`) so that a game whose rule names a place
     * it does not write to can be told apart from one that writes nothing.
     */
    static String savesWhere(android.content.Context context) {
        StringBuilder t = new StringBuilder();
        File dataDir = context.getDataDir();
        File external = context.getExternalFilesDir(null);
        t.append("written ").append(new java.util.Date()).append('\n');
        t.append("private: ").append(dataDir).append('\n');
        int[] counter = {0, 0};
        collectSaves(t, dataDir, "", counter);
        if (external != null) {
            t.append("shared: ").append(external).append('\n');
            collectSaves(t, external, "", counter);
        }
        if (counter[0] == 0) t.append("(no file that looks like a save)\n");
        return t.toString();
    }

    private static void collectSaves(StringBuilder t, File folder, String path, int[] counter) {
        File[] files = folder.listFiles();
        // counter[0] counts the lines written, counter[1] the files looked at: a big folder is not walked whole.
        if (files == null || counter[0] >= 200 || counter[1] >= 20_000) return;
        Arrays.sort(files);
        for (File file : files) {
            if (counter[1]++ >= 20_000) return;
            String rel = path.isEmpty() ? file.getName() : path + "/" + file.getName();
            if (path.isEmpty() && (file.getName().equals("cache") || file.getName().equals("code_cache"))) continue;
            // Valve's own client names folders after the account.
            if (rel.equals("no_backup/steam-client")) continue;
            if (file.isDirectory()) {
                collectSaves(t, file, rel, counter);
            } else {
                String lower = rel.toLowerCase(java.util.Locale.ROOT);
                if (lower.contains("save") || lower.endsWith(".sav")) {
                    if (counter[0]++ >= 200) return;
                    t.append("  ").append(rel).append("  ").append(file.length()).append(" bytes  ").append(new java.util.Date(file.lastModified())).append('\n');
                }
            }
        }
    }

    /** Each file under [folder] with its size and whether the game can read it, and each subfolder with its own entries (two levels). */
    private static void appendFiles(StringBuilder t, File folder, String indent, int depth) {
        File[] files = folder.listFiles();
        if (files == null) {
            t.append(indent).append("(the game cannot list this folder)\n");
            return;
        }
        Arrays.sort(files);
        int shown = 0;
        for (File file : files) {
            if (shown++ >= 30) { t.append(indent).append("...\n"); break; }
            if (file.isDirectory()) {
                t.append(indent).append(file.getName()).append("/  read=").append(file.canRead()).append(" write=").append(file.canWrite()).append('\n');
                if (depth < 1) appendFiles(t, file, indent + "  ", depth + 1);
            } else {
                t.append(indent).append(file.getName()).append("  ").append(file.length()).append(" bytes  read=").append(file.canRead()).append('\n');
            }
        }
    }

    private static String writeTest(File folder) {
        if (!folder.exists()) return "the folder does not exist";
        File file = null;
        try {
            file = File.createTempFile("gpprobe", ".tmp", folder);
            FileOutputStream out = new FileOutputStream(file);
            out.write(new byte[1024]);
            out.close();
            FileInputStream in = new FileInputStream(file);
            int n = in.read(new byte[1024]);
            in.close();
            return n == 1024 ? "written and read back" : "read back " + n + " bytes";
        } catch (Throwable t) {
            return "failed (" + t.getClass().getSimpleName() + ": " + t.getMessage() + ")";
        } finally {
            if (file != null) file.delete();
        }
    }

    /** The state of the network as the system sees it, and whether the servers online games use can be reached (name resolution and a connection to port 443 only). */
    private void network() {
        StringBuilder t = new StringBuilder();
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            Network active = cm == null ? null : cm.getActiveNetwork();
            NetworkCapabilities caps = active == null ? null : cm.getNetworkCapabilities(active);
            LinkProperties link = active == null ? null : cm.getLinkProperties(active);
            if (caps == null) {
                t.append("no active network\n");
            } else {
                t.append("wifi=").append(caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)).append(" cellular=").append(caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR))
                        .append(" ethernet=").append(caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)).append(" vpn=").append(caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)).append('\n');
                t.append("internet=").append(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)).append(" validated=").append(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
                        .append(" metered=").append(!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
                        .append(" captive portal=").append(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)).append('\n');
            }
            if (link != null) {
                t.append("dns servers=").append(link.getDnsServers().size());
                if (Build.VERSION.SDK_INT >= 28) t.append(" private dns active=").append(link.isPrivateDnsActive()).append(" named=").append(link.getPrivateDnsServerName() != null);
                t.append(" proxy=").append(link.getHttpProxy() != null).append('\n');
            }
        } catch (Throwable e) {
            t.append("the network state cannot be read (").append(e.getClass().getSimpleName()).append(")\n");
        }
        sink.putDiagnostic("network-state", t.toString());
        StringBuilder reach = new StringBuilder();
        for (String host : HOSTS) {
            long begin = System.currentTimeMillis();
            String address;
            try {
                InetAddress[] all = InetAddress.getAllByName(host);
                address = all.length + " address(es) in " + (System.currentTimeMillis() - begin) + " ms";
                long connect = System.currentTimeMillis();
                Socket socket = new Socket();
                try {
                    socket.connect(new InetSocketAddress(all[0], 443), 5_000);
                    address += ", connected in " + (System.currentTimeMillis() - connect) + " ms";
                } finally {
                    try { socket.close(); } catch (Throwable ignored) { }
                }
            } catch (Throwable e) {
                address = "failed after " + (System.currentTimeMillis() - begin) + " ms (" + e.getClass().getSimpleName() + ": " + e.getMessage() + ")";
            }
            reach.append(host).append(": ").append(address).append('\n');
            sink.putDiagnostic("reach", reach.toString());
        }
    }

    /** What the main thread and the others were doing, as Java sees them, at a few moments: a game that does not answer shows where its screen thread waits. */
    private void stacks() {
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < STACK_MOMENTS_MS.length; i++) {
            try {
                if (i > 0) Thread.sleep(STACK_MOMENTS_MS[i] - STACK_MOMENTS_MS[i - 1]);
            } catch (InterruptedException e) {
                return;
            }
            all.append("--- after ").append(since().trim()).append('\n');
            Thread main = Looper.getMainLooper().getThread();
            all.append("main thread (").append(main.getState()).append("):\n");
            appendFrames(all, main.getStackTrace(), 14);
            for (Map.Entry<Thread, StackTraceElement[]> entry : Thread.getAllStackTraces().entrySet()) {
                Thread thread = entry.getKey();
                if (thread == main || thread.getName().startsWith("gameport-")) continue;
                all.append(thread.getName()).append(" (").append(thread.getState()).append("):\n");
                appendFrames(all, entry.getValue(), 6);
            }
            sink.putDiagnostic("stacks", all.toString());
        }
    }

    /**
     * Every thread of the game at the moment the process begins to end (called from the shutdown hook), the one that asked for the end first: a game that quits by itself, before the first
     * moments above, still says who made it quit.
     */
    static String atExit() {
        java.util.List<String> names = new java.util.ArrayList<>();
        java.util.List<String> states = new java.util.ArrayList<>();
        java.util.List<StackTraceElement[]> stacks = new java.util.ArrayList<>();
        for (Map.Entry<Thread, StackTraceElement[]> entry : Thread.getAllStackTraces().entrySet()) {
            Thread thread = entry.getKey();
            if (thread.getName().equals("gameport-closed")) continue;
            names.add(thread.getName());
            states.add(thread.getState().toString());
            stacks.add(entry.getValue());
        }
        return ExitStacks.format(names, states, stacks, 30);
    }

    private static void appendFrames(StringBuilder out, StackTraceElement[] frames, int limit) {
        for (int i = 0; i < frames.length && i < limit; i++) out.append("    ").append(frames[i]).append('\n');
        if (frames.length == 0) out.append("    (no Java frame)\n");
    }
}
