package com.sourceai.sevz;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;

import java.util.List;

/**
 * Her logins, added by her. Opens with her approval code by default (or fingerprint / screen lock if she picks
 * that). Passwords are never displayed here or anywhere else; the screen blocks screenshots.
 */
public class VaultActivity extends Activity {
    private LinearLayout l;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        S.init(this);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
    }

    @Override protected void onResume() {
        super.onResume();
        if (Vault.unlocked()) build(); else unlock();
    }

    private AlertDialog.Builder dlg() { return new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert); }

    private void unlock() {
        l = Ui.page(this, "Vault");
        Ui.note(this, l, "Locked.");
        if (!Approvals.hasCode()) {
            Ui.note(this, l, "Set your approval code first (Command Center → Approval code). It unlocks the vault and approves actions.");
            Ui.btn(this, l, "Open Command Center", MainActivity.GOLD, v -> startActivity(new Intent(this, CommandCenterActivity.class)));
            return;
        }
        boolean bio = "biometric".equals(S.p().getString("vaultUnlock", "code")) && Build.VERSION.SDK_INT >= 28;
        if (bio) biometric(); else codePrompt();
    }

    private void codePrompt() {
        LinearLayout box = Gate.box(this);
        final EditText e = Ui.field(this, box, "Approval code", "", false, true);
        final android.widget.TextView err = Ui.note(this, box, Approvals.lockedForMs() > 0 ? "Approvals are locked for a few minutes (too many wrong codes)." : "");
        final AlertDialog d = dlg().setTitle("Unlock vault").setView(box).setPositiveButton("Unlock", null).setNegativeButton("Cancel", (x, w) -> finish()).setCancelable(false).create();
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String c = e.getText().toString(); e.setText("");
            if (Approvals.verify(c)) { Vault.unlockFor(5 * 60000); d.dismiss(); build(); }
            else err.setText(Approvals.lockedForMs() > 0 ? "Too many wrong codes. Locked for 15 minutes." : "That code isn't right.");
        }));
        d.show();
    }

    private void biometric() {
        if (Build.VERSION.SDK_INT < 28) { codePrompt(); return; }
        BiometricPrompt.Builder b = new BiometricPrompt.Builder(this).setTitle("Unlock Sevz vault");
        if (Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG | android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL);
        else b.setNegativeButton("Use approval code", getMainExecutor(), (d, w) -> codePrompt());
        b.build().authenticate(new CancellationSignal(), getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
            @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) { Vault.unlockFor(5 * 60000); build(); }
            @Override public void onAuthenticationError(int code, CharSequence msg) { codePrompt(); }
        });
    }

    private void build() {
        l = Ui.page(this, "Vault");
        Ui.note(this, l, "Encrypted on this phone with an Android Keystore key (AES-256-GCM). Sevz's AI never receives these passwords: it types a placeholder that is swapped for the real value on the phone at the moment of filling. Passwords are never shown, spoken or logged. Using a login the first time in an app needs your approval code.");
        List<String[]> es = Vault.entries();
        if (es.isEmpty()) Ui.note(this, l, "No logins saved yet.");
        for (String[] e : es) {
            Ui.btn(this, l, e[0] + (e[1].isEmpty() ? "" : "  ·  " + e[1]) + "  ·  password ••••••   [Remove]", MainActivity.PINK, v -> dlg().setTitle("Remove '" + e[0] + "' from the vault?")
                    .setPositiveButton("Remove", (d, w) -> { Vault.remove(e[0]); build(); }).setNegativeButton("Cancel", null).show());
        }
        Ui.btn(this, l, "+ Add a login", MainActivity.GOLD, v -> add());
        Ui.h(this, l, "Unlock with");
        boolean bio = "biometric".equals(S.p().getString("vaultUnlock", "code"));
        Ui.btn(this, l, (bio ? "○" : "●") + " Approval code (default: one code for everything)", MainActivity.GOLD, v -> { S.p().edit().putString("vaultUnlock", "code").apply(); build(); });
        if (Build.VERSION.SDK_INT >= 28) Ui.btn(this, l, (bio ? "●" : "○") + " Fingerprint / screen lock", MainActivity.GOLD, v -> { S.p().edit().putString("vaultUnlock", "biometric").apply(); build(); });
        Ui.btn(this, l, "Lock now", 0xFF3FE0FF, v -> { Vault.lock(); finish(); });
    }

    private void add() {
        LinearLayout box = Gate.box(this);
        final EditText label = Ui.field(this, box, "Name, e.g. Wells Fargo", "", false, false);
        final EditText app = Ui.field(this, box, "App or website (optional), e.g. com.wf.wellsfargomobile", "", false, false);
        final EditText user = Ui.field(this, box, "Username or email", "", false, false);
        final EditText pass = Ui.field(this, box, "Password", "", false, true);
        dlg().setTitle("Add a login").setView(box).setPositiveButton("Save", (d, w) -> {
            try {
                if (label.getText().toString().trim().isEmpty()) return;
                Vault.put(label.getText().toString().trim(), app.getText().toString().trim(), user.getText().toString(), pass.getText().toString());
                pass.setText("");
                build();
            } catch (Exception e) { dlg().setMessage("Couldn't save: " + e.getMessage()).setPositiveButton("OK", null).show(); }
        }).setNegativeButton("Cancel", null).show();
    }
}
