package com.sourceai.sevz;

import android.net.Uri;
import android.util.Log;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The single network allowlist. Every HTTP request in Sevz goes through Net.open -> check(). Only
 * no internet host is allowed for chat (r6), plus api.elevenlabs.io only if she pastes her own ElevenLabs key. v0.1.1-r3: huggingface.co
 * (and its download CDN *.hf.co) is allowed ONLY while the on-device model download runs (checkModel). Private mode
 * blocks everything. Blocked attempts are kept in memory (host only).
 */
public final class NetPolicy {
    private NetPolicy() {}
    public static class Blocked extends java.io.IOException {
        public final String host;
        Blocked(String host, String why) { super("Blocked by Sevz privacy allowlist: " + host + " (" + why + ")"); this.host = host; }
    }
    public static final String[] ALLOWED = {};   // r6: no online model host; Sevz core is reached on 127.0.0.1 only (SevzCore, not through Net)
    private static final ArrayDeque<String> log = new ArrayDeque<>();

    static String host(String url) {
        try { String h = Uri.parse(url).getHost(); return h == null ? "" : h.toLowerCase(Locale.US); } catch (Exception e) { return ""; }
    }

    /** v0.1.24: a provider Kate saved on this tablet (http://127.0.0.1 / localhost) is allowed, also in Private mode (it never leaves the tablet). */
    static boolean savedLoopback(String url) {
        try { return MediaProviders.loopbackHost(host(url)) && MediaProviders.savedHostAllowed(GenRouter.ST, url); } catch (Exception e) { return false; }
    }

    public static String reason(String url) {
        String h = host(url);
        if (h.isEmpty()) return "no host";
        if (savedLoopback(url)) return null;                                                        // v0.1.24: her saved local provider
        if (!S.privateMode() && MediaProviders.savedHostAllowed(GenRouter.ST, url)) return null;  // v0.1.24: her saved https providers (explicit)
        if (!url.toLowerCase(Locale.US).startsWith("https://")) return "not https";
        if (S.privateMode()) return "Private mode is on";
        for (String a : ALLOWED) if (h.equals(a)) return null;
        if (h.equals("api.elevenlabs.io")) return S.p().getString("elevenKey", "").trim().isEmpty() ? "no ElevenLabs key set" : null;
        if (h.equals("duckduckgo.com") || h.equals("html.duckduckgo.com")) return null;   // web search (safe search off via kp=-1)
        return null;   // v0.1.20: real internet access for web lookups and pictures she asks for (https only; Private mode still blocks all)
    }

    /** True for any address that is not on the public internet (private, loopback, link-local, CGNAT, ULA, any). */
    public static boolean isLocal(java.net.InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress() || a.isMulticastAddress()) return true;
        byte[] b = a.getAddress();
        if (b.length == 4) return (b[0] & 0xff) == 100 && (b[1] & 0xc0) == 64 || (b[0] & 0xff) == 0;   // 100.64/10, 0/8
        return (b[0] & 0xfe) == 0xfc;                                                                // fc00::/7
    }

    /** DNS-rebinding guard: an allowlisted public name must not resolve to a local address. Null = fine. */
    public static String rebindReason(java.net.InetAddress[] addrs) {
        if (addrs == null || addrs.length == 0) return "could not resolve";
        for (java.net.InetAddress a : addrs) if (isLocal(a)) return "resolves to a local address " + a.getHostAddress() + " (blocked)";
        return null;
    }

    public static void check(String url) throws Blocked {
        String why = reason(url);
        if (why == null && savedLoopback(url)) return;   // loopback on purpose: no rebinding check
        if (why == null) {
            try { why = rebindReason(java.net.InetAddress.getAllByName(host(url))); }
            catch (java.net.UnknownHostException e) { why = null; /* let the connection fail normally */ }
        }
        if (why == null) return;
        String h = host(url);
        synchronized (log) { log.addFirst(h + " (" + why + ")"); while (log.size() > 30) log.removeLast(); }
        Log.w("SEVZ-Net", "blocked host " + h + ": " + why);
        throw new Blocked(h, why);
    }

    /** True only while LocalLlm.download runs. */
    public static volatile boolean modelDownload = false;

    static boolean isHf(String h) { return h.equals("huggingface.co") || h.endsWith(".huggingface.co") || h.equals("hf.co") || h.endsWith(".hf.co"); }

    /** The on-device model download (and its redirects to Hugging Face's CDN): the only use of huggingface.co. */
    public static void checkModel(String url) throws Blocked {
        String h = host(url), why = null;
        if (!url.toLowerCase(Locale.US).startsWith("https://")) why = "not https";
        else if (S.privateMode()) why = "Private mode is on";
        else if (!modelDownload) why = "model download host only while downloading";
        else if (!isHf(h)) why = "not a Hugging Face download host";
        if (why == null) {
            try { why = rebindReason(java.net.InetAddress.getAllByName(h)); } catch (java.net.UnknownHostException e) { why = null; }
        }
        if (why == null) { Log.i("SEVZ-Net", "model download host allowed: " + h); return; }
        synchronized (log) { log.addFirst(h + " (" + why + ")"); while (log.size() > 30) log.removeLast(); }
        Log.w("SEVZ-Net", "blocked host " + h + ": " + why);
        throw new Blocked(h, why);
    }

    /** Image fetch: allows any HTTPS host for GET requests that return an image, but blocks local addresses. */
    public static void checkImageFetch(String url) throws Blocked {
        String h = host(url), why = null;
        if (!url.toLowerCase(Locale.US).startsWith("https://")) why = "not https";
        else if (S.privateMode()) why = "Private mode is on";
        else {
            try {
                java.net.InetAddress[] addrs = java.net.InetAddress.getAllByName(h);
                why = rebindReason(addrs);
            } catch (java.net.UnknownHostException e) {
                why = "could not resolve";
            }
        }
        if (why == null) { Log.i("SEVZ-Net", "image fetch allowed: " + h); return; }
        synchronized (log) { log.addFirst(h + " (" + why + ")"); while (log.size() > 30) log.removeLast(); }
        Log.w("SEVZ-Net", "blocked image host " + h + ": " + why);
        throw new Blocked(h, why);
    }

    public static List<String> recentBlocks() { synchronized (log) { return new ArrayList<>(log); } }
}
