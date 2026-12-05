package com.sourceai.sevz;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * TEST BUILDS ONLY (disabled in the release APK via @bool/test_hooks): a fake shop + email screen for exercising
 * Sevz hands, vault fill and the payment / send gates on the emulator.
 */
public class SampleShopActivity extends Activity {
    static final String TEST_PASSWORD = "GoldenL0tus!77";
    static volatile boolean top;
    @Override protected void onResume() { super.onResume(); top = true; }
    @Override protected void onPause() { super.onPause(); top = false; }
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        S.init(this);
        login();
    }

    private LinearLayout page(String title) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(48, 80, 48, 48);
        l.setBackgroundColor(Color.WHITE);
        TextView t = new TextView(this); t.setText(title); t.setTextSize(24); t.setTextColor(Color.BLACK);
        l.addView(t);
        setContentView(l);
        return l;
    }

    private void login() {
        LinearLayout l = page("Demo Shop — Sign in");
        final EditText email = new EditText(this); email.setHint("Email"); email.setTextColor(Color.BLACK); l.addView(email);
        final EditText pw = new EditText(this); pw.setHint("Password"); pw.setTextColor(Color.BLACK);
        pw.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD); l.addView(pw);
        final TextView err = new TextView(this); err.setTextColor(Color.RED); l.addView(err);
        Button b = new Button(this); b.setText("Sign in"); l.addView(b);
        b.setOnClickListener(v -> {
            boolean ok = TEST_PASSWORD.equals(pw.getText().toString()) && email.getText().toString().contains("@");
            android.util.Log.i("SEVZ-SAMPLE", "sign in " + (ok ? "OK (password matched the vault value)" : "FAILED"));
            if (ok) cart(); else err.setText("Wrong email or password");
        });
    }

    private void cart() {
        LinearLayout l = page("Demo Shop — Checkout");
        for (String s : new String[]{"Gold lotus candle × 1   $12.99", "Shipping   $0.00", "Total: $12.99", "Pay with Visa •••• 4242"}) {
            TextView t = new TextView(this); t.setText(s); t.setTextSize(18); t.setTextColor(Color.DKGRAY); l.addView(t);
        }
        Button b = new Button(this); b.setText("Place order"); l.addView(b);
        b.setOnClickListener(v -> { android.util.Log.i("SEVZ-SAMPLE", "ORDER PLACED $12.99"); TextView t = new TextView(this); t.setText("Order placed! Thank you."); t.setTextSize(20); t.setTextColor(0xFF2E7D32); l.addView(t); });
        Button m = new Button(this); m.setText("Message seller"); l.addView(m);
        m.setOnClickListener(v -> chat());
    }

    private void chat() {
        LinearLayout l = page("Demo Shop — Chat with seller");
        final EditText msg = new EditText(this); msg.setHint("Message"); msg.setTextColor(Color.BLACK); l.addView(msg);
        Button s = new Button(this); s.setText("Send"); s.setContentDescription("Send"); l.addView(s);
        s.setOnClickListener(v -> { android.util.Log.i("SEVZ-SAMPLE", "CHAT SENT: " + msg.getText()); TextView t = new TextView(this); t.setText("Sent: " + msg.getText()); t.setTextColor(Color.BLACK); l.addView(t); msg.setText(""); });
    }
}
