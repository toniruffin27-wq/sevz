package com.sourceai.sevz;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** 0.1.29: receives com.sourceai.sevz:/oauth2redirect, verifies state, exchanges the code (PKCE), then returns to Connectors. */
public class OAuthRedirectActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); S.init(this);
        final String uri = getIntent() == null || getIntent().getData() == null ? null : getIntent().getData().toString();
        new Thread(() -> {
            String msg = uri == null ? "No sign-in data arrived." : GoogleOAuth.complete(getApplicationContext(), uri);
            runOnUiThread(() -> {
                Ui.toast(this, msg);
                startActivity(new Intent(this, ConnectorsActivity.class).putExtra("oauthResult", msg).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                finish();
            });
        }, "sevz-oauth").start();
    }
}
