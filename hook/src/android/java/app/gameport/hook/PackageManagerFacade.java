package app.gameport.hook;

import android.content.pm.PackageInfo;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Build;
import android.os.Parcel;
import android.util.Log;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;

/**
 * Gives back a game its own signing certificate as it was before GamePort re-signed it (see {@link OriginalSignature}). The system's IPackageManager inside this process
 * is wrapped by a dynamic Proxy: every call is forwarded as it is, except a call of {@code getPackageInfo} for this process's own package when the signing flags are
 * asked. In that case, the real answer is taken, and its {@code signatures} and {@code signingInfo} are replaced by the ones kept at install time.
 *
 * <p>The modern {@code signingInfo} field is rebuilt from the Parcel bytes the install serialised through SigningInfo's own Parcelable writer, read back with
 * {@link SigningInfo#CREATOR}: this uses only public API, so it works on API 33+ where the hidden {@code mSigningDetails} field is blocked. Reflection is tried only as
 * a fallback for older Androids (or for an install that did not keep the Parcel bytes).
 */
public final class PackageManagerFacade {
    private static final String TAG = "GPHook";
    /** Set once the Proxy is in place for this process, so a second call does nothing. */
    private static volatile boolean installed = false;

    private PackageManagerFacade() {}

    /**
     * Installs the Proxy with the game's own package name, the original certificates (bytes) and, optionally, the Parcel bytes the install serialised from the original
     * SigningInfo. Returns true when it is in place.
     */
    public static synchronized boolean install(String ownPackage, List<byte[]> originalCerts, byte[] signingInfoBytes) {
        if (installed) return true;
        if (ownPackage == null || ownPackage.isEmpty() || originalCerts == null || originalCerts.isEmpty()) return false;
        try {
            final Signature[] originalSignatures = new Signature[originalCerts.size()];
            for (int i = 0; i < originalCerts.size(); i++) originalSignatures[i] = new Signature(originalCerts.get(i));
            final Class<?> activityThread = Class.forName("android.app.ActivityThread");
            final Field sPackageManager = activityThread.getDeclaredField("sPackageManager");
            sPackageManager.setAccessible(true);
            final Object real = sPackageManager.get(null);
            if (real == null) {
                Log.w(TAG, "signature: ActivityThread.sPackageManager is not set yet, nothing to wrap");
                return false;
            }
            final Class<?> iPackageManager = Class.forName("android.content.pm.IPackageManager");
            final Object proxy = Proxy.newProxyInstance(iPackageManager.getClassLoader(), new Class<?>[]{iPackageManager}, new Handler(real, ownPackage, originalSignatures, signingInfoBytes));
            sPackageManager.set(null, proxy);
            installed = true;
            Log.i(TAG, "signature: the game's package manager now returns the original certificate (" + originalSignatures.length + (signingInfoBytes != null ? ", signingInfo " + signingInfoBytes.length + " B" : "") + ")");
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "signature: could not wrap the package manager; the re-signed one stays in use", t);
            return false;
        }
    }

    /** True when the Proxy is in place in this process. For tests only. */
    static boolean isInstalled() { return installed; }

    /** For tests only: puts the flag back so another install can run (does not touch ActivityThread). */
    static void resetForTests() { installed = false; }

    /** Forwards every call to the real IPackageManager, and rewrites the signing fields on the right getPackageInfo answers. */
    private static final class Handler implements InvocationHandler {
        private final Object real;
        private final String ownPackage;
        private final Signature[] originalSignatures;
        private final byte[] signingInfoBytes;

        Handler(Object real, String ownPackage, Signature[] originalSignatures, byte[] signingInfoBytes) {
            this.real = real;
            this.ownPackage = ownPackage;
            this.originalSignatures = originalSignatures;
            this.signingInfoBytes = signingInfoBytes;
        }

        @Override
        public Object invoke(Object ignored, Method method, Object[] args) throws Throwable {
            final Object answer;
            try {
                answer = args == null ? method.invoke(real) : method.invoke(real, args);
            } catch (java.lang.reflect.InvocationTargetException wrapped) {
                throw wrapped.getCause() == null ? wrapped : wrapped.getCause();
            }
            if (answer instanceof PackageInfo && args != null && args.length >= 2 && isGetPackageInfo(method.getName())) {
                final String asked = askedPackage(args[0]);
                if (asked != null) {
                    final long flags = readFlags(args[1]);
                    if (OriginalSignature.answersFor(asked, ownPackage, flags)) rewrite((PackageInfo) answer);
                }
            }
            return answer;
        }

        /** Whether the method is one of IPackageManager's getPackageInfo overloads (some Android versions carry a versioned twin). */
        private static boolean isGetPackageInfo(String name) {
            return "getPackageInfo".equals(name) || "getPackageInfoVersioned".equals(name);
        }

        /** The first argument is a String on most Androids, a VersionedPackage on the versioned twin: the inner package name is read in both cases. */
        private static String askedPackage(Object value) {
            if (value instanceof String) return (String) value;
            if (value == null) return null;
            try {
                final Method getPackageName = value.getClass().getMethod("getPackageName");
                final Object out = getPackageName.invoke(value);
                return out instanceof String ? (String) out : null;
            } catch (Throwable t) {
                return null;
            }
        }

        /** The flags argument may be int or long depending on the Android version; anything else is 0. */
        private static long readFlags(Object value) {
            if (value instanceof Long) return (Long) value;
            if (value instanceof Integer) return ((Integer) value).longValue();
            return 0L;
        }

        private void rewrite(PackageInfo info) {
            try {
                info.signatures = cloneSignatures();
            } catch (Throwable t) {
                Log.w(TAG, "signature: could not set the original signatures on the package info", t);
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    final SigningInfo rebuilt = buildSigningInfo();
                    if (rebuilt != null) info.signingInfo = rebuilt;
                } catch (Throwable t) {
                    Log.w(TAG, "signature: could not set the original signingInfo on the package info", t);
                }
            }
        }

        private Signature[] cloneSignatures() {
            final Signature[] copy = new Signature[originalSignatures.length];
            System.arraycopy(originalSignatures, 0, copy, 0, originalSignatures.length);
            return copy;
        }

        /**
         * Builds the original {@link SigningInfo}. The Parcel bytes left by the install are tried first through {@link SigningInfo#CREATOR} (public API, no hidden field);
         * only when that fails, or when the install kept no Parcel bytes, reflection on the hidden {@code mSigningDetails} field is used — that path is blocked on Android
         * 13+ for non-system apps, but works on older ones.
         */
        private SigningInfo buildSigningInfo() throws Throwable {
            if (signingInfoBytes != null && signingInfoBytes.length > 0) {
                final SigningInfo fromParcel = parcelSigningInfo();
                if (fromParcel != null) return fromParcel;
            }
            try {
                return modernSigningInfo();
            } catch (Throwable modern) {
                return legacySigningInfo();
            }
        }

        /**
         * Reads a SigningInfo back from the Parcel bytes the install serialised, through SigningInfo.CREATOR. The marshal format of SigningDetails has moved between Android
         * versions; after a system update, bytes written by an older Android may decode to an object that looks right but does not hold the expected certificates. The read
         * SigningInfo's own signers are compared to the certificates captured in parallel: a mismatch falls back to the reflection path. Null when the bytes cannot be read.
         */
        private SigningInfo parcelSigningInfo() {
            Parcel parcel = Parcel.obtain();
            try {
                parcel.unmarshall(signingInfoBytes, 0, signingInfoBytes.length);
                parcel.setDataPosition(0);
                final SigningInfo read = SigningInfo.CREATOR.createFromParcel(parcel);
                if (!signersMatch(read)) {
                    Log.w(TAG, "signature: the SigningInfo read from the Parcel bytes does not hold the expected signers; falling back");
                    return null;
                }
                return read;
            } catch (Throwable t) {
                Log.w(TAG, "signature: could not read the SigningInfo back from the Parcel bytes", t);
                return null;
            } finally {
                parcel.recycle();
            }
        }

        /** Whether the SigningInfo's own apk signers are the ones kept at install time: a system update may have changed the marshal format and read an object that is wrong. */
        private boolean signersMatch(SigningInfo info) {
            try {
                final Signature[] signers = info.getApkContentsSigners();
                if (signers == null || signers.length != originalSignatures.length) return false;
                for (int i = 0; i < signers.length; i++) {
                    if (signers[i] == null || !signers[i].equals(originalSignatures[i])) return false;
                }
                return true;
            } catch (Throwable t) {
                return false;
            }
        }

        private SigningInfo modernSigningInfo() throws Throwable {
            Class.forName("android.content.pm.SigningDetails");
            final Class<?> builder = Class.forName("android.content.pm.SigningDetails$Builder");
            final Object instance = builder.getConstructor().newInstance();
            builder.getMethod("setSignatures", Signature[].class).invoke(instance, (Object) cloneSignatures());
            builder.getMethod("setSignatureSchemeVersion", int.class).invoke(instance, 3);
            final Object details = builder.getMethod("build").invoke(instance);
            final SigningInfo info = new SigningInfo();
            final Field field = SigningInfo.class.getDeclaredField("mSigningDetails");
            field.setAccessible(true);
            field.set(info, details);
            return info;
        }

        /** The same thing for API 28 to 32, where SigningDetails lives inside PackageParser. */
        private SigningInfo legacySigningInfo() throws Throwable {
            final Class<?> signingDetails = Class.forName("android.content.pm.PackageParser$SigningDetails");
            final java.lang.reflect.Constructor<?> ctor = signingDetails.getConstructor(Signature[].class, int.class);
            final Object details = ctor.newInstance(cloneSignatures(), 3);
            final SigningInfo info = new SigningInfo();
            final Field field = SigningInfo.class.getDeclaredField("mSigningDetails");
            field.setAccessible(true);
            field.set(info, details);
            return info;
        }
    }
}
