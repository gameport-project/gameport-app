package app.gameport.hook;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.concurrent.Executors;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class GameCallsTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private HttpServer server;
    private File dir;
    private Thread listener;
    private String site;

    @Before public void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        // Says what it was asked: method, address, headers of interest, content.
        page("/echo", new HttpHandler() {
            @Override public void handle(HttpExchange e) throws IOException {
                e.getResponseHeaders().add("X-Two", "one");
                e.getResponseHeaders().add("X-Two", "two");
                e.getResponseHeaders().add("Set-Cookie", "seen=1; Path=/");
                reply(e, 200, e.getRequestMethod() + " " + e.getRequestURI() + " key=" + e.getRequestHeaders().getFirst("Authorization") + " agent=" + e.getRequestHeaders().getFirst("User-Agent")
                    + " type=" + e.getRequestHeaders().getFirst("Content-Type") + " cookie=" + e.getRequestHeaders().getFirst("Cookie") + " body=" + text(e.getRequestBody()));
            }
        });
        page("/missing", new HttpHandler() {
            @Override public void handle(HttpExchange e) throws IOException {
                reply(e, 404, "nothing here");
            }
        });
        page("/moved", new HttpHandler() {
            @Override public void handle(HttpExchange e) throws IOException {
                e.getResponseHeaders().add("Location", "/echo?moved");
                reply(e, 302, "");
            }
        });
        page("/loop", new HttpHandler() {
            @Override public void handle(HttpExchange e) throws IOException {
                e.getResponseHeaders().add("Location", "/loop");
                reply(e, 302, "");
            }
        });
        page("/file", new HttpHandler() {
            @Override public void handle(HttpExchange e) throws IOException {
                e.getResponseHeaders().add("Location", "file:///etc/hosts");
                reply(e, 302, "");
            }
        });
        page("/slow", new HttpHandler() {
            @Override public void handle(HttpExchange e) throws IOException {
                e.sendResponseHeaders(200, 0);
                try {
                    for (int i = 0; i < 100; i++) {
                        e.getResponseBody().write(new byte[1000]);
                        e.getResponseBody().flush();
                        Thread.sleep(50);
                    }
                } catch (InterruptedException | IOException ignored) {
                    // The other side left.
                }
                e.close();
            }
        });
        server.start();
        site = "http://127.0.0.1:" + server.getAddress().getPort();

        dir = new File(folder.getRoot(), "calls");
        final GameCalls calls = new GameCalls(dir, Collections.<String, GameCalls.Kind>singletonMap("http", new WebCall()));
        dir.mkdirs();
        new File(dir, "7-1.data").createNewFile();
        assertTrue(calls.open(42));
        listener = new Thread(new Runnable() {
            @Override public void run() {
                calls.listen();
            }
        });
        listener.setDaemon(true);
        listener.start();
    }

    @After public void stop() {
        listener.interrupt();
        server.stop(0);
    }

    private interface Check {
        boolean ok();
    }

    private void page(String path, HttpHandler handler) {
        server.createContext(path, handler);
    }

    private static void reply(HttpExchange e, int status, String text) throws IOException {
        byte[] content = text.getBytes(StandardCharsets.UTF_8);
        e.sendResponseHeaders(status, content.length == 0 ? -1 : content.length);
        if (content.length > 0) e.getResponseBody().write(content);
        e.close();
    }

    private static String text(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int c; (c = in.read()) >= 0; ) out.write(c);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void until(Check check) throws Exception {
        for (int i = 0; i < 1000; i++) {
            if (check.ok()) return;
            Thread.sleep(10);
        }
        throw new AssertionError("nothing came");
    }

    private void ask(String id, CallFields fields, String body) throws Exception {
        if (body != null) {
            Files.write(new File(dir, id + ".body").toPath(), body.getBytes(StandardCharsets.UTF_8));
            fields.add("body", body.length());
        }
        File aside = new File(dir, id + ".tmp");
        Files.write(aside.toPath(), fields.bytes());
        assertTrue(aside.renameTo(new File(dir, id + ".request")));
    }

    private CallFields read(String name) throws Exception {
        return CallFields.parse(Files.readAllBytes(new File(dir, name).toPath()));
    }

    private CallFields end(final String id) throws Exception {
        until(new Check() {
            @Override public boolean ok() {
                return new File(dir, id + ".done").exists();
            }
        });
        return read(id + ".done");
    }

    private String content(String id) throws Exception {
        return new String(Files.readAllBytes(new File(dir, id + ".data").toPath()), StandardCharsets.UTF_8);
    }

    private CallFields web(String method, String path) {
        return new CallFields().add("kind", "http").add("method", method).add("url", site + path).add("activity", 5).add("total", 0).add("agent", "Steam test");
    }

    @Test public void fieldsHoldAnything() {
        CallFields fields = new CallFields().add("a", "x\ty\nz").add("a", "é").add("empty", "");
        CallFields same = CallFields.parse(fields.bytes());
        assertEquals(fields.every("a"), same.every("a"));
        assertEquals("", same.get("empty"));
        assertNull(same.get("none"));
        assertEquals(3, CallFields.parse("no tab\nodd\t123\nbad\tzz\nn\t33".getBytes()).number("n", 0));
        assertArrayEquals("a\t41\n".getBytes(), new CallFields().add("a", "A").bytes());
    }

    @Test public void clearsWhatAnEarlierRunLeftAndSaysWhoListens() throws Exception {
        assertFalse(new File(dir, "7-1.data").exists());
        assertEquals("42", new String(Files.readAllBytes(new File(dir, "hook.ready").toPath())));
    }

    @Test public void sendsWhatTheGameGives() throws Exception {
        ask("1", web("POST", "/echo?a=1").add("type", "text/plain").add("header", "Authorization\nsecret"), "hello");
        assertEquals("ok", end("1").get("result"));
        assertEquals("POST /echo?a=1 key=secret agent=Steam test type=text/plain cookie=null body=hello", content("1"));
        CallFields head = read("1.head");
        assertEquals(200, head.number("status", 0));
        assertEquals(content("1").length(), head.number("length", -1));
        int two = 0;
        for (String header : head.every("header")) if (header.toLowerCase().startsWith("x-two\n")) two++;
        assertEquals(2, two);
        assertFalse(new File(dir, "1.request").exists());
        assertFalse(new File(dir, "1.body").exists());
    }

    @Test public void anErrorPageIsAnAnswer() throws Exception {
        ask("1", web("GET", "/missing"), null);
        assertEquals("ok", end("1").get("result"));
        assertEquals(404, read("1.head").number("status", 0));
        assertEquals("nothing here", content("1"));
    }

    @Test public void followsAMoveAndReadsTheNewPage() throws Exception {
        ask("1", web("POST", "/moved"), "x");
        assertEquals("ok", end("1").get("result"));
        assertTrue(content("1"), content("1").startsWith("GET /echo?moved"));
        ask("2", web("GET", "/loop"), null);
        assertEquals("failed", end("2").get("result"));
    }

    @Test public void readsOnlyTheWeb() throws Exception {
        ask("1", web("GET", "/file"), null);
        assertEquals("failed", end("1").get("result"));
        ask("2", new CallFields().add("kind", "http").add("method", "GET").add("url", "file:///etc/hosts").add("agent", "x"), null);
        assertEquals("failed", end("2").get("result"));
        assertFalse(new File(dir, "2.data").exists());
        ask("3", new CallFields().add("kind", "other"), null);
        assertEquals("failed", end("3").get("result"));
    }

    @Test public void aSiteThatIsNotThereFails() throws Exception {
        ask("1", new CallFields().add("kind", "http").add("method", "GET").add("url", "http://127.0.0.1:1/").add("agent", "x"), null);
        assertEquals("failed", end("1").get("result"));
        assertFalse(new File(dir, "1.head").exists());
    }

    @Test public void cookiesAreKeptWhenTheGameWantsThem() throws Exception {
        ask("1", web("GET", "/echo").add("cookies", 5).add("keep", 1).add("cookie", "127.0.0.1\n/\nmine=2"), null);
        end("1");
        assertTrue(content("1"), content("1").contains("cookie=mine=2 "));
        ask("2", web("GET", "/echo").add("cookies", 5).add("keep", 1).add("cookie", "127.0.0.1\n/\nmine=2"), null);
        end("2");
        assertTrue(content("2"), content("2").contains("mine=2") && content("2").contains("seen=1"));
        ask("3", web("GET", "/echo").add("cookies", 6).add("keep", 0), null);
        end("3");
        ask("4", web("GET", "/echo").add("cookies", 6).add("keep", 0), null);
        end("4");
        assertTrue(content("4"), content("4").contains("cookie=null"));
        assertEquals("https://a.example/x", WebCall.cookiePage(".a.example", "x").toString());
    }

    @Test public void theTimeTheGameGivesIsKept() throws Exception {
        long begun = System.nanoTime();
        ask("1", web("GET", "/slow").add("total", 1), null);
        CallFields asked = new CallFields().add("kind", "http").add("method", "GET").add("url", site + "/slow").add("activity", 5).add("total", 400).add("agent", "x");
        ask("2", asked, null);
        assertEquals("timeout", end("2").get("result"));
        assertTrue(System.nanoTime() - begun < 3_000_000_000L);
    }

    @Test public void aLongAnswerComesInPiecesAndCanBeLetGo() throws Exception {
        ask("1", web("GET", "/slow"), null);
        until(new Check() {
            @Override public boolean ok() {
                return new File(dir, "1.head").exists() && new File(dir, "1.data").length() > 2000;
            }
        });
        assertFalse(new File(dir, "1.done").exists());
        assertTrue(new File(dir, "1.cancel").createNewFile());
        until(new Check() {
            @Override public boolean ok() {
                return dir.list().length == 1;
            }
        });
        Thread.sleep(200);
        assertArrayEquals(new String[] {"hook.ready"}, dir.list());
    }
}
