package app.gameport.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.net.URL;
import org.junit.Test;

public class WebAddressTest {
    @Test public void theKeyOfASiteStaysOnIt() throws Exception {
        URL site = new URL("https://a.example/x");
        assertTrue(WebCall.sameSite(site, new URL("https://A.example/y")));
        assertTrue(WebCall.sameSite(new URL("http://a.example/x"), site));
        assertFalse(WebCall.sameSite(site, new URL("http://a.example/x")));
        assertFalse(WebCall.sameSite(site, new URL("https://b.example/x")));
        assertFalse(WebCall.sameSite(site, new URL("https://a.example:444/x")));
    }

    @Test public void aLooseAddressIsPutInOrder() throws Exception {
        assertEquals("https://a.example/", WebCall.page(new URL("https://a.example")).toString());
        assertEquals("https://a.example/a%7Cb%5B1%5D%20c%20d", WebCall.page(new URL("https://a.example/a|b[1] c%20d?q=|")).toString());
    }
}
