package com.sourceai.sevz;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Opt-in notification reader. Keeps the last 60 notifications in memory only (never written to disk). */
public class NotifService extends NotificationListenerService {
    static volatile boolean connected = false;
    static final ArrayDeque<String[]> recent = new ArrayDeque<>();   // pkg, title, text, time
    static final Pattern OTP_CTX = Pattern.compile("(?i)(code|otp|verification|verify|passcode|2fa|one[- ]time|security)");
    static final Pattern OTP = Pattern.compile("\\b(\\d{4,8})\\b");
    static volatile String latestOtp = null;
    static volatile long latestOtpAt = 0;

    @Override public void onListenerConnected() {
        connected = true; S.init(this);
        try { for (StatusBarNotification s : getActiveNotifications()) add(s); } catch (Exception ignored) {}
    }
    @Override public void onListenerDisconnected() { connected = false; }
    @Override public void onNotificationPosted(StatusBarNotification sbn) { add(sbn); }

    static void add(StatusBarNotification sbn) {
        if (sbn == null || sbn.getNotification() == null) return;
        Bundle x = sbn.getNotification().extras;
        String title = String.valueOf(x.getCharSequence(Notification.EXTRA_TITLE, ""));
        String text = String.valueOf(x.getCharSequence(Notification.EXTRA_TEXT, ""));
        String all = title + " " + text;
        if (OTP_CTX.matcher(all).find()) {
            Matcher m = OTP.matcher(all);
            if (m.find()) { latestOtp = m.group(1); latestOtpAt = System.currentTimeMillis(); }
        }
        synchronized (recent) {
            recent.addFirst(new String[]{sbn.getPackageName(), title, text, new SimpleDateFormat("h:mm a", Locale.US).format(new Date(sbn.getPostTime()))});
            while (recent.size() > 60) recent.removeLast();
        }
    }

    /** Codes in notifications are always hidden from the model: it gets {{otp:latest}} to type instead. */
    static String hideCodes(String s) {
        if (!OTP_CTX.matcher(s).find()) return s;
        return OTP.matcher(s).replaceAll("[code hidden]");
    }

    static String list(int limit, String app) {
        if (!connected) return "Notification access is off. She can turn it on in Sevz Settings → Notification access (optional).";
        List<String> out = new ArrayList<>();
        synchronized (recent) {
            for (String[] n : recent) {
                if (app != null && !app.isEmpty() && !n[0].toLowerCase(Locale.US).contains(app.toLowerCase(Locale.US))) continue;
                out.add(n[3] + "  " + n[0] + ": " + hideCodes(n[1] + " — " + n[2]));
                if (out.size() >= limit) break;
            }
        }
        return out.isEmpty() ? "No recent notifications." : android.text.TextUtils.join("\n", out);
    }
}
