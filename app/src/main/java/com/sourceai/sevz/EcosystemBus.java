package com.sourceai.sevz;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Build;

import org.json.JSONObject;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 0.1.30 Priority 4: Real-time signature-verified cross-app EcosystemBus for SEVZ.
 * Sends explicit-package broadcasts of {@link EcosystemEvents#ACTION_EVENT} ONLY to peers whose
 * installed APK certificate matches the pinned Source suite SHA-256 allowlist in {@link EcosystemAuthBroker}.
 */
final class EcosystemBus {
    interface Listener { void onEvent(EcosystemEvents.Event e, String summary); }

    private static EcosystemBus inst;
    private final Context ctx;
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final List<String> recent = Collections.synchronizedList(new ArrayList<>());

    static synchronized EcosystemBus get(Context c) {
        if (inst == null) inst = new EcosystemBus(c.getApplicationContext());
        return inst;
    }

    private EcosystemBus(Context c) { this.ctx = c; }

    void addListener(Listener l) { if (l != null) listeners.addIfAbsent(l); }
    void removeListener(Listener l) { listeners.remove(l); }
    List<String> recentFeed() { synchronized (recent) { return new ArrayList<>(recent); } }

    /** Verifies an installed peer package against EcosystemAuthBroker's pinned SHA-256 cert list. */
    static boolean peerPinned(Context c, String pkg) {
        if (c == null || !EcosystemEvents.APPS.contains(pkg)) return false;
        try {
            PackageManager pm = c.getPackageManager();
            List<String> certs = new ArrayList<>();
            if (Build.VERSION.SDK_INT >= 28) {
                PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
                SigningInfo si = pi.signingInfo;
                if (si == null) return false;
                Signature[] sigs = si.hasMultipleSigners() ? si.getApkContentsSigners() : si.getSigningCertificateHistory();
                if (sigs == null) return false;
                for (Signature s : sigs) certs.add(sha256(s.toByteArray()));
            } else {
                @SuppressWarnings("deprecation")
                PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES);
                if (pi.signatures == null) return false;
                for (Signature s : pi.signatures) certs.add(sha256(s.toByteArray()));
            }
            return EcosystemAuthBroker.callerCertsTrusted(pkg, certs);
        } catch (Throwable t) {
            return false;
        }
    }

    static String sha256(byte[] b) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(b);
            StringBuilder sb = new StringBuilder(64);
            for (byte x : d) sb.append(String.format("%02x", x & 0xff));
            return sb.toString();
        } catch (Exception e) { return ""; }
    }

    static String sentFrom(BroadcastReceiver r) {
        if (r != null && Build.VERSION.SDK_INT >= 34) {
            try { return r.getSentFromPackage(); } catch (Throwable ignored) {}
        }
        return null;
    }

    void publish(String kind, JSONObject data) {
        EcosystemEvents.Event ev = new EcosystemEvents.Event(EcosystemAuthBroker.PKG_SEVZ, kind, data, System.currentTimeMillis());
        String json = ev.encode();
        for (String peer : EcosystemEvents.APPS) {
            if (EcosystemAuthBroker.PKG_SEVZ.equals(peer)) continue;
            if (!peerPinned(ctx, peer)) continue;
            Intent i = new Intent(EcosystemEvents.ACTION_EVENT);
            i.setPackage(peer);
            i.putExtra(EcosystemEvents.EXTRA_EVENT, json);
            i.putExtra(EcosystemEvents.EXTRA_FROM, EcosystemAuthBroker.PKG_SEVZ);
            try { ctx.sendBroadcast(i, EcosystemAuthBroker.PERMISSION); } catch (Throwable ignored) {}
        }
    }

    void memoryFact(String text) {
        if (text == null || text.trim().isEmpty()) return;
        try { publish(EcosystemEvents.MEMORY_FACT, new JSONObject().put("text", EcosystemEvents.clip(text, 600))); }
        catch (Exception ignored) {}
    }

    void itemDeleted(String kind, String name) {
        try { publish(EcosystemEvents.ITEM_DELETED, new JSONObject().put("kind", kind).put("name", name)); }
        catch (Exception ignored) {}
    }

    void status(String text) {
        try { publish(EcosystemEvents.STATUS, new JSONObject().put("text", EcosystemEvents.clip(text, 240))); }
        catch (Exception ignored) {}
    }

    /** Zero-reauth context handoff to SourceBots or Great Source AI. */
    boolean handoffTo(String targetPkg, String chatId, String title, String summary) {
        if (!peerPinned(ctx, targetPkg)) return false;
        EcosystemEvents.Handoff h = new EcosystemEvents.Handoff(
                EcosystemAuthBroker.PKG_SEVZ, chatId, title, summary,
                System.currentTimeMillis(), System.currentTimeMillis());
        Intent i = new Intent(EcosystemEvents.ACTION_HANDOFF);
        i.setPackage(targetPkg);
        i.putExtra(EcosystemEvents.EXTRA_HANDOFF, h.encode());
        i.putExtra(EcosystemEvents.EXTRA_FROM, EcosystemAuthBroker.PKG_SEVZ);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(i);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    void onIncoming(String json, String verifiedSender) {
        if (verifiedSender == null || !peerPinned(ctx, verifiedSender)) return;
        EcosystemEvents.Event ev = EcosystemEvents.decodeEvent(json, verifiedSender, System.currentTimeMillis());
        if (ev == null) return;
        String summary = EcosystemEvents.summarize(ev);
        synchronized (recent) {
            recent.add(0, summary);
            while (recent.size() > 50) recent.remove(recent.size() - 1);
        }
        if (EcosystemEvents.MEMORY_FACT.equals(ev.kind)) {
            String txt = ev.data.optString("text", "").trim();
            if (!txt.isEmpty()) {
                new Thread(() -> UniversalMemoryStore.get(ctx).append(ev.from, "ecosystem", txt), "sevz-eco-mem").start();
            }
        }
        for (Listener l : listeners) {
            try { l.onEvent(ev, summary); } catch (Throwable ignored) {}
        }
    }
}
