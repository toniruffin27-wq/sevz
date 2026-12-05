package com.sourceai.sevz;

import java.net.InetAddress;

/** Test builds only: runs the router / network policy against fixed cases and logs PASS/FAIL for each. */
final class PolicyTest {
    private PolicyTest() {}
    static int pass, fail;
    static void expect(String name, String reason, boolean allowed) {
        boolean ok = (reason == null) == allowed;
        if (ok) pass++; else fail++;
        S.t("policytest " + (ok ? "PASS" : "FAIL") + ": " + name + " -> " + (reason == null ? "ALLOWED" : "blocked (" + reason + ")"));
    }
    static InetAddress ip(String s) throws Exception { return InetAddress.getByName(s); }   // literals only: no DNS

    static void run() throws Exception {
        pass = 0; fail = 0;
        String H = "HomeNet", HB = "aa:bb:cc:dd:ee:01";
        expect("toggle OFF, 192.168.1.1 on home Wi-Fi", Router.policy("192.168.1.1", ip("192.168.1.1"), false, false, H, HB, H, HB), false);
        expect("ON + home Wi-Fi, 192.168.1.1", Router.policy("192.168.1.1", ip("192.168.1.1"), true, false, H, HB, H, HB), true);
        expect("ON + home Wi-Fi, 192.168.50.1", Router.policy("192.168.50.1", ip("192.168.50.1"), true, false, H, HB, H, HB), true);
        expect("ON + home Wi-Fi, 10.0.2.2 (10.x)", Router.policy("10.0.2.2", ip("10.0.2.2"), true, false, H, HB, H, HB), false);
        expect("ON + home Wi-Fi, 172.16.0.1", Router.policy("172.16.0.1", ip("172.16.0.1"), true, false, H, HB, H, HB), false);
        expect("ON + home Wi-Fi, public 8.8.8.8", Router.policy("8.8.8.8", ip("8.8.8.8"), true, false, H, HB, H, HB), false);
        expect("ON + home Wi-Fi, 127.0.0.1", Router.policy("127.0.0.1", ip("127.0.0.1"), true, false, H, HB, H, HB), false);
        expect("ON, other Wi-Fi (CoffeeShop)", Router.policy("192.168.1.1", ip("192.168.1.1"), true, false, "CoffeeShop", "11:22:33:44:55:66", H, HB), false);
        expect("ON, same SSID but different BSSID (look-alike network)", Router.policy("192.168.1.1", ip("192.168.1.1"), true, false, H, "11:22:33:44:55:66", H, HB), false);
        expect("ON, SSID unknown (no location)", Router.policy("192.168.1.1", ip("192.168.1.1"), true, false, "<unknown ssid>", "02:00:00:00:00:00", H, HB), false);
        expect("ON, no Home Wi-Fi marked", Router.policy("192.168.1.1", ip("192.168.1.1"), true, false, H, HB, "", ""), false);
        expect("ON + home, Private mode on", Router.policy("192.168.1.1", ip("192.168.1.1"), true, true, H, HB, H, HB), false);
        expect("ON + home, hostname router.evil.example resolving to 192.168.1.1 (DNS rebind)", Router.policy("router.evil.example", ip("192.168.1.1"), true, false, H, HB, H, HB), false);
        expect("ON + home, hostname routerlogin.net resolving to 192.168.1.1", Router.policy("routerlogin.net", ip("192.168.1.1"), true, false, H, HB, H, HB), false);
        expect("rebind guard: an allowlisted name resolving to 192.168.1.5", NetPolicy.rebindReason(new InetAddress[]{ip("192.168.1.5")}), false);
        expect("rebind guard: an allowlisted name resolving to 10.0.0.7", NetPolicy.rebindReason(new InetAddress[]{ip("104.18.2.115"), ip("10.0.0.7")}), false);
        expect("rebind guard: an allowlisted name resolving to 127.0.0.1", NetPolicy.rebindReason(new InetAddress[]{ip("127.0.0.1")}), false);
        expect("rebind guard: public address 104.18.2.115", NetPolicy.rebindReason(new InetAddress[]{ip("104.18.2.115")}), true);
        expect("allowlist: http://192.168.1.1 through the normal client", NetPolicy.reason("http://192.168.1.1/"), false);
        expect("allowlist: https://192.168.1.1 through the normal client", NetPolicy.reason("https://192.168.1.1/"), false);
        expect("allowlist: http://example.com (not https)", NetPolicy.reason("http://example.com/api"), false);
        expect("allowlist: https://example.com", NetPolicy.reason("https://example.com/"), false);
        S.t("policytest DONE: " + pass + " passed, " + fail + " failed");
    }
}
