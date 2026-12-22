package app.gameport.hook;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Base64;
import java.util.List;
import org.junit.Test;

public class OriginalSignatureTest {
    @Test
    public void answersOnlyForTheOwnPackageAndWhenSigningFlagsAreAsked() {
        assertTrue(OriginalSignature.answersFor("x.y.z", "x.y.z", OriginalSignature.FLAG_GET_SIGNATURES));
        assertTrue(OriginalSignature.answersFor("x.y.z", "x.y.z", OriginalSignature.FLAG_GET_SIGNING_CERTIFICATES));
        assertTrue(OriginalSignature.answersFor("x.y.z", "x.y.z", OriginalSignature.FLAG_GET_SIGNATURES | 0x00001000L));
        assertFalse(OriginalSignature.answersFor("x.y.z", "x.y.z", 0L));
        assertFalse(OriginalSignature.answersFor("x.y.z", "x.y.z", 0x00000080L));
        assertFalse(OriginalSignature.answersFor("other.pkg", "x.y.z", OriginalSignature.FLAG_GET_SIGNATURES));
        assertFalse(OriginalSignature.answersFor(null, "x.y.z", OriginalSignature.FLAG_GET_SIGNATURES));
        assertFalse(OriginalSignature.answersFor("x.y.z", null, OriginalSignature.FLAG_GET_SIGNATURES));
    }

    @Test
    public void decodesEveryItemAndSkipsBadOnes() {
        byte[] cert = new byte[]{1, 2, 3, 4};
        String good = Base64.getEncoder().encodeToString(cert);
        List<byte[]> decoded = OriginalSignature.decode(new String[]{good, "!!!not-base64!!!", "", null, good});
        assertEquals(2, decoded.size());
        assertArrayEquals(cert, decoded.get(0));
        assertArrayEquals(cert, decoded.get(1));
    }

    @Test
    public void emptyOrNullInputReturnsEmpty() {
        assertTrue(OriginalSignature.decode(null).isEmpty());
        assertTrue(OriginalSignature.decode(new String[0]).isEmpty());
    }

    @Test
    public void constantsAreTheAndroidValues() {
        assertEquals(0x00000040, OriginalSignature.FLAG_GET_SIGNATURES);
        assertEquals(0x08000000, OriginalSignature.FLAG_GET_SIGNING_CERTIFICATES);
        assertEquals("originalSigningCerts", OriginalSignature.BUNDLE_KEY);
        assertEquals("originalSigningInfoBytes", OriginalSignature.BUNDLE_KEY_SIGNING_INFO);
    }
}
