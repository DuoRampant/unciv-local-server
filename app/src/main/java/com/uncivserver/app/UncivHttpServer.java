package com.uncivserver.app;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

import fi.iki.elonen.NanoHTTPD;

/**
 * An HTTP file server implementing the "APIv1" protocol spoken by the Unciv
 * mobile/desktop clients.
 *
 * The game itself never talks to a game server: it simply stores and fetches
 * gzip+base64 encoded JSON save files on any plain HTTP server. This class only
 * implements the endpoints the Unciv client needs:
 *
 *  <ul>
 *    <li><code>GET /isalive</code> - connection check + feature negotiation.
 *        Returns a JSON feature set. We always report
 *        <code>{"authVersion":0,"chatVersion":0}</code>, which tells the client
 *        that neither password authentication nor chat are supported, so it
 *        will happily use the server without asking for credentials.</li>
 *    <li><code>GET /files/{name}</code> - download a save file (404 when missing).</li>
 *    <li><code>PUT /files/{name}</code> - upload a save file.</li>
 *    <li><code>DELETE /files/{name}</code> - remove a save file.</li>
 *    <li><code>GET /</code> - a small HTML page for debugging from a browser.</li>
 *  </ul>
 *
 * File names are validated against a strict whitelist (Unciv uses UUIDs such as
 * <code>0e4c...-...._Preview</code>) to prevent path traversal.
 */
public class UncivHttpServer extends NanoHTTPD {

    /** UUIDs and the "_Preview" suffix only need these characters. */
    private static final Pattern SAFE_FILE_NAME = Pattern.compile("^[A-Za-z0-9._-]{1,128}$");

    /** Safety cap for a single uploaded save file (100 MB is far beyond any real save). */
    private static final long MAX_FILE_SIZE = 100L * 1024 * 1024;

    private static final String MIME_JSON = "application/json";
    private static final String ISALIVE_JSON = "{\"authVersion\":0,\"chatVersion\":0}";

    private static final Logger LOG = Logger.getLogger("UncivHttpServer");

    private final File storageDir;
    private volatile boolean running;

    public UncivHttpServer(int port, File storageDir) {
        super(port);
        this.storageDir = storageDir;
    }

    public File getStorageDir() {
        return storageDir;
    }

    @Override
    public synchronized void start(int timeout, boolean daemon) throws IOException {
        if (running) return;
        if (!storageDir.exists() && !storageDir.mkdirs()) {
            throw new IOException("Cannot create storage folder " + storageDir);
        }
        super.start(timeout, daemon);
        running = true;
    }

    @Override
    public synchronized void stop() {
        running = false;
        super.stop();
    }

    @Override
    public Response serve(IHTTPSession session) {
        try {
            final String uri = session.getUri();
            final Method method = session.getMethod();

            if ("/isalive".equals(uri)) {
                return handleIsAlive(session);
            }
            if (uri.startsWith("/files/")) {
                return handleFile(method, session, uri.substring("/files/".length()));
            }
            if ("/".equals(uri) && Method.GET.equals(method)) {
                return handleIndex(session);
            }
            return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found");
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Error handling " + session.getMethod() + " " + session.getUri(), e);
            return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT,
                    "Internal server error: " + e.getMessage());
        }
    }

    private Response handleIsAlive(IHTTPSession session) {
        log(session, "isalive");
        return newFixedLengthResponse(Response.Status.OK, MIME_JSON, ISALIVE_JSON);
    }

    private Response handleIndex(IHTTPSession session) {
        log(session, "index");
        StringBuilder html = new StringBuilder();
        html.append("<html><head><meta charset=\"utf-8\"><title>Unciv Local Server</title></head><body>")
            .append("<h1>Unciv Local Server</h1>")
            .append("<p>This is a plain HTTP file store used by the <b>Unciv</b> multiplayer "
                + "clients (API v1). Nothing here is confidential - save files are gzip+base64 "
                + "encoded JSON game states.</p>")
            .append("<p>Storage folder: <code>").append(storageDir.getAbsolutePath()).append("</code></p>")
            .append("<ul>")
            .append("<li><a href=\"/isalive\">/isalive</a></li>")
            .append("<li>/files/{gameId}</li>")
            .append("<li>/files/{gameId}_Preview</li>")
            .append("</ul>")
            .append("</body></html>");
        return newFixedLengthResponse(Response.Status.OK, MIME_HTML, html.toString());
    }

    private Response handleFile(Method method, IHTTPSession session, String rawName) throws IOException, ResponseException {
        final String name = rawName == null ? "" : rawName.trim();
        if (!SAFE_FILE_NAME.matcher(name).matches()) {
            log(session, "rejected file name '" + rawName + "'");
            Response response = newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT,
                    "Invalid file name");
            // The request body is rejected before it is consumed; leaving it
            // unread on a keep-alive socket would corrupt the next request
            // that reuses the connection, so close the connection instead.
            if (!Method.GET.equals(method)) {
                response.closeConnection(true);
            }
            return response;
        }

        final File target = new File(storageDir, name);
        log(session, method + " /files/" + name);

        switch (method) {
            case GET:
                if (!target.isFile()) {
                    return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT,
                            "File does not exist");
                }
                byte[] data = readFile(target);
                return newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT,
                        new ByteArrayInputStream(data), data.length);

            case PUT: {
                final byte[] body = readRequestBody(session);
                if (body == null || body.length == 0) {
                    return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT,
                            "Empty request body");
                }
                if (body.length > MAX_FILE_SIZE) {
                    return newFixedLengthResponse(Response.Status.PAYLOAD_TOO_LARGE, MIME_PLAINTEXT,
                            "File too large");
                }
                writeFileAtomic(target, body);
                return newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "OK");
            }

            case DELETE:
                if (!target.isFile()) {
                    return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT,
                            "File does not exist");
                }
                if (!target.delete()) {
                    return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT,
                            "Could not delete file");
                }
                return newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "OK");

            default:
                return newFixedLengthResponse(Response.Status.METHOD_NOT_ALLOWED, MIME_PLAINTEXT,
                        "Method not allowed");
        }
    }

    /**
     * Reads the body of a PUT request. NanoHTTPD's {@code parseBody} spills
     * bodies larger than 1 MB into a temp file and exposes its path through the
     * {@code files} map under the key "content"; smaller bodies are stored in
     * the same map as the raw string.
     */
    private byte[] readRequestBody(IHTTPSession session) throws IOException, ResponseException {
        Map<String, String> files = new HashMap<String, String>();
        session.parseBody(files);

        String tempPath = files.get("content");
        if (tempPath != null && !tempPath.isEmpty()) {
            // Read the spilled temp file; NanoHTTPD's temp-file manager deletes
            // it after the response has been sent (clear() in HTTPSession).
            return readFile(new File(tempPath));
        }
        String inline = session.getParms().get("postData");
        if (inline != null) {
            return inline.getBytes("UTF-8");
        }
        return null;
    }

    private static byte[] readFile(File file) throws IOException {
        long len = file.length();
        if (len > Integer.MAX_VALUE) throw new IOException("File too large: " + file);
        byte[] data = new byte[(int) len];
        FileInputStream in = new FileInputStream(file);
        try {
            int off = 0;
            while (off < data.length) {
                int n = in.read(data, off, data.length - off);
                if (n < 0) break;
                off += n;
            }
        } finally {
            in.close();
        }
        return data;
    }

    private static void writeFileAtomic(File target, byte[] body) throws IOException {
        File tmp = new File(target.getAbsolutePath() + ".tmp");
        FileOutputStream out = new FileOutputStream(tmp);
        try {
            out.write(body);
            out.flush();
            out.getFD().sync();
        } finally {
            out.close();
        }
        if (!tmp.renameTo(target)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            throw new IOException("Cannot move " + tmp.getName() + " to " + target.getName());
        }
    }

    private static void log(IHTTPSession session, String message) {
        LOG.info("[" + session.getRemoteIpAddress() + "] " + message);
    }
}
