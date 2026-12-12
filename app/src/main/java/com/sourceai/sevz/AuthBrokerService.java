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
import java.util.Set;

/**
 * 0.1.27 Streamline auth broker as a real bound service. Only apps holding the signature-level
 * com.sourceai.permission.ECOSYSTEM_AUTH can bind (manifest), and every call re-checks the caller's UID,
 * package and signing-certificate SHA-256 against Sevz's own release certificate (the shared suite key).
 * Tokens are process-lifetime: the manual Lock or a process kill revokes them all.
 *
 * Protocol (raw Binder, interface descriptor {@link #DESCRIPTOR}):
 *   1 ISSUE   in: String csvScopes            out: String token ("" when locked / untrusted / unknown scope)
 *   2 CHECK   in: String token, scope, action  out: String ALLOW | NEEDS_ONE_CONFIRMATION | DENY
 *   3 CONFIRM in: String scope, action         out: String OK (records Kate's one confirmation given in the calling app's UI)
 *   4 STATUS  in: -                            out: String UNLOCKED | LOCKED
 */
public class AuthBrokerService extends Service {
    public static final String DESCRIPTOR = "com.sourceai.sevz.IEcosystemAuth";
    public static final String ACTION = "com.sourceai.action.ECOSYSTEM_AUTH";
    static final int ISSUE = IBinder.FIRST_CALL_TRANSACTION, CHECK = ISSUE + 1, CONFIRM = ISSUE + 2, STATUS = ISSUE + 3;

    static Set<String> ownCerts(Context c) {
        Set<String> out = new HashSet<>();
        for (byte[] b : certs(c.getPackageManager(), c.getPackageName())) out.add(EcosystemAuthBroker.sha256Hex(b));
        return out;
    }
    static EcosystemAuthBroker broker(Context c) { return EcosystemAuthBroker.shared(ownCerts(c)); }

    @SuppressWarnings("deprecation")
    static java.util.List<byte[]> certs(PackageManager pm, String pkg) {
        try {
            Signature[] sig;
            if (Build.VERSION.SDK_INT >= 28) {
                PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
                sig = pi.signingInfo == null ? null : (pi.signingInfo.hasMultipleSigners() ? pi.signingInfo.getApkContentsSigners() : pi.signingInfo.getSigningCertificateHistory());
            } else sig = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures;
            if (sig == null) return Collections.emptyList();
            java.util.List<byte[]> l = new java.util.ArrayList<>(); for (Signature s : sig) l.add(s.toByteArray()); return l;
        } catch (Exception e) { return Collections.emptyList(); }
    }

    private final Binder binder = new Binder() {
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws android.os.RemoteException {
            if (code == INTERFACE_TRANSACTION) { reply.writeString(DESCRIPTOR); return true; }
            if (code < ISSUE || code > STATUS) return super.onTransact(code, data, reply, flags);
            data.enforceInterface(DESCRIPTOR);
            int uid = Binder.getCallingUid();
            PackageManager pm = getPackageManager();
            String[] pkgs = pm.getPackagesForUid(uid);
            String caller = null; byte[] cert = null;
            if (pkgs != null) for (String p : pkgs) { if (!EcosystemAuthBroker.PACKAGES.contains(p)) continue; java.util.List<byte[]> cs = certs(pm, p); if (!cs.isEmpty()) { caller = p; cert = cs.get(cs.size() - 1); break; } }
            EcosystemAuthBroker b = broker(AuthBrokerService.this);
            String out;
            switch (code) {
                case ISSUE: {
                    String csv = data.readString();
                    EcosystemAuthBroker.Token t = b.issue(caller, cert, csv == null ? null : new HashSet<>(Arrays.asList(csv.split(","))));
                    out = t == null ? "" : t.value; break;
                }
                case CHECK: { String tok = data.readString(), scope = data.readString(), act = data.readString();
                    out = (caller == null || !b.callerTrusted(caller, cert)) ? "DENY" : b.check(tok, scope, act).name(); break; }
                case CONFIRM: { String scope = data.readString(), act = data.readString();
                    if (caller != null && b.callerTrusted(caller, cert) && ProcessSession.isUnlocked()) { b.confirm(scope, act); out = "OK"; } else out = "DENY"; break; }
                default: out = ProcessSession.isUnlocked() ? "UNLOCKED" : "LOCKED";
            }
            reply.writeNoException(); reply.writeString(out); return true;
        }
    };

    @Override public IBinder onBind(Intent intent) { S.init(this); return binder; }
}
