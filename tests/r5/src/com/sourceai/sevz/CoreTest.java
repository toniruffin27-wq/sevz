package com.sourceai.sevz;

/** JVM test of SevzCore (the r5 brain bridge) against mock_core.py. Ports: 8080 normal, 8081 slow, 8082 silent, 8083 close, 8099 nothing. */
public class CoreTest {
    static int pass = 0, fail = 0;
    static void check(String name, boolean ok, String detail) {
        System.out.println((ok ? "PASS " : "FAIL ") + name + " -> " + detail);
        if (ok) pass++; else fail++;
    }
    static String run(String host, int port, String text, int replyMs) {
        long t0 = System.currentTimeMillis();
        try { String r = SevzCore.ask(host, port, text, 3000, replyMs); return "OK(" + (System.currentTimeMillis() - t0) + "ms): " + r; }
        catch (SevzCore.CoreError e) { return "ERR(" + (System.currentTimeMillis() - t0) + "ms): " + e.getMessage(); }
    }
    static String cut(String s) { return s.length() > 160 ? s.substring(0, 160) + "…(" + s.length() + " chars)" : s; }
    public static void main(String[] a) throws Exception {
        String r;
        r = run("127.0.0.1", 8080, "hello Sevz, what time is it?", 60000);
        check("1 normal reply via the default URL path /ws", r.startsWith("OK") && r.contains("MOCK CORE: got 28 chars: hello Sevz, what time is it?"), cut(r));
        r = SevzCore.ask("hello via ask(text)").trim();   // the exact production entry point: ws://127.0.0.1:8080/ws, 60 s
        check("2 production entry SevzCore.ask(text) -> 127.0.0.1:8080", r.contains("MOCK CORE: got 19 chars: hello via ask(text)"), cut(r));
        r = run("localhost", 8080, "Kètia — ✓ unicode", 60000);
        check("3 unicode round trip (localhost)", r.contains("Kètia — ✓ unicode"), cut(r));
        StringBuilder mid = new StringBuilder(); while (mid.length() < 5000) mid.append("manual section text ");
        r = run("127.0.0.1", 8080, mid.toString() + "END", 60000);
        check("4 5,003-char message (16-bit frame length)", r.contains("got " + (mid.length() + 3) + " chars") && r.endsWith("END"), cut(r));
        StringBuilder big = new StringBuilder(); while (big.length() < 70000) big.append("0123456789");
        r = run("127.0.0.1", 8080, big + "BIG", 60000);
        check("5 70,003-char message + 70k-char reply (64-bit frame length both ways)", r.startsWith("OK") && r.contains("got 70003 chars") && r.length() > 70000, cut(r));
        r = run("127.0.0.1", 8099, "anyone there?", 60000);
        check("6 nothing listening -> exact not-running message", r.equals("ERR(" + r.substring(4, r.indexOf("ms)")) + "ms): " + SevzCore.NOT_RUNNING), cut(r));
        r = run("127.0.0.1", 8081, "slow one", 1500);
        check("7 reply slower than the timeout -> timeout message", r.startsWith("ERR") && r.contains("didn't answer within 1 s"), cut(r));
        r = run("127.0.0.1", 8081, "slow but in time", 60000);
        check("8 slow reply (3 s) inside the 60 s window", r.startsWith("OK") && r.contains("slow but in time"), cut(r));
        r = run("127.0.0.1", 8082, "silent", 2000);
        check("9 transcript only, never a response -> timeout (transcript ignored)", r.startsWith("ERR") && r.contains("didn't answer"), cut(r));
        r = run("127.0.0.1", 8083, "close", 5000);
        check("10 server closes after transcript", r.startsWith("ERR") && r.contains("closed the connection"), cut(r));
        r = run("10.0.0.5", 8080, "x", 1000);
        check("11 non-loopback host refused before connecting", r.startsWith("ERR") && r.contains("only reachable on this tablet"), cut(r));
        r = run("example.com", 8080, "x", 1000);
        check("12 hostname refused", r.startsWith("ERR") && r.contains("only reachable on this tablet"), cut(r));
        // cancel while waiting
        final String[] res = {null};
        Thread t = new Thread(() -> res[0] = run("127.0.0.1", 8082, "cancel me", 30000)); t.start();
        Thread.sleep(800); SevzCore.cancel(); t.join(5000);
        check("13 cancel (STOP) while waiting", res[0] != null && res[0].contains("cancelled"), String.valueOf(res[0]));
        check("14 constants", SevzCore.URL.equals("ws://127.0.0.1:8080/ws") && SevzCore.REPLY_MS == 60000, SevzCore.URL + " " + SevzCore.REPLY_MS + " ms");
        System.out.println("TOTAL pass=" + pass + " fail=" + fail);
        System.exit(fail == 0 ? 0 : 1);
    }
}
