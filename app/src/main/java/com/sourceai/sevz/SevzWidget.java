package com.sourceai.sevz;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** Home-screen status widget: Listening / Muted / Private mode, last reply, and Talk / Mute / Stop. */
public class SevzWidget extends AppWidgetProvider {
    static final String TALK = "com.sourceai.sevz.TALK";

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { S.init(c); refresh(c); }

    static PendingIntent talkIntent(Context c) {
        Intent i = new Intent(c, MainActivity.class).setAction(TALK).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(c, 10, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
    static PendingIntent action(Context c, String a, int rc) {
        return PendingIntent.getBroadcast(c, rc, new Intent(c, WidgetActions.class).setAction(a), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static String statusText() {
        if (S.privateMode()) return "🔒 Private mode: no internet, simple commands only";
        if (!ListenService.running()) return ListenService.wanted() ? "Paused — tap to resume" : "Not listening · tap Talk";
        return ListenService.muted ? "Muted · tap Unmute" : "● Listening · say \"Sevz …\"";
    }

    /** Redraws every Sevz widget (status widget and the 1x1 Talk widget). Safe to call from anywhere. */
    static void refresh(Context c) {
        try {
            c = c.getApplicationContext(); S.init(c);
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            int[] ids = m.getAppWidgetIds(new ComponentName(c, SevzWidget.class));
            String status = statusText(), reply = S.p().getString("lastReply", "");
            for (int id : ids) {
                RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_sevz);
                v.setTextViewText(R.id.w_status, status);
                v.setTextViewText(R.id.w_reply, reply.isEmpty() ? "" : "Sevz: " + reply);
                v.setTextViewText(R.id.w_mute, ListenService.muted ? "Unmute" : "Mute");
                v.setOnClickPendingIntent(R.id.w_talk, talkIntent(c));
                v.setOnClickPendingIntent(R.id.w_title, talkIntent(c));
                v.setOnClickPendingIntent(R.id.w_mute, action(c, WidgetActions.MUTE, 11));
                v.setOnClickPendingIntent(R.id.w_stop, action(c, WidgetActions.STOP, 12));
                m.updateAppWidget(id, v);
            }
            int[] t = m.getAppWidgetIds(new ComponentName(c, TalkWidget.class));
            for (int id : t) {
                RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_talk);
                v.setTextViewText(R.id.t_label, ListenService.running() ? (ListenService.muted ? "Muted" : "Listening") : ListenService.wanted() ? "Paused — tap to resume" : "Talk");
                v.setOnClickPendingIntent(R.id.t_root, talkIntent(c));
                v.setOnClickPendingIntent(R.id.t_icon, talkIntent(c));
                m.updateAppWidget(id, v);
            }
            S.t("widget refresh: " + ids.length + " status, " + t.length + " talk; status=" + status + "; reply=" + (reply.length() > 60 ? reply.substring(0, 60) : reply));
        } catch (Exception e) { S.t("widget refresh failed " + e); }
    }
}
