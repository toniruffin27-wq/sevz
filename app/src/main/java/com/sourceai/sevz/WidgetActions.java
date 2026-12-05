package com.sourceai.sevz;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Mute / Stop buttons on the widget. */
public class WidgetActions extends BroadcastReceiver {
    static final String MUTE = "com.sourceai.sevz.W_MUTE", STOP = "com.sourceai.sevz.W_STOP";
    @Override public void onReceive(Context c, Intent i) {
        S.init(c);
        ListenService s = ListenService.inst;
        if (MUTE.equals(i.getAction())) { if (s != null) s.toggleMute(); S.t("widget: mute -> " + ListenService.muted); }
        else if (STOP.equals(i.getAction())) {
            S.t("widget: STOP");
            if (s != null) s.stopNow();
            MainActivity a = MainActivity.inst; if (a != null) a.runOnUiThread(a::stopEverything);
            S.p().edit().putBoolean("keepListening", false).apply();
            ListenService.stop(c);
        }
        SevzWidget.refresh(c);
    }
}
