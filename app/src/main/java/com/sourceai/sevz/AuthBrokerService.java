package com.sourceai.sevz;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Binder;
import android.os.Build;
import android.os.IBinder;
import android.os.Parcel;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

/**
 * Streamline auth broker as a bound service (0.1.27; 0.1.29 pinned-certificate control plane).
 *
 * 0.1.29: the service is exported WITHOUT android:permission, because SourceBots is signed with a different
 * key and could never hold the signature-level com.sourceai.permission.ECOSYSTEM_AUTH (Android would refuse
 * the bind). Instead EVERY Binder call is verified in code: Binder.getCallingUid() -> PackageManager package
 * names for that UID -> the package must be one of EcosystemAuthBroker.PINNED -> its current signing
 * certificate (GET_SIGNING_CERTIFICATES, exactly one signer) must hash (SHA-256) to that package's pin.
 * Anything else gets DENY / empty results, unconditionally. The signature permission stays declared for
 * same-key apps (Sevz + Great Source AI).
 *
 * Protocol (raw Binder, interface descriptor {@link #DESCRIPTOR}):
 *   1 ISSUE      in: String csvScopes                 out: token ("" when locked / untrusted / unknown scope)
 *   2 CHECK      in: token, scope, action              out: ALLOW | NEEDS_ONE_CONFIRMATION | DENY
 *   3 CONFIRM    in: scope, action                     out: OK | DENY
 *   4 STATUS     in: -                                 out: UNLOCKED | LOCKED
 *   5 MEM_APPEND in: token, role, text                 out: row id ("" when denied)  [scope memory:append]
 *   6 MEM_SEARCH in: token, query, int limit           out: JSON array [{id,app,role,text,ts,score}] [scope memory:read]
 *   7 MEM_RECENT in: token, int limit                  out: JSON array                            [scope memory:read]
 *   8 WHOAMI     in: -                                 out: verified caller package or "" (debug aid for the other apps)
 * Shared-memory rows are attributed to the VERIFIED caller package, never to a name the caller sends.
 */
public class AuthBrokerService extends Service {
    public static final String DESCRIPTOR = "com.sourceai.sevz.IEcosystemAuth";
    public static final String ACTION = "com.sourceai.action.ECOSYSTEM_AUTH";
    static final int ISSUE = IBinder.FIRST_CALL_TRANSACTION, CHECK = ISSUE + 1, CONFIRM = ISSUE + 2, STATUS = ISSUE + 3,
            MEM_APPEND = ISSUE + 4, MEM_SEARCH = ISSUE + 5, MEM_RECENT = ISSUE + 6, WHOAMI = ISSUE + 7;

    static EcosystemAuthBroker broker(Context c) { return EcosystemAuthBroker.shared(); }

    /** All current signers of a package (DER bytes). */
    @SuppressWarnings("deprecation")
    static List<byte[]> certs(PackageManager pm, String pkg) {
        try {
            Signature[] sig;
            if (Build.VERSION.SDK_INT >= 28) {
                PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
                if (pi.signingInfo == null) return Collections.emptyList();
                if (pi.signingInfo.hasMultipleSigners()) sig = pi.signingInfo.getApkContentsSigners();
                else { Signature[] h = pi.signingInfo.getSigningCertificateHistory(); sig = h == null || h.length == 0 ? null : new Signature[]{h[h.length - 1]}; }   // current signer = last in rotation history
            } else sig = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures;
            if (sig == null) return Collections.emptyList();
            List<byte[]> l = new java.util.ArrayList<>(); for (Signature s : sig) l.add(s.toByteArray()); return l;
        } catch (Exception e) { return Collections.emptyList(); }
    }
    /** The verified pinned package for a UID, or null. Exactly one current signer, exact SHA-256 pin. */
    static String verifiedCaller(PackageManager pm, int uid) {
        String[] pkgs = pm.getPackagesForUid(uid);
        if (pkgs == null) return null;
        for (String p : pkgs) {
            if (!EcosystemAuthBroker.PINNED.containsKey(p)) continue;
            List<byte[]> cs = certs(pm, p);
            if (cs.size() == 1 && EcosystemAuthBroker.pinned(p, EcosystemAuthBroker.sha256Hex(cs.get(0)))) return p;
        }
        return null;
    }
    static byte[] verifiedCert(PackageManager pm, String pkg) { List<byte[]> cs = certs(pm, pkg); return cs.size() == 1 ? cs.get(0) : null; }

    private final Binder binder = new Binder() {
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws android.os.RemoteException {
            if (code == INTERFACE_TRANSACTION) { reply.writeString(DESCRIPTOR); return true; }
            if (code < ISSUE || code > WHOAMI) return super.onTransact(code, data, reply, flags);
            data.enforceInterface(DESCRIPTOR);
            PackageManager pm = getPackageManager();
            String caller = verifiedCaller(pm, Binder.getCallingUid());           // re-verified on EVERY call
            byte[] cert = caller == null ? null : verifiedCert(pm, caller);
            boolean trusted = caller != null && cert != null;
            EcosystemAuthBroker b = broker(AuthBrokerService.this);
            String out;
            long id = Binder.clearCallingIdentity();
            try {
                switch (code) {
                    case ISSUE: {
                        String csv = data.readString();
                        EcosystemAuthBroker.Token t = trusted ? b.issue(caller, cert, csv == null ? null : new HashSet<>(Arrays.asList(csv.split(",")))) : null;
                        out = t == null ? "" : t.value; break;
                    }
                    case CHECK: { String tok = data.readString(), scope = data.readString(), act = data.readString();
                        out = trusted && b.callerTrusted(caller, cert) ? b.check(tok, scope, act).name() : "DENY"; break; }
                    case CONFIRM: { String scope = data.readString(), act = data.readString();
                        if (trusted && b.callerTrusted(caller, cert) && ProcessSession.isUnlocked()) { b.confirm(scope, act); out = "OK"; } else out = "DENY"; break; }
                    case MEM_APPEND: { String tok = data.readString(), role = data.readString(), text = data.readString();
                        if (trusted && b.check(tok, "memory:append", "append") == EcosystemAuthBroker.Decision.ALLOW) { long row = UniversalMemoryStore.get(AuthBrokerService.this).append(caller, role, text); out = row < 0 ? "" : String.valueOf(row); }
                        else out = ""; break; }
                    case MEM_SEARCH: { String tok = data.readString(), q = data.readString(); int lim = data.readInt();
                        out = trusted && b.check(tok, "memory:read", "search") == EcosystemAuthBroker.Decision.ALLOW ? UniversalMemoryStore.toJson(UniversalMemoryStore.get(AuthBrokerService.this).search(q, lim)) : "[]"; break; }
                    case MEM_RECENT: { String tok = data.readString(); int lim = data.readInt();
                        out = trusted && b.check(tok, "memory:read", "recent") == EcosystemAuthBroker.Decision.ALLOW ? UniversalMemoryStore.toJson(UniversalMemoryStore.get(AuthBrokerService.this).recent(lim)) : "[]"; break; }
                    case WHOAMI: out = trusted ? caller : ""; break;
                    default: out = ProcessSession.isUnlocked() ? "UNLOCKED" : "LOCKED";
                }
            } finally { Binder.restoreCallingIdentity(id); }
            reply.writeNoException(); reply.writeString(out); return true;
        }
    };

    @Override public IBinder onBind(Intent intent) { S.init(this); return binder; }
}
