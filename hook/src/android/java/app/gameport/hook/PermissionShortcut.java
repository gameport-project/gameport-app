package app.gameport.hook;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * A request for permissions whose answer is already known (see [KnownPermissions]) is answered here, without the system's permission screen.
 *
 * That screen is opened even when it has nothing to ask (a permission already granted, or one the game does not declare, which the system refuses at once),
 * and it takes the focus away from the game and gives it back a moment later. A game built on GameActivity (Unity 6) makes the system's main thread wait,
 * at each pause and resume, until its own engine thread has taken note: while the engine thread loads the game in one long step, the focus that came back
 * waits more than five seconds and the system closes the game as not responding (Forefront on a Pico asks for eye tracking, which it does not declare,
 * from its engine thread during its start).
 *
 * The answer is handed back the way an [Instrumentation.ActivityMonitor] does it: as the result of the start, which the activity gives to the system's own
 * delivery (the same pause, answer and resume as after the screen, without a window and without a change of focus). Anything else goes to the system unchanged.
 */
final class PermissionShortcut {
    private static final String TAG = "GamePortHook";
    // The values of Activity.REQUEST_PERMISSIONS_WHO_PREFIX and PackageManager.EXTRA_REQUEST_PERMISSIONS_NAMES / _RESULTS, hidden from apps.
    private static final String WHO_PREFIX = "@android:requestPermissions:";
    private static final String NAMES = "android.content.pm.extra.REQUEST_PERMISSIONS_NAMES";
    private static final String RESULTS = "android.content.pm.extra.REQUEST_PERMISSIONS_RESULTS";
    // How long the main thread waits, at most, for a request made from another thread to be fully registered by the activity.
    private static final long CALLER_WAIT_MS = 500;

    private static volatile boolean stackTold;

    private PermissionShortcut() {}

    /** The answer to give instead of starting the system's screen, or null to let the request go to the system. Never throws. */
    static Instrumentation.ActivityResult answer(Context who, String target, Intent intent) {
        try {
            if (!(who instanceof Activity) || target == null || !target.startsWith(WHO_PREFIX) || intent == null) return null;
            final Activity activity = (Activity) who;
            String[] asked = intent.getStringArrayExtra(NAMES);
            final Set<String> declared = declared(activity);
            if (declared == null) return null;
            int[] results = KnownPermissions.answers(asked, new KnownPermissions.State() {
                @Override public boolean declared(String permission) { return declared.contains(permission); }
                @Override public boolean granted(String permission) { return activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED; }
            });
            if (results == null) return null;
            boolean onMain = Looper.myLooper() == Looper.getMainLooper();
            Log.i(TAG, "permissions " + Arrays.toString(asked) + " answered " + Arrays.toString(results) + " without the system screen (thread: "
                + Thread.currentThread().getName() + ")");
            if (!stackTold) {
                stackTold = true;
                Log.i(TAG, "the request came from", new Throwable("permission request"));
            }
            // The activity marks the request as under way only once this start returned, and the answer clears the mark: from another thread, the main
            // thread is held, before the answer is delivered, until the caller has left the request (the system's own answer always comes after that).
            if (!onMain) holdMainUntilReturned(Thread.currentThread());
            Intent data = new Intent().putExtra(NAMES, asked.clone()).putExtra(RESULTS, results);
            return new Instrumentation.ActivityResult(Activity.RESULT_OK, data);
        } catch (Throwable t) {
            Log.w(TAG, "a permission request goes to the system", t);
            return null;
        }
    }

    /** Posts, ahead of the answer the activity is about to send to the main thread, a wait until [caller] is out of Activity.requestPermissions. */
    private static void holdMainUntilReturned(final Thread caller) {
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                long end = SystemClock.uptimeMillis() + CALLER_WAIT_MS;
                while (SystemClock.uptimeMillis() < end && insideRequest(caller)) SystemClock.sleep(1);
            }
        });
    }

    private static boolean insideRequest(Thread caller) {
        try {
            for (StackTraceElement frame : caller.getStackTrace()) {
                if ("android.app.Activity".equals(frame.getClassName()) && "requestPermissions".equals(frame.getMethodName())) return true;
            }
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    /** The permissions the game's manifest declares, or null when they cannot be read. */
    private static Set<String> declared(Activity activity) {
        try {
            PackageInfo info = activity.getPackageManager().getPackageInfo(activity.getPackageName(), PackageManager.GET_PERMISSIONS);
            Set<String> names = new HashSet<>();
            if (info.requestedPermissions != null) names.addAll(Arrays.asList(info.requestedPermissions));
            return names;
        } catch (Throwable t) {
            return null;
        }
    }
}
