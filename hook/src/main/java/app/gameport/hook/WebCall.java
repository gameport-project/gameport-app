package app.gameport.hook;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URL;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

/**
 * Makes the web requests a game asks of Steam ({@code ISteamHTTP}). The Steam client makes them itself; here they leave from the game, with the internet permission it has. The
 * certificate of a site is always verified.
 */
final class WebCall implements GameCalls.Kind {
    private static final int MAX_REDIRECTS = 10;

    /** The cookies of a container, and how many of the ones the game set are in it. */
    private static final class Jar {
        final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ORIGINAL_SERVER);
        int set;
    }

    private final Map<Long, Jar> jars = new HashMap<>();
    private final ScheduledExecutorService clock = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
        @Override public Thread newThread(Runnable work) {
            Thread thread = new Thread(work, "gameport-call-clock");
            thread.setDaemon(true);
            return thread;
        }
    });

    @Override public CallFields answer(final GameCalls.Question question) throws Exception {
        final CallFields asked = question.fields;
        final Attempt attempt = new Attempt();
        question.onCancel(new Runnable() {
            @Override public void run() {
                attempt.stop();
            }
        });
        long total = asked.number("total", 0);
        ScheduledFuture<?> end = total <= 0 ? null : clock.schedule(new Runnable() {
            @Override public void run() {
                attempt.late = true;
                attempt.stop();
            }
        }, total, TimeUnit.MILLISECONDS);
        try {
            long size = follow(question, attempt);
            return new CallFields().add("result", "ok").add("size", size);
        } catch (IOException | RuntimeException e) {
            boolean late = attempt.late || e instanceof SocketTimeoutException;
            return new CallFields().add("result", late ? "timeout" : "failed").add("why", e.getClass().getSimpleName());
        } finally {
            if (end != null) end.cancel(false);
            attempt.stop();
        }
    }

    /** The connection in use, closed from another thread to stop the work. */
    private static final class Attempt {
        private HttpURLConnection connection;
        private boolean stopped;
        volatile boolean late;

        synchronized void use(HttpURLConnection next) throws IOException {
            if (stopped) throw new IOException("stopped");
            connection = next;
        }

        void stop() {
            HttpURLConnection current;
            synchronized (this) {
                stopped = true;
                current = connection;
            }
            if (current != null) current.disconnect();
        }

        synchronized void check() throws IOException {
            if (stopped) throw new IOException("stopped");
        }
    }

    private long follow(GameCalls.Question question, Attempt attempt) throws IOException {
        CallFields asked = question.fields;
        URL url = web(new URL(asked.get("url")));
        final URL first = url;
        String method = asked.get("method");
        File body = question.body();
        Jar jar = jar(asked);
        boolean keep = asked.number("keep", 0) != 0;
        int wait = (int) Math.min(Integer.MAX_VALUE, (asked.number("activity", 60) > 0 ? asked.number("activity", 60) : 60) * 1000);

        for (int hops = 0; ; hops++) {
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            attempt.use(connection);
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setConnectTimeout(wait);
            connection.setReadTimeout(wait);
            connection.setRequestMethod(method);
            connection.setRequestProperty("User-Agent", asked.get("agent"));
            if (body != null && asked.get("type") != null) connection.setRequestProperty("Content-Type", asked.get("type"));
            for (String header : asked.every("header")) {
                int cut = header.indexOf('\n');
                String name = header.substring(0, cut);
                // The key of the player for one site is not given to another.
                if (!sameSite(first, url) && (name.equalsIgnoreCase("Authorization") || name.equalsIgnoreCase("Cookie"))) continue;
                connection.setRequestProperty(name, header.substring(cut + 1));
            }
            URI uri = jar == null ? null : page(url);
            if (jar != null) {
                List<String> cookies = jar.cookies.get(uri, Collections.<String, List<String>>emptyMap()).get("Cookie");
                if (cookies != null && !cookies.isEmpty()) connection.setRequestProperty("Cookie", join(cookies, "; "));
            }
            if (body != null) {
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(body.length());
                try (InputStream in = new FileInputStream(body); OutputStream out = connection.getOutputStream()) {
                    copy(in, out, attempt);
                }
            }

            int status = connection.getResponseCode();
            if (status < 0) throw new IOException("not an answer");
            if (jar != null && keep) jar.cookies.put(uri, named(connection.getHeaderFields()));

            String next = connection.getHeaderField("Location");
            if (next != null && (status == 301 || status == 302 || status == 303 || status == 307 || status == 308)) {
                if (hops >= MAX_REDIRECTS) throw new IOException("too many redirections");
                // As browsers do: after these the new page is simply read.
                if (status == 303 && !method.equals("HEAD") || (status == 301 || status == 302) && method.equals("POST")) {
                    method = "GET";
                    body = null;
                }
                connection.disconnect();
                url = web(new URL(url, next));
                continue;
            }

            question.head(head(connection, status));
            InputStream in = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            try (OutputStream out = new FileOutputStream(question.data())) {
                if (in == null || method.equals("HEAD")) return 0;
                try (InputStream content = in) {
                    return copy(content, out, attempt);
                }
            }
        }
    }

    /** The same server, not less protected than the first one was. */
    static boolean sameSite(URL first, URL now) {
        boolean lower = first.getProtocol().equalsIgnoreCase("https") && !now.getProtocol().equalsIgnoreCase("https");
        boolean port = first.getPort() == now.getPort() || !first.getProtocol().equalsIgnoreCase(now.getProtocol());
        return !lower && port && first.getHost().equalsIgnoreCase(now.getHost());
    }

    /** The page as cookies know it; an address written loosely, which a server accepts, is put in order. */
    static URI page(URL url) throws IOException {
        try {
            String path = url.getPath().isEmpty() ? "/" : url.getPath();
            return URI.create(url.getProtocol() + "://" + url.getAuthority() + new URI(null, null, path, null).getRawPath().replace("%25", "%"));
        } catch (java.net.URISyntaxException | IllegalArgumentException e) {
            throw new IOException("not an address");
        }
    }

    /** Only pages of the web: another kind of address could read a file of the game. */
    private static URL web(URL url) throws IOException {
        String protocol = url.getProtocol().toLowerCase(Locale.ROOT);
        if (!protocol.equals("http") && !protocol.equals("https")) throw new IOException("not a web address");
        return url;
    }

    private static CallFields head(HttpURLConnection connection, int status) {
        CallFields head = new CallFields().add("status", status).add("length", connection.getContentLengthLong());
        for (Map.Entry<String, List<String>> header : named(connection.getHeaderFields()).entrySet()) {
            for (String value : header.getValue()) head.add("header", header.getKey() + "\n" + value);
        }
        return head;
    }

    /** The headers without the first line of the answer, which has no name, and without the ones Android adds. */
    private static Map<String, List<String>> named(Map<String, List<String>> headers) {
        Map<String, List<String>> out = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Map.Entry<String, List<String>> header : headers.entrySet()) {
            if (header.getKey() != null && !header.getKey().startsWith("X-Android-")) out.put(header.getKey(), header.getValue());
        }
        return out;
    }

    /** The cookies of the container the request uses, with the ones the game set since the last request. */
    private Jar jar(CallFields asked) {
        long id = asked.number("cookies", 0);
        if (id == 0) return null;
        synchronized (jars) {
            Jar jar = jars.get(id);
            if (jar == null) jars.put(id, jar = new Jar());
            List<String> set = asked.every("cookie");
            for (; jar.set < set.size(); jar.set++) {
                String[] parts = set.get(jar.set).split("\n", 3);
                if (parts.length < 3) continue;
                try {
                    jar.cookies.put(cookiePage(parts[0], parts[1]), Collections.singletonMap("Set-Cookie", Collections.singletonList(parts[2])));
                } catch (IOException | RuntimeException e) {
                    // Not a cookie: left out, as the others still count.
                }
            }
            return jar;
        }
    }

    /** The page a cookie is set for: the game gives a site and a page, and the page can be a whole address. */
    static URI cookiePage(String site, String page) {
        if (page.contains("://")) return URI.create(page);
        String host = site.contains("://") ? site.substring(site.indexOf("://") + 3) : site;
        while (host.startsWith(".")) host = host.substring(1);
        if (host.endsWith("/")) host = host.substring(0, host.length() - 1);
        return URI.create("https://" + host + (page.startsWith("/") ? page : "/" + page));
    }

    private static long copy(InputStream in, OutputStream out, Attempt attempt) throws IOException {
        byte[] part = new byte[64 * 1024];
        long size = 0;
        int n;
        while ((n = in.read(part)) > 0) {
            attempt.check();
            out.write(part, 0, n);
            size += n;
        }
        // Closed from another thread, a connection can look like it came to its end.
        attempt.check();
        return size;
    }

    private static String join(List<String> parts, String between) {
        StringBuilder out = new StringBuilder();
        for (String part : parts) out.append(out.length() == 0 ? "" : between).append(part);
        return out.toString();
    }
}
