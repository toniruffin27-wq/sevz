package com.sourceai.sevz;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.RouteInfo;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Router & home network access (opt-in, OFF by default).
 * OFF: no local addresses at all (the normal https + allowlist lockdown).
 * ON: plain-http access ONLY to literal 192.168.x.x addresses, ONLY while connected to the Wi-Fi she marked as Home
 * (SSID and BSSID must both match; unknown SSID = blocked). Hostnames are never accepted here, so a public name
 * that resolves to a private address (DNS rebinding) can't get in. The http client below is a minimal socket client
 * used only for these addresses; the app-wide cleartext ban stays on for everything else.
 * Reads run freely; anything that changes the router needs her approval code every time.
 */
public final class Router {
    private Router() {}
    static final Pattern IPV4 = Pattern.compile("^(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(\\.(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}$");

    public static boolean enabled() { return S.p().getBoolean("routerAccess", false); }
    public static String homeSsid() { return S.p().getString("homeSsid", ""); }
    public static String homeBssid() { return S.p().getString("homeBssid", ""); }

    public static boolean is192(InetAddress a) {
        if (!(a instanceof Inet4Address)) return false;
        byte[] b = a.getAddress();
        return (b[0] & 0xff) == 192 && (b[1] & 0xff) == 168;
    }

    /**
     * The whole policy as a pure function (so it can be tested with any inputs). Returns null if allowed, else why not.
     * resolved: the address the host turned into (for a literal IP, the same address).
     */
    public static String policy(String host, InetAddress resolved, boolean routerOn, boolean privateMode,
                                String curSsid, String curBssid, String homeSsid, String homeBssid) {
        if (privateMode) return "Private mode is on";
        if (!routerOn) return "Router & home network access is off";
        if (host == null || !IPV4.matcher(host).matches()) return "router access works only with a 192.168.x.x address, not a hostname";
        if (resolved == null || !is192(resolved) || !resolved.getHostAddress().equals(host)) return "only 192.168.x.x addresses are allowed";
        if (homeSsid == null || homeSsid.isEmpty() || homeBssid == null || homeBssid.isEmpty()) return "no Home Wi-Fi is marked yet (Settings → Router & home network access)";
        if (curSsid == null || curSsid.isEmpty() || curSsid.equals("<unknown ssid>") || curBssid == null || curBssid.isEmpty() || curBssid.equals("02:00:00:00:00:00"))
            return "can't tell which Wi-Fi this is (needs location permission and location on)";
        if (!curSsid.equals(homeSsid) || !curBssid.equalsIgnoreCase(homeBssid)) return "not connected to her Home Wi-Fi";
        return null;
    }

    /** Current Wi-Fi as {ssid, bssid}; SSID is "<unknown ssid>" without location permission. */
    public static String[] currentWifi(Context c) {
        try {
            WifiManager wm = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            WifiInfo wi = wm.getConnectionInfo();
            if (wi == null || wi.getNetworkId() == -1 && wi.getBSSID() == null) return new String[]{"", ""};
            String s = wi.getSSID() == null ? "" : wi.getSSID();
            if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) s = s.substring(1, s.length() - 1);
            return new String[]{s, wi.getBSSID() == null ? "" : wi.getBSSID()};
        } catch (Exception e) { return new String[]{"", ""}; }
    }

    static String check(String host) {
        InetAddress a = null;
        try { if (host != null && IPV4.matcher(host).matches()) a = InetAddress.getByName(host); } catch (Exception ignored) {}   // literal: no DNS lookup
        String[] w = currentWifi(S.app);
        return policy(host, a, enabled(), S.privateMode(), w[0], w[1], homeSsid(), homeBssid());
    }

    /** Gateway (router) address from DHCP and the default route. Read-only. */
    public static String gateway(Context c) {
        StringBuilder sb = new StringBuilder();
        try {
            WifiManager wm = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            int g = wm.getDhcpInfo().gateway;
            if (g != 0) sb.append("DHCP gateway: ").append(String.format(Locale.US, "%d.%d.%d.%d", g & 0xff, (g >> 8) & 0xff, (g >> 16) & 0xff, (g >> 24) & 0xff)).append('\n');
        } catch (Exception ignored) {}
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            Network n = cm.getActiveNetwork();
            LinkProperties lp = n == null ? null : cm.getLinkProperties(n);
            if (lp != null) for (RouteInfo r : lp.getRoutes()) if (r.isDefaultRoute() && r.getGateway() != null) sb.append("Default route gateway: ").append(r.getGateway().getHostAddress()).append(" (").append(lp.getInterfaceName()).append(")\n");
        } catch (Exception ignored) {}
        if (sb.length() == 0) return "Couldn't find the router address (not on Wi-Fi?).";
        String[] w = currentWifi(c);
        sb.append("Wi-Fi: ").append(w[0].isEmpty() ? "unknown" : w[0]).append(enabled() ? "" : "\nRouter & home network access is OFF, so Sevz can't open the router page.");
        return sb.toString();
    }

    /** Minimal HTTP/1.0 over a socket to a literal 192.168 address (policy re-checked right before connecting). */
    static String http(String method, String host, int port, String path, String contentType, String body) throws Exception {
        String why = check(host);
        if (why != null) { S.t("router blocked " + host + ": " + why); throw new NetPolicy.Blocked(host, why); }
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(InetAddress.getByName(host), port), 5000);
            s.setSoTimeout(8000);
            byte[] data = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
            StringBuilder req = new StringBuilder();
            req.append(method).append(' ').append(path.isEmpty() ? "/" : path).append(" HTTP/1.0\r\nHost: ").append(host).append("\r\nUser-Agent: SourceAISevz/" + BuildConfig.VERSION_NAME + "\r\nConnection: close\r\n");
            if (!method.equals("GET")) req.append("Content-Type: ").append(contentType == null ? "application/x-www-form-urlencoded" : contentType).append("\r\nContent-Length: ").append(data.length).append("\r\n");
            req.append("\r\n");
            OutputStream o = s.getOutputStream(); o.write(req.toString().getBytes(StandardCharsets.UTF_8)); o.write(data); o.flush();
            InputStream in = s.getInputStream(); ByteArrayOutputStream bo = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int r;
            while ((r = in.read(buf)) > 0 && bo.size() < 300_000) bo.write(buf, 0, r);
            S.t("router " + method + " http://" + host + ":" + port + path + " -> " + bo.size() + " bytes");
            return bo.toString("UTF-8");
        }
    }

    static String pageText(String raw) {
        int i = raw.indexOf("\r\n\r\n");
        String status = raw.split("\r\n", 2)[0];
        String body = i < 0 ? raw : raw.substring(i + 4);
        String t = body.replaceAll("(?is)<(script|style)[^>]*>.*?</\\1>", " ").replaceAll("(?s)<[^>]+>", " ").replaceAll("&nbsp;", " ").replaceAll("[ \\t\\x0B\\f\\r]+", " ").replaceAll("\\n\\s*\\n+", "\n").trim();
        if (t.length() > 6000) t = t.substring(0, 6000) + "…";
        return status + "\n" + t;
    }

    /** The router tool. */
    public static String tool(org.json.JSONObject a) throws Exception {
        String action = a.optString("action", "status").toLowerCase(Locale.US);
        if (action.equals("gateway")) return gateway(S.app);
        String host = a.optString("ip").trim();
        int port = a.optInt("port", 80);
        String path = a.optString("path", "/");
        if (!path.startsWith("/")) path = "/" + path;
        if (host.isEmpty()) return "Give the router's 192.168.x.x address (use action gateway to find it).";
        String why = check(host);
        if (why != null) { S.t("router blocked " + host + ": " + why); return "Blocked: " + why + "."; }
        if (action.equals("status") || action.equals("get") || action.equals("read")) return pageText(http("GET", host, port, path, null, null));
        if (action.equals("change")) {
            String method = a.optString("method", "POST").toUpperCase(Locale.US);
            if (!method.equals("POST") && !method.equals("PUT") && !method.equals("GET") && !method.equals("DELETE")) return "Unsupported method " + method + ".";
            String what = a.optString("description");
            if (what.trim().isEmpty()) return "Describe exactly what this change does (description), so she can approve it.";
            String body = a.optString("body");
            String summary = "Router change on " + host + "\nWhat will change: " + what + "\n\nRequest: " + method + " http://" + host + (port == 80 ? "" : ":" + port) + path
                    + (body.isEmpty() ? "" : "\nData sent: " + Vault.mask(body));
            if (!Approvals.hasCode()) { Gate.confirm("Set your approval code first", "Router changes need your approval code. Set one in Command Center → Approval code.", "OK"); return "Not done: she has no approval code set yet."; }
            S.t("router change needs approval: " + method + " " + path);
            if (!Gate.codeDialog("Approve router change", summary)) return "NOT approved. Nothing was changed on the router.";
            String real = Vault.labelsIn(body).isEmpty() ? body : Vault.resolve(body);
            return "Approved and sent.\n" + pageText(http(method, host, port, path, a.optString("content_type", null), real));
        }
        return "Unknown router action " + action + " (use gateway, status, get or change).";
    }
}
