import com.uncivserver.app.UncivHttpServer;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * JVM-only test that boots the real {@link UncivHttpServer} (plus its bundled
 * NanoHTTPD) and exercises it the same way the Unciv client does:
 * isalive negotiation, PUT/GET/DELETE of /files/{name}, error handling and
 * concurrent access.
 *
 * Run via scripts/run_protocol_test.sh
 */
public class ProtocolTest {

    private static int failures = 0;
    private static int checks = 0;

    public static void main(String[] args) throws Exception {
        File storage = new File("build/test-storage");
        deleteRecursively(storage);
        //noinspection ResultOfMethodCallIgnored
        storage.mkdirs();

        final UncivHttpServer server = new UncivHttpServer(0, storage);
        server.start(fi.iki.elonen.NanoHTTPD.SOCKET_READ_TIMEOUT, false);
        final int port = server.getListeningPort();
        if (port <= 0) {
            throw new IllegalStateException("Server did not bind a port");
        }
        System.out.println("Server listening on port " + port);

        try {
            testIsAlive(port);
            testIndex(port);
            testPutGetRoundTrip(port);
            testMissingFile(port);
            testDelete(port);
            testInvalidNames(port);
            testUnknownRoute(port);
            testLargeFile(port);
            testConcurrentClients(port);
        } finally {
            server.stop();
            deleteRecursively(storage);
        }

        System.out.println();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) {
            System.exit(1);
        }
        System.out.println("ALL TESTS PASSED");
    }

    // ------------------------------------------------------------- tests

    private static void testIsAlive(int port) throws Exception {
        Response r = request(port, "GET", "/isalive", null, null);
        check(r.code == 200, "isalive status 200, got " + r.code);
        String body = new String(r.body, "UTF-8");
        check(body.contains("\"authVersion\":0"), "isalive advertises authVersion 0: " + body);
        check(body.contains("\"chatVersion\":0"), "isalive advertises chatVersion 0: " + body);
    }

    private static void testIndex(int port) throws Exception {
        Response r = request(port, "GET", "/", null, null);
        check(r.code == 200, "index status 200, got " + r.code);
        check(new String(r.body, "UTF-8").contains("Unciv"), "index mentions Unciv");
    }

    private static void testPutGetRoundTrip(int port) throws Exception {
        byte[] payload = randomBytes(256 * 1024);
        Response put = request(port, "PUT", "/files/testgame1", null, payload);
        check(put.code == 200, "PUT status 200, got " + put.code);

        Response get = request(port, "GET", "/files/testgame1", null, null);
        check(get.code == 200, "GET status 200, got " + get.code);
        check(java.util.Arrays.equals(payload, get.body),
                "GET returns identical bytes (" + payload.length + " bytes)");

        Response preview = request(port, "PUT", "/files/testgame1_Preview", null, payload);
        check(preview.code == 200, "PUT preview status 200, got " + preview.code);
        Response getPreview = request(port, "GET", "/files/testgame1_Preview", null, null);
        check(java.util.Arrays.equals(payload, getPreview.body), "preview round-trip identical");
    }

    private static void testMissingFile(int port) throws Exception {
        Response r = request(port, "GET", "/files/doesnotexist", null, null);
        check(r.code == 404, "missing file is 404, got " + r.code);
    }

    private static void testDelete(int port) throws Exception {
        Response put = request(port, "PUT", "/files/delete-me", null, new byte[]{1, 2, 3});
        check(put.code == 200, "PUT delete-me 200, got " + put.code);

        Response del = request(port, "DELETE", "/files/delete-me", null, null);
        check(del.code == 200, "DELETE 200, got " + del.code);

        Response after = request(port, "GET", "/files/delete-me", null, null);
        check(after.code == 404, "file gone after DELETE, got " + after.code);

        Response delMissing = request(port, "DELETE", "/files/never-existed", null, null);
        check(delMissing.code == 404, "DELETE missing is 404, got " + delMissing.code);
    }

    private static void testInvalidNames(int port) throws Exception {
        String[] bad = {
                "/files/..%2Fetc%2Fpasswd", // encoded traversal
                "/files/a%20b",             // space
                "/files/%2F",               // slash
                "/files/very-long-name-" + repeat("x", 200), // too long
                "/files/",                  // empty
        };
        for (String path : bad) {
            Response r = request(port, "PUT", path, null, new byte[]{1});
            check(r.code == 400, "invalid name rejected with 400 for " + path + ", got " + r.code);
        }
        check(!new File("build/test-storage", "..%2Fetc%2Fpasswd").exists(),
                "no file created outside storage");
    }

    private static void testUnknownRoute(int port) throws Exception {
        Response r = request(port, "GET", "/nonsense", null, null);
        check(r.code == 404, "unknown route is 404, got " + r.code);
    }

    private static void testLargeFile(int port) throws Exception {
        byte[] big = randomBytes(101 * 1024 * 1024);
        Response r = request(port, "PUT", "/files/bigfile", null, big);
        check(r.code == 413, "oversized upload rejected with 413, got " + r.code);
        Response after = request(port, "GET", "/files/bigfile", null, null);
        check(after.code == 404, "oversized upload not stored, got " + after.code);
    }

    private static void testConcurrentClients(int port) throws Exception {
        int clients = 12;
        final CountDownLatch startGate = new CountDownLatch(1);
        final CountDownLatch done = new CountDownLatch(clients);
        ExecutorService pool = Executors.newFixedThreadPool(clients);
        List<Future<Boolean>> futures = new ArrayList<Future<Boolean>>();

        for (int i = 0; i < clients; i++) {
            final int id = i;
            futures.add(pool.submit(new java.util.concurrent.Callable<Boolean>() {
                @Override
                public Boolean call() throws Exception {
                    startGate.await();
                    byte[] payload = randomBytes(64 * 1024);
                    String name = "files/concurrent-game-" + id;
                    Response put = request(port, "PUT", name, null, payload);
                    if (put.code != 200) return false;
                    Response get = request(port, "GET", name, null, null);
                    return get.code == 200 && java.util.Arrays.equals(payload, get.body);
                }
            }));
        }
        startGate.countDown();
        done.await();
        pool.shutdown();
        boolean allOk = true;
        for (Future<Boolean> f : futures) {
            allOk = f.get() && allOk;
        }
        check(allOk, "all concurrent clients completed PUT+GET correctly");
    }

    // ----------------------------------------------------------- helpers

    private static Response request(int port, String method, String path, String contentType, byte[] body)
            throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:" + port + path)
                .openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(30000);
        conn.setInstanceFollowRedirects(true);
        if (contentType != null) conn.setRequestProperty("Content-Type", contentType);
        if (body != null) {
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(body.length);
            OutputStream out = conn.getOutputStream();
            out.write(body);
            out.close();
        }
        int code = conn.getResponseCode();
        InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        byte[] bytes = new byte[0];
        if (in != null) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = in.read(chunk)) != -1) buf.write(chunk, 0, n);
            in.close();
            bytes = buf.toByteArray();
        }
        conn.disconnect();
        Response r = new Response();
        r.code = code;
        r.body = bytes;
        return r;
    }

    private static class Response {
        int code;
        byte[] body;
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (condition) {
            System.out.println("  PASS " + message);
        } else {
            failures++;
            System.out.println("  FAIL " + message);
        }
    }

    private static byte[] randomBytes(int count) {
        byte[] data = new byte[count];
        new Random(count).nextBytes(data);
        return data;
    }

    private static String repeat(String s, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(s);
        return sb.toString();
    }

    private static void deleteRecursively(File f) {
        if (f == null || !f.exists()) return;
        File[] children = f.listFiles();
        if (children != null) {
            for (File c : children) deleteRecursively(c);
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}
