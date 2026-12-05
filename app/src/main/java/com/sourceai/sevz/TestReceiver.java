package com.sourceai.sevz;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Test builds only (disabled in release): lets adb feed the background service an utterance without opening Sevz. */
public class TestReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (!BuildConfig.TEST_HOOKS) return;
        S.init(c);
        String u = i.getStringExtra("utter");
        ListenService s = ListenService.inst;
        S.t("testreceiver utter=" + u + " service=" + (s != null));
        if (u != null && s != null) new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> s.utterance(u));
        String mock = i.getStringExtra("mock");
        if (mock != null && s != null) try { s.brain.mock = new Brain.MockModel(new org.json.JSONArray(mock)); S.t("testreceiver: service brain mocked"); } catch (Exception e) { S.t("mock failed " + e); }
        String sim = i.getStringExtra("speechsim");
        if (sim != null && s != null) new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> s.speechSim(sim));
    }
}
