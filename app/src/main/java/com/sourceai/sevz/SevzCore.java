package com.sourceai.sevz;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * r5: Sevz core = Kate's Termux system on this same tablet (her manual, section 16: FastAPI + WebSocket on port 8080).
 * The ONLY brain in r5. Protocol (manual section 16, api_server.py): client sends {"type":"text_input","text":...} on /ws;
 * the server broadcasts {"type":"transcript","text":...} and {"type":"response","text":...}. We return the first
 * "response" text. Loopback only (127.0.0.1); the host is fixed here and can't be changed from outside.
 * Plain-Java RFC 6455 client (no extra libraries), so it also runs in a JVM unit test.
 */
final class SevzCore {
    private SevzCore() {}

    static final String HOST = "127.0.0.1";
    static final int PORT = 8080;
    static final String PATH = "/ws";
    static final String URL = "ws://" + HOST + ":" + PORT + PATH;
    static final int CONNECT_MS = 3000;
    /** Manual section 4 / 21: first inference on the tablet takes 8-12 s (model load is longer), so wait up to 60 s. */
    static final int REPLY_MS = 60000;

    static final String NOT_RUNNING = "Sevz core isn't running in Termux. Start it in Termux with: sh ~/sev/sev-start";

    static class CoreError extends Exception { CoreError(String m) { super(m); } }

    private static volatile Socket current;
    static void cancel() { Socket s = current; if (s != null) try { s.close(); } catch (Exception ignored) {} }

    /** v0.1.3: the core streams {"type":"partial","text":"<one finished sentence>"} while it is still thinking. */
    interface Partial { void onPartial(String sentence); }

    static String ask(String text) throws CoreError { return ask(HOST, PORT, text, CONNECT_MS, REPLY_MS, null); }

    static String ask(String text, Partial partial) throws CoreError { return ask(HOST, PORT, text, CONNECT_MS, REPLY_MS, partial); }

    static String ask(String host, int port, String text, int connectMs, int replyMs) throws CoreError { return ask(host, port, text, connectMs, replyMs, null); }

    /** Sends one text_input and returns the first "response" text. host must be loopback (enforced). */
    static String ask(String host, int port, String text, int connectMs, int replyMs, Partial partial) throws CoreError {
        return exchange(host, port, textMessage(text), connectMs, replyMs, partial).optString("text", "");
    }

    /** v0.1.11: Kate's screenshot. The words were already read ON THIS TABLET (ScreenReader); only that text goes to Sev core (loopback). */
    static JSONObject askScreenshot(String text, String hint, String question, Partial partial) throws CoreError {
        return exchange(HOST, PORT, screenshotMessage(text, hint, question), CONNECT_MS, REPLY_MS, partial);
    }

    static JSONObject textMessage(String text) {
        try { return new JSONObject().put("type", "text_input").put("text", text); } catch (org.json.JSONException e) { throw new IllegalStateException(e); }
    }

    static JSONObject screenshotMessage(String text, String hint, String question) {
        try {
            return new JSONObject().put("type", "screenshot_text").put("text", text).put("hint", hint == null ? "" : hint).put("question", question == null ? "" : question);
        } catch (org.json.JSONException e) { throw new IllegalStateException(e); }
    }

    /** Sends one JSON message and returns the first "response" object. host must be loopback (enforced). */
    static JSONObject exchange(String host, int port, JSONObject msg, int connectMs, int replyMs, Partial partial) throws CoreError {
        if (!"127.0.0.1".equals(host) && !"localhost".equals(host)) throw new CoreError("Sevz core is only reachable on this tablet (127.0.0.1).");
        Socket s = new Socket();
        current = s;
        try {
            try { s.connect(new InetSocketAddress(host, port), connectMs); }
            catch (ConnectException | SocketTimeoutException e) { throw new CoreError(NOT_RUNNING); }
            s.setTcpNoDelay(true);
            InputStream in = s.getInputStream();
            OutputStream out = s.getOutputStream();
            // --- handshake ---
            byte[] nonce = new byte[16]; new SecureRandom().nextBytes(nonce);
            String key = b64(nonce);
            String req = "GET " + PATH + " HTTP/1.1\r\nHost: " + host + ":" + port + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                    + "Sec-WebSocket-Key: " + key + "\r\nSec-WebSocket-Version: 13\r\n\r\n";
            out.write(req.getBytes(StandardCharsets.US_ASCII)); out.flush();
            s.setSoTimeout(connectMs + 2000);
            String head;
            try { head = readHead(in); } catch (SocketTimeoutException e) { throw new CoreError(NOT_RUNNING + " (port " + port + " answered but the WebSocket handshake timed out)"); }
            if (!head.startsWith("HTTP/1.1 101")) throw new CoreError("Sevz core answered on port " + port + " but refused the WebSocket at " + PATH + " (" + head.split("\r\n")[0] + ").");
            String want = b64(MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII)));
            if (!head.toLowerCase(java.util.Locale.US).contains("sec-websocket-accept: " + want.toLowerCase(java.util.Locale.US)))
                throw new CoreError("Sevz core's WebSocket handshake didn't verify.");
            // --- send ---
            sendFrame(out, 0x1, msg.toString().getBytes(StandardCharsets.UTF_8));
            // --- wait for the first "response" ---
            long deadline = System.currentTimeMillis() + replyMs;
            ByteArrayOutputStream frag = new ByteArrayOutputStream();
            while (true) {
                long left = deadline - System.currentTimeMillis();
                if (left <= 0) throw timeout(replyMs);
                s.setSoTimeout((int) Math.max(1, left));
                int b0, b1;
                try { b0 = in.read(); } catch (SocketTimeoutException e) { throw timeout(replyMs); }
                if (b0 < 0) throw new CoreError("Sevz core closed the connection without answering.");
                b1 = readByte(in);
                int op = b0 & 0x0f; boolean fin = (b0 & 0x80) != 0;
                long len = b1 & 0x7f;
                if (len == 126) len = (readByte(in) << 8) | readByte(in);
                else if (len == 127) { len = 0; for (int i = 0; i < 8; i++) len = (len << 8) | readByte(in); }
                if (len > 8L * 1024 * 1024) throw new CoreError("Sevz core sent a message that is too large.");
                byte[] mask = null;
                if ((b1 & 0x80) != 0) { mask = new byte[4]; readFully(in, mask); }
                byte[] payload = new byte[(int) len]; readFully(in, payload);
                if (mask != null) for (int i = 0; i < payload.length; i++) payload[i] ^= mask[i & 3];
                if (op == 0x9) { sendFrame(out, 0xA, payload); continue; }          // ping -> pong
                if (op == 0xA) continue;                                          // pong
                if (op == 0x8) throw new CoreError("Sevz core closed the connection without answering.");
                if (op == 0x1 || op == 0x0) {
                    frag.write(payload);
                    if (!fin) continue;
                    String t = new String(frag.toByteArray(), StandardCharsets.UTF_8); frag.reset();
                    try {
                        JSONObject o = new JSONObject(t);
                        if ("partial".equals(o.optString("type")) && partial != null) {
                            String ps = o.optString("text", "").trim();
                            if (!ps.isEmpty()) { try { partial.onPartial(ps); } catch (Exception ignored) {} }
                        }
                        if ("response".equals(o.optString("type"))) {
                            try { sendFrame(out, 0x8, new byte[]{0x03, (byte) 0xE8}); } catch (Exception ignored) {}
                            return o;
                        }
                    } catch (Exception ignored) { /* not JSON: ignore */ }
                }
            }
        } catch (CoreError e) {
            throw e;
        } catch (Exception e) {
            if (s.isClosed()) throw new CoreError("cancelled");
            throw new CoreError("Lost the connection to Sevz core in Termux: " + e.getMessage());
        } finally {
            current = null;
            try { s.close(); } catch (Exception ignored) {}
        }
    }

    private static CoreError timeout(int ms) {
        return new CoreError("Sevz core in Termux is running but didn't answer within " + (ms / 1000) + " s. The first answer after starting can be slow; if it keeps happening, check ~/sev/logs/bridge.log in Termux.");
    }

    private static void sendFrame(OutputStream out, int op, byte[] p) throws Exception {
        ByteArrayOutputStream f = new ByteArrayOutputStream();
        f.write(0x80 | op);
        if (p.length < 126) f.write(0x80 | p.length);
        else if (p.length < 65536) { f.write(0x80 | 126); f.write(p.length >> 8); f.write(p.length & 0xff); }
        else { f.write(0x80 | 127); for (int i = 7; i >= 0; i--) f.write((int) (((long) p.length >> (8 * i)) & 0xff)); }
        byte[] m = new byte[4]; new SecureRandom().nextBytes(m); f.write(m);
        for (int i = 0; i < p.length; i++) f.write(p[i] ^ m[i & 3]);
        out.write(f.toByteArray()); out.flush();
    }

    private static String readHead(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int st = 0;
        while (st < 4) {
            int c = in.read(); if (c < 0) throw new EOFException("closed during handshake");
            b.write(c);
            st = (c == '\r' && (st == 0 || st == 2)) || (c == '\n' && (st == 1 || st == 3)) ? st + 1 : (c == '\r' ? 1 : 0);
            if (b.size() > 16384) throw new Exception("handshake too long");
        }
        return new String(b.toByteArray(), StandardCharsets.ISO_8859_1);
    }

    private static int readByte(InputStream in) throws Exception { int c = in.read(); if (c < 0) throw new EOFException("closed"); return c; }
    private static void readFully(InputStream in, byte[] b) throws Exception {
        int o = 0; while (o < b.length) { int n = in.read(b, o, b.length - o); if (n < 0) throw new EOFException("closed"); o += n; }
    }

    private static final char[] B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();
    static String b64(byte[] d) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < d.length; i += 3) {
            int n = (d[i] & 0xff) << 16 | (i + 1 < d.length ? (d[i + 1] & 0xff) << 8 : 0) | (i + 2 < d.length ? d[i + 2] & 0xff : 0);
            sb.append(B64[n >> 18 & 63]).append(B64[n >> 12 & 63]).append(i + 1 < d.length ? B64[n >> 6 & 63] : '=').append(i + 2 < d.length ? B64[n & 63] : '=');
        }
        return sb.toString();
    }
}
