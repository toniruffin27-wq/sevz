package com.sourceai.sevz;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Fires a reminder notification scheduled with AlarmManager. */
public class ReminderReceiver extends BroadcastReceiver {
    static final String CH = "sevz_reminders";
    @Override public void onReceive(Context c, Intent i) {
        S.init(c);
        String text = i.getStringExtra("text");
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(CH, "Reminders", NotificationManager.IMPORTANCE_HIGH));
        PendingIntent open = PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(c, CH).setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle("Sevz reminder").setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open).setAutoCancel(true).build();
        try { nm.notify((int) (System.currentTimeMillis() & 0xffffff), n); S.t("reminder fired: " + text); } catch (SecurityException e) { S.t("reminder: no notification permission"); }
    }
}
