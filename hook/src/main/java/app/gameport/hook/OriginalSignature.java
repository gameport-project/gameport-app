package app.gameport.hook;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The signing certificate of a game as it was before GamePort re-signed it. Some games read their own signature at start (through PackageManager.getPackageInfo of their own
 * package, with GET_SIGNATURES or GET_SIGNING_CERTIFICATES) and compare it to a value they expect: a re-signed APK looks different and they stop with a "fingerprint" error.
 * GamePort keeps the original certificate at install time and the hook gives it back on these two calls only, for the game's own package: everything else sees the real
 * signature. Pure logic here (decide and decode); the proxy that answers the game is in android/java (PackageManagerFacade).
 */
public final class OriginalSignature {
    /** The flag asked by the deprecated GET_SIGNATURES path (value from Android's PackageManager). */
    public static final int FLAG_GET_SIGNATURES = 0x00000040;
    /** The flag asked by the new GET_SIGNING_CERTIFICATES path, added in API 28. */
    public static final int FLAG_GET_SIGNING_CERTIFICATES = 0x08000000;

    /** The name of the entry in the hook's config bundle: a String[] of Base64 strings (no wrap), one per signing certificate, kept in the order the install read them. */
    public static final String BUNDLE_KEY = "originalSigningCerts";

    /**
     * The name of the bundle entry for the Base64 of the SigningInfo's Parcel bytes: the hook rebuilds a SigningInfo through its own Parcelable reader
     * (SigningInfo.CREATOR), so the modern `signingInfo` field of PackageInfo can be set without touching the hidden `mSigningDetails` field.
     */
    public static final String BUNDLE_KEY_SIGNING_INFO = "originalSigningInfoBytes";

    private OriginalSignature() {}

    /**
     * True when the call should answer with the original certificate: the package asked is the game's own, and the flags ask for the signing information. Any other call
     * (another package, or flags that do not ask for signatures) is let through as it is.
     */
    public static boolean answersFor(String askedPackage, String ownPackage, long flags) {
        if (askedPackage == null || ownPackage == null || !askedPackage.equals(ownPackage)) return false;
        return (flags & (long) FLAG_GET_SIGNATURES) != 0L || (flags & (long) FLAG_GET_SIGNING_CERTIFICATES) != 0L;
    }

    /** Decodes Base64 strings (no wrap) into raw certificate bytes. An entry that cannot be decoded is left out and does not stop the others. */
    public static List<byte[]> decode(String[] encoded) {
        if (encoded == null || encoded.length == 0) return Collections.emptyList();
        List<byte[]> out = new ArrayList<>(encoded.length);
        for (String item : encoded) {
            if (item == null || item.isEmpty()) continue;
            try {
                out.add(java.util.Base64.getDecoder().decode(item));
            } catch (IllegalArgumentException ignored) {
                // A bad entry does not stop the others.
            }
        }
        return out;
    }
}
