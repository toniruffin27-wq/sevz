package com.sourceai.sevz;

import android.Manifest;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.StatFs;
import android.provider.AlarmClock;
import android.provider.CalendarContract;
import android.provider.ContactsContract;
import android.telephony.SmsManager;
import android.view.accessibility.AccessibilityNodeInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.FileOutputStream;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Every phone ability the model can call, its JSON schema, and the safety gate in front of each risky one. */
public final class Tools {
    private final Context c;
    JSONObject activeJob;
    Tools(Context c) { this.c = c.getApplicationContext(); }

    /** Tools whose results carry her content to the model: the UI tells her when these leave the phone. */
    static final java.util.Set<String> CONTENT = new java.util.HashSet<>(java.util.Arrays.asList(
            "read_file", "summarize_document", "read_screen", "read_notifications", "read_clipboard", "search_contacts", "list_files", "router"));

    // ---------------- schemas ----------------
    private static final Object[][] SPEC = {
        {"list_files", "List or search files on the phone by name, type and date (newest first).", "path:string:folder, default /sdcard", "query:string:part of the file name", "type:string:any|pdf|image|text|doc|audio|video|archive|folder", "modified_within_days:integer:only files changed in the last N days", "limit:integer:max results (default 40)"},
        {"read_manual", "Read Sevz's own bundled manual (Sevz-Manual-TabS11.md, Kate's Tab S11 Termux + proot-distro manual, all 22 sections plus the Sevz app appendix). Returns whole text, never cut. Use it whenever she asks about the manual or its sections.", "part*:string:toc | full | a section number like 1 | search words"},
        {"read_file", "Read a file: text files, PDFs (page count plus extractable text), image details (size, date, camera). Only when she asks about the file.", "path*:string:file path", "max_chars:integer:default 12000"},
        {"summarize_document", "Get a document's content so you can summarize it for her.", "path*:string:file path"},
        {"create_folder", "Create a folder.", "path*:string:folder path"},
        {"move_file", "Move a file or folder (she confirms on screen first).", "from*:string:source path", "to*:string:destination path or folder"},
        {"rename_file", "Rename a file (she confirms on screen first).", "path*:string:file path", "new_name*:string:new file name"},
        {"delete_file", "Move a file to Sevz Trash (never permanent; she confirms on screen first).", "path*:string:file path"},
        {"open_app", "Open an installed app by its name.", "name*:string:app name, e.g. Gmail"},
        {"set_alarm", "Set an alarm in the clock app.", "hour*:integer:0-23", "minute*:integer:0-59", "label:string:alarm label"},
        {"set_timer", "Start a countdown timer.", "seconds*:integer:length in seconds", "label:string:timer label"},
        {"set_reminder", "Schedule a reminder notification from Sevz.", "text*:string:what to remind her", "at:string:local time yyyy-MM-dd HH:mm", "in_minutes:integer:or minutes from now"},
        {"create_calendar_event", "Open a new calendar event pre-filled (her calendar app saves it).", "title*:string:title", "start*:string:local yyyy-MM-dd HH:mm", "end:string:local yyyy-MM-dd HH:mm", "location:string:place", "description:string:notes"},
        {"search_contacts", "Search her contacts by name, phone or email.", "query*:string:name or number"},
        {"draft_sms", "Open a text message draft for her to send herself.", "to*:string:phone number or contact name", "body*:string:message"},
        {"send_sms", "Send a text message. First time to a recipient she approves with her code; trusted recipients send after a 5-second cancel banner.", "to*:string:phone number or contact name", "body*:string:message"},
        {"send_email", "Send an email via Gmail (or her mail app). Same approval as send_sms.", "to*:string:email address", "subject*:string:subject", "body*:string:body"},
        {"send_message", "Press Send in a chat app (WhatsApp, Messages, etc.) after you have opened the chat with hands. Types the text into the message box first if given.", "app*:string:app name", "chat*:string:the person or group", "text*:string:the message"},
        {"call_number", "Open the dialer with a number ready; she presses call.", "number*:string:phone number or contact name"},
        {"open_url", "Open a web page in her browser.", "url*:string:https URL"},
        {"search_web", "Search the web programmatically (DuckDuckGo, safe search off). Returns top results with titles, snippets, and URLs.", "query*:string:search terms", "max_results:integer:default 5"},
        {"search_images", "Search for images on the web (DuckDuckGo, safe search off). Returns direct image URLs with titles.", "query*:string:search terms", "max_results:integer:default 10"},
        {"fetch_image", "Download an image from a URL and save it to Sevz's picture cache. Returns the picture name for viewing.", "url*:string:direct image URL"},
        {"web_search", "Search the web in her browser.", "query*:string:search terms"},
        {"flashlight", "Turn the flashlight on or off.", "on*:boolean:true for on"},
        {"device_info", "Battery level, charging, storage, phone model, Android version, network and time."},
        {"read_clipboard", "Read the text on her clipboard."},
        {"read_notifications", "Read her recent notifications (needs notification access). Codes are hidden.", "limit:integer:default 15", "app:string:filter by app package"},
        {"read_screen", "Read what's on screen as numbered elements (needs Sevz hands). Password fields never show their value."},
        {"tap", "Tap an element from read_screen (by number) or by its visible text. Pay/send/submit buttons are gated.", "element:integer:element number", "text:string:visible text"},
        {"type_text", "Type into a text field. For logins type {{vault:LABEL.username}} / {{vault:LABEL.password}}; for a 2FA code type {{otp:latest}}. Never ask her for passwords.", "element:integer:field number from read_screen", "field:string:or the field's hint/label, e.g. Email or Password (default: focused field)", "text*:string:text or placeholder"},
        {"scroll", "Scroll the screen.", "direction*:string:down|up"},
        {"back", "Press Back."},
        {"home", "Go to the home screen."},
        {"wait", "Wait for a screen to load.", "seconds*:integer:1-30"},
        {"list_logins", "List the saved logins in her vault (labels and apps only; never passwords)."},
        {"get_2fa_code", "Get the latest 2FA code from her notifications as a placeholder to type (only if she enabled it)."},
        {"checkout_checkpoint", "REQUIRED before tapping any final pay / place order / buy button. Shows her merchant, items, total and payment method for approval.", "merchant*:string:store or biller", "items*:string:what is being bought or paid", "total*:number:total amount", "currency:string:default USD", "payment_method*:string:card or account shown on screen", "payee:string:who receives the money (default merchant)", "app:string:app or website used"},
        {"request_approval", "Ask her approval for another sensitive action (e.g. opening a banking account screen). First time needs her code; then trusted.", "action_type*:string:e.g. check balance", "app*:string:app or company", "payee:string:person/account involved", "summary*:string:what you will do"},
        {"set_voice", "Switch the speaking voice.", "preset*:string:gentleman|lady"},
        {"router", "Her home router (only if she turned on Router & home network access and she is on her Home Wi-Fi; 192.168.x.x addresses only). action gateway = find the router address; status/get = read a router page (read-only); change = any change (form submit, settings, reboot): she must approve with her code first and sees exactly what will change.", "action*:string:gateway|status|get|change", "ip:string:192.168.x.x address", "port:integer:default 80", "path:string:page path, e.g. /status", "method:string:for change: POST|PUT", "body:string:for change: form data", "description:string:for change: plain words for exactly what will change"},
    };

    /** Release: tools for features not yet verified on the emulator are hidden (not offered to the model, refused if called). */
    static boolean hidden(String name) {
        switch (name) {
            case "read_screen": case "tap": case "type_text": case "scroll": case "back": case "home": return !S.on(S.V_HANDS);
            case "list_logins": return !S.on(S.V_VAULT) || !S.on(S.V_HANDS);
            case "get_2fa_code": return !S.on(S.V_OTP);
            case "checkout_checkpoint": case "request_approval": return !S.on(S.V_PAY);
            case "send_message": return !S.on(S.V_SEND_INAPP) || !S.on(S.V_HANDS);
            case "send_sms": case "send_email": return !S.on(S.V_SMS_EMAIL);
            case "set_voice": return !S.on(S.V_SET_VOICE);
            case "router": return !S.on(S.V_ROUTER);
            default: return false;
        }
    }

    static JSONArray openAiTools() {
        JSONArray a = new JSONArray();
        try {
            for (Object[] t : SPEC) {
                if (hidden((String) t[0])) continue;
                JSONObject props = new JSONObject(); JSONArray req = new JSONArray();
                for (int i = 2; i < t.length; i++) {
                    String[] p = ((String) t[i]).split(":", 3);
                    String name = p[0]; boolean r = name.endsWith("*"); if (r) name = name.substring(0, name.length() - 1);
                    props.put(name, new JSONObject().put("type", p[1]).put("description", p[2]));
                    if (r) req.put(name);
                }
                JSONObject params = new JSONObject().put("type", "object").put("properties", props);
                if (req.length() > 0) params.put("required", req);
                a.put(new JSONObject().put("type", "function").put("function", new JSONObject().put("name", t[0]).put("description", t[1]).put("parameters", params)));
            }
        } catch (Exception ignored) {}
        return a;
    }

    /** Compact list for the JSON-action fallback prompt. */
    static String promptList() {
        StringBuilder sb = new StringBuilder();
        for (Object[] t : SPEC) {
            if (hidden((String) t[0])) continue;
            sb.append("- ").append(t[0]).append('(');
            for (int i = 2; i < t.length; i++) { String[] p = ((String) t[i]).split(":", 3); sb.append(i > 2 ? ", " : "").append(p[0]).append(':').append(p[1]); }
            sb.append("): ").append(t[1]).append('\n');
        }
        return sb.toString();
    }

    // ---------------- execution ----------------
    String run(String name, JSONObject a) {
        if (hidden(name)) return Honesty.NOT_ON + ": " + Honesty.feature(name) + " isn't switched on in this version of Sevz. Nothing was done. Tell her plainly: \"that's not switched on in this version\".";
        try { return exec(name, a == null ? new JSONObject() : a); }
        catch (SecurityException e) { return "Android refused (permission missing): " + e.getMessage(); }
        catch (Exception e) { return "Error in " + name + ": " + e.getMessage(); }
    }

    /** Android blocks apps from opening screens while they are in the background, unless "Appear on top" is allowed. */
    static class BackgroundBlocked extends RuntimeException { BackgroundBlocked() { super(BG_MSG); } }
    static final String BG_MSG = "I can't open apps while you're in another app until you allow \"Appear on top\" for Sevz (Settings → Keep listening in other apps → Appear on top).";
    static boolean inForeground() { return MainActivity.resumed || SettingsActivity.visible; }
    static boolean canStartFromBackground(Context c) { return inForeground() || android.provider.Settings.canDrawOverlays(c); }

    private void start(Intent i) {
        if (!canStartFromBackground(c)) { S.t("background start blocked (no Appear on top): " + i); throw new BackgroundBlocked(); }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); c.startActivity(i);
    }

    String launch(Intent li, String pkg, String name) {
        try { start(li); } catch (BackgroundBlocked b) { return BG_MSG; }
        HandsService.targetPkg = pkg;
        S.t("tool open_app " + pkg);
        return "Opened " + Character.toUpperCase(name.charAt(0)) + name.substring(1) + ".";
    }

    /** Android doesn't let ordinary apps switch Battery saver; open its settings screen instead. */
    String batterySaverSettings() {
        Intent i = new Intent(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS);
        if (i.resolveActivity(c.getPackageManager()) == null) i = new Intent(Intent.ACTION_POWER_USAGE_SUMMARY);
        try { start(i); } catch (BackgroundBlocked b) { return BG_MSG; }
        S.t("local: opened battery saver settings");
        return "I've opened the Battery saver settings for you. Android doesn't let apps flip power saving themselves, so tap the switch there."
                + (S.on(S.V_HANDS) ? " (With Sevz hands on, I can tap it for you.)" : "");
    }
    private Integer optInt(JSONObject a, String k) { return a.has(k) && !a.isNull(k) ? a.optInt(k) : null; }

    private String exec(String n, JSONObject a) throws Exception {
        switch (n) {
            case "list_files": return FileTools.list(a.optString("path"), a.optString("query"), a.optString("type"), a.optInt("modified_within_days", 0), a.optInt("limit", 40), false);
            case "read_manual": return Manual.read(c, a.optString("part"));
            case "read_file": return FileTools.read(a.optString("path"), a.optInt("max_chars", 12000));
            case "summarize_document": return "Summarize this for her plainly:\n" + FileTools.read(a.optString("path"), 15000);
            case "create_folder": return FileTools.mkdir(a.optString("path"));
            case "move_file": case "rename_file": {
                String from = a.optString(n.equals("move_file") ? "from" : "path");
                String to = n.equals("move_file") ? a.optString("to") : new java.io.File(FileTools.resolve(from).getParentFile(), a.optString("new_name")).getAbsolutePath();
                if (!FileTools.exists(from)) return "No such file: " + from;
                boolean over = FileTools.destExists(from, to);
                if (!Gate.confirm(n.equals("move_file") ? "Move file?" : "Rename file?", FileTools.rel(FileTools.resolve(from)) + "\n→ " + FileTools.destOf(from, to), over ? "Replace" : "Yes"))
                    return "She declined; nothing was changed.";
                return FileTools.move(from, to, over);
            }
            case "delete_file": {
                String p = a.optString("path");
                if (!FileTools.exists(p)) return "No such file: " + p;
                if (!Gate.confirm("Delete file?", FileTools.rel(FileTools.resolve(p)) + "\n\nIt goes to the Sevz Trash folder (not permanently deleted).", "Move to Trash"))
                    return "She declined; the file was not touched.";
                return FileTools.toTrash(p);
            }
            case "open_app": return openApp(a.optString("name"));
            case "set_alarm": {
                Intent i = new Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, a.optInt("hour")).putExtra(AlarmClock.EXTRA_MINUTES, a.optInt("minute"))
                        .putExtra(AlarmClock.EXTRA_SKIP_UI, true);
                if (!a.optString("label").isEmpty()) i.putExtra(AlarmClock.EXTRA_MESSAGE, a.optString("label"));
                if (i.resolveActivity(c.getPackageManager()) == null) return "No clock app on this phone accepts alarms.";
                start(i); S.t("tool set_alarm intent fired " + a.optInt("hour") + ":" + a.optInt("minute"));
                return String.format(Locale.US, "Alarm set for %02d:%02d%s (sent to the clock app).", a.optInt("hour"), a.optInt("minute"), a.optString("label").isEmpty() ? "" : " — " + a.optString("label"));
            }
            case "set_timer": {
                Intent i = new Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, a.optInt("seconds")).putExtra(AlarmClock.EXTRA_SKIP_UI, true);
                if (!a.optString("label").isEmpty()) i.putExtra(AlarmClock.EXTRA_MESSAGE, a.optString("label"));
                if (i.resolveActivity(c.getPackageManager()) == null) return "No clock app on this phone accepts timers.";
                start(i); S.t("tool set_timer intent fired " + a.optInt("seconds"));
                return "Timer started for " + a.optInt("seconds") + " seconds.";
            }
            case "set_reminder": return reminder(a);
            case "create_calendar_event": {
                SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
                long st = f.parse(a.optString("start")).getTime();
                long en = a.optString("end").isEmpty() ? st + 3600000 : f.parse(a.optString("end")).getTime();
                Intent i = new Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
                        .putExtra(CalendarContract.Events.TITLE, a.optString("title")).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, st)
                        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, en).putExtra(CalendarContract.Events.EVENT_LOCATION, a.optString("location"))
                        .putExtra(CalendarContract.Events.DESCRIPTION, a.optString("description"));
                if (i.resolveActivity(c.getPackageManager()) == null) return "No calendar app on this phone accepts new events.";
                start(i);
                return "Opened a new calendar event '" + a.optString("title") + "' pre-filled; it's saved when she taps Save in her calendar app.";
            }
            case "search_contacts": return contacts(a.optString("query"));
            case "draft_sms": {
                Intent i = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number(a.optString("to"))))).putExtra("sms_body", a.optString("body"));
                if (i.resolveActivity(c.getPackageManager()) == null) return "No texting app on this device (Wi-Fi tablets usually can't send SMS).";
                start(i); return "Opened a text draft to " + a.optString("to") + ". She taps Send herself.";
            }
            case "send_sms": return sendSms(a.optString("to"), a.optString("body"));
            case "send_email": return sendEmail(a.optString("to"), a.optString("subject"), a.optString("body"));
            case "send_message": return sendInApp(a.optString("app"), a.optString("chat"), a.optString("text"));
            case "call_number": {
                String num = number(a.optString("number"));
                if (!Gate.confirm("Call?", "Open the dialer for " + a.optString("number") + (num.equals(a.optString("number")) ? "" : " (" + num + ")") + "? You press call.", "Open dialer")) return "She declined.";
                Intent di = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(num)));
                if (di.resolveActivity(c.getPackageManager()) == null) return "This device has no phone dialer (e.g. a Wi-Fi tablet), so it can't place calls. The number is " + num + ".";
                start(di); return "Dialer open with " + num + "; she presses call.";
            }
            case "open_url": {
                String u = a.optString("url");
                if (!u.startsWith("http")) u = "https://" + u;
                if (new Intent(Intent.ACTION_VIEW, Uri.parse(u)).resolveActivity(c.getPackageManager()) == null) return "No browser is installed.";
                start(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); return "Opened " + u + " in her browser.";
            }
            case "search_web": return searchWeb(a.optString("query"), a.optInt("max_results", 5));
            case "search_images": return searchImages(a.optString("query"), a.optInt("max_results", 10));
            case "fetch_image": return fetchImage(a.optString("url"));
            case "web_search": start(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(a.optString("query"))))); return "Opened a web search for '" + a.optString("query") + "' in her browser.";
            case "flashlight": return torch(a.optBoolean("on"));
            case "device_info": return deviceInfo();
            case "read_clipboard": {
                ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
                ClipData d = cm.getPrimaryClip();
                if (d == null || d.getItemCount() == 0) return "The clipboard is empty (or Android hid it because Sevz wasn't on screen).";
                CharSequence t = d.getItemAt(0).coerceToText(c);
                return "Clipboard: " + Vault.scrub(String.valueOf(t));
            }
            case "read_notifications": return NotifService.list(a.optInt("limit", 15), a.optString("app"));
            case "read_screen": return HandsService.on() ? HandsService.inst.readScreen() : HandsService.need();
            case "tap": return HandsService.on() ? HandsService.inst.tap(optInt(a, "element"), a.optString("text", null)) : HandsService.need();
            case "type_text": return typeText(optInt(a, "element"), a.optString("field"), a.optString("text"));
            case "scroll": return HandsService.on() ? HandsService.inst.scroll(a.optString("direction", "down")) : HandsService.need();
            case "back": return HandsService.on() ? HandsService.inst.global("back") : HandsService.need();
            case "home": return HandsService.on() ? HandsService.inst.global("home") : HandsService.need();
            case "wait": { int s = Math.max(1, Math.min(30, a.optInt("seconds", 2))); for (int i = 0; i < s * 10 && !Gate.stopAll; i++) Thread.sleep(100); return "Waited " + s + " s."; }
            case "list_logins": {
                List<String[]> e = Vault.entries();
                if (e.isEmpty()) return "Her vault is empty. She adds logins herself in Sevz → Settings → Vault.";
                StringBuilder sb = new StringBuilder("Saved logins (use placeholders, never ask for the password):\n");
                for (String[] x : e) sb.append("- ").append(x[0]).append(x[1].isEmpty() ? "" : " (app " + x[1] + ")").append(": {{vault:").append(x[0]).append(".username}} / {{vault:").append(x[0]).append(".password}}\n");
                return sb.toString();
            }
            case "get_2fa_code": {
                if (!S.otpFromNotifs()) return "Reading 2FA codes from notifications is off. Ask her to read the code or type it herself (or enable it in Settings).";
                if (NotifService.latestOtp == null || System.currentTimeMillis() - NotifService.latestOtpAt > 10 * 60000) return "No 2FA code arrived in the last 10 minutes.";
                return "A code arrived. Type it with type_text text={{otp:latest}} (it's filled locally; you never see it).";
            }
            case "checkout_checkpoint": return checkout(a);
            case "request_approval": {
                boolean ok = Gate.approveAction(a.optString("action_type"), a.optString("app"), a.optString("payee"), -1, a.optString("summary"));
                return ok ? "APPROVED." : "NOT approved. Stop this action and tell her.";
            }
            case "router": return Router.tool(a);
            case "set_voice": {
                String p = a.optString("preset").toLowerCase(Locale.US).contains("lady") || a.optString("preset").toLowerCase(Locale.US).contains("female") ? Speaker.LADY : Speaker.GENT;
                MainActivity.setVoicePreset(p);
                return "Voice switched to " + Speaker.presetName(p) + ".";
            }
        }
        return "Unknown tool " + n + ". Nothing was done.";
    }

    private String openApp(String name) {
        PackageManager pm = c.getPackageManager();
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> l = pm.queryIntentActivities(q, 0);
        String want = name.toLowerCase(Locale.US).trim();
        ResolveInfo best = null; int bestScore = 0;
        for (ResolveInfo r : l) {
            String label = String.valueOf(r.loadLabel(pm)).toLowerCase(Locale.US);
            int s = label.equals(want) ? 3 : label.startsWith(want) ? 2 : label.contains(want) || want.contains(label) ? 1 : 0;
            if (s > bestScore) { bestScore = s; best = r; }
        }
        if (best == null) return "No app called '" + name + "' is installed.";
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(best.activityInfo.packageName, best.activityInfo.name);
        i.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        start(i);
        HandsService.targetPkg = best.activityInfo.packageName;
        S.t("tool open_app " + best.activityInfo.packageName);
        return "Opened " + best.loadLabel(pm) + " (" + best.activityInfo.packageName + ").";
    }

    private String reminder(JSONObject a) throws Exception {
        long at;
        if (a.has("in_minutes")) at = System.currentTimeMillis() + a.optInt("in_minutes") * 60000L;
        else at = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).parse(a.optString("at")).getTime();
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        Intent i = new Intent(c, ReminderReceiver.class).putExtra("text", a.optString("text"));
        PendingIntent pi = PendingIntent.getBroadcast(c, (int) (at & 0x7fffffff), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        boolean exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi); else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        S.t("tool set_reminder scheduled exact=" + exact + " at=" + at);
        return "Reminder set for " + new SimpleDateFormat("EEE MMM d, h:mm a", Locale.US).format(new Date(at)) + ": " + a.optString("text") + (exact ? "" : " (may be a few minutes late: exact alarms not allowed)");
    }

    private String contacts(String q) {
        if (c.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return "Contacts permission isn't granted. She can allow it in Sevz Settings → Permissions.";
        Uri u = Uri.withAppendedPath(ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, Uri.encode(q));
        StringBuilder sb = new StringBuilder();
        try (Cursor cur = c.getContentResolver().query(u, new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER}, null, null, null)) {
            int k = 0;
            while (cur != null && cur.moveToNext() && k++ < 15) sb.append(cur.getString(0)).append(": ").append(cur.getString(1)).append('\n');
        }
        Uri ue = Uri.withAppendedPath(ContactsContract.CommonDataKinds.Email.CONTENT_FILTER_URI, Uri.encode(q));
        try (Cursor cur = c.getContentResolver().query(ue, new String[]{ContactsContract.CommonDataKinds.Email.DISPLAY_NAME_PRIMARY, ContactsContract.CommonDataKinds.Email.ADDRESS}, null, null, null)) {
            int k = 0;
            while (cur != null && cur.moveToNext() && k++ < 15) sb.append(cur.getString(0)).append(": ").append(cur.getString(1)).append('\n');
        } catch (Exception ignored) {}
        return sb.length() == 0 ? "No contact matches '" + q + "'." : sb.toString();
    }

    /** A number as-is, or the first phone number of a matching contact. */
    String number(String to) {
        if (to.replaceAll("[^0-9]", "").length() >= 3) return to;
        if (c.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return to;
        try (Cursor cur = c.getContentResolver().query(Uri.withAppendedPath(ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, Uri.encode(to)),
                new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) return cur.getString(0);
        } catch (Exception ignored) {}
        return to;
    }

    private String torch(boolean on) throws Exception {
        CameraManager cm = (CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
        for (String id : cm.getCameraIdList()) {
            Boolean f = cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
            if (f != null && f) { cm.setTorchMode(id, on); return "Flashlight " + (on ? "on." : "off."); }
        }
        return "This device has no flashlight.";
    }

    private String deviceInfo() {
        BatteryManager bm = (BatteryManager) c.getSystemService(Context.BATTERY_SERVICE);
        int pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        boolean charging = bm.isCharging();
        StatFs fs = new StatFs(FileTools.root().getAbsolutePath());
        android.net.ConnectivityManager cm = (android.net.ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
        String net = nc == null ? "offline" : nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ? "Wi-Fi" : nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) ? "mobile data" : "online";
        return "Battery " + pct + "%" + (charging ? " (charging)" : "") + "; storage free " + FileTools.size(fs.getAvailableBytes()) + " of " + FileTools.size(fs.getTotalBytes())
                + "; " + Build.MANUFACTURER + " " + Build.MODEL + ", Android " + Build.VERSION.RELEASE + "; network " + net
                + "; time " + new SimpleDateFormat("EEE MMM d yyyy, h:mm a z", Locale.US).format(new Date()) + (S.privateMode() ? "; Sevz Private mode ON" : "");
    }

    private String typeText(Integer el, String field, String text) throws Exception {
        if (!HandsService.on()) return HandsService.need();
        String real = text;
        for (String label : Vault.labelsIn(text)) {
            if (Vault.find(label) == null) return "No vault login named '" + label + "'. Call list_logins.";
            String app = Vault.appOf(label);
            if (app.isEmpty()) app = String.valueOf(HandsService.foregroundPkg());
            if (!Gate.approveAction("login", app, label, -1, "Sign in to " + label + " with your saved login (" + app + ")."))
                return "She didn't approve using the '" + label + "' login.";
        }
        if (!Vault.labelsIn(text).isEmpty()) real = Vault.resolve(text);
        if (real.contains("{{otp:latest}}")) {
            if (!S.otpFromNotifs() || NotifService.latestOtp == null) return "No 2FA code available. Ask her to read it out or type it.";
            real = real.replace("{{otp:latest}}", NotifService.latestOtp);
        }
        return HandsService.inst.type(el, field, text, real);
    }

    private String checkout(JSONObject a) {
        double total = a.optDouble("total", -1);
        if (total < 0) return "checkout_checkpoint needs the total shown on screen.";
        String merchant = a.optString("merchant");
        String payee = a.optString("payee").isEmpty() ? merchant : a.optString("payee");
        String app = a.optString("app").isEmpty() ? merchant : a.optString("app");
        String summary = String.format(Locale.US, "Merchant: %s\nItems: %s\nTotal: %s %.2f\nPayment method: %s%s", merchant, a.optString("items"),
                a.optString("currency", "USD"), total, a.optString("payment_method"), payee.equals(merchant) ? "" : "\nPayee: " + payee);
        boolean ok = Gate.approveAction("pay", app, payee, total, summary);
        if (!ok) return "NOT approved. Do not tap the pay button. Stop and tell her.";
        HandsService.payAllowanceUntil = System.currentTimeMillis() + 90000;
        return "APPROVED. You may now tap the final pay/place-order button once (within 90 s).";
    }

    private String searchWeb(String query, int maxResults) {
        try {
            String encoded = Uri.encode(query);
            String url = "https://html.duckduckgo.com/html/?q=" + encoded + "&kp=-1"; // kp=-1 = safe search off
            String html = Net.readAll(new URL(url).openStream());
            // Parse results: each result is in <a class="result__snippet" ...> or similar
            java.util.List<String[]> results = new java.util.ArrayList<>();
            java.util.regex.Pattern p = java.util.regex.Pattern.compile("<a[^>]*class=\"result__snippet\"[^>]*href=\"([^\"]*)\"[^>]*>([^<]*)</a>", java.util.regex.Pattern.DOTALL);
            java.util.regex.Matcher m = p.matcher(html);
            while (m.find() && results.size() < maxResults) {
                String link = m.group(1);
                String snippet = m.group(2).replaceAll("<[^>]+>", "").replaceAll("&[a-z]+;", " ").trim();
                if (!link.isEmpty()) results.add(new String[]{link, snippet});
            }
            // Also get titles from result__title
            p = java.util.regex.Pattern.compile("<a[^>]*class=\"result__title\"[^>]*href=\"([^\"]*)\"[^>]*>([^<]*)</a>", java.util.regex.Pattern.DOTALL);
            m = p.matcher(html);
            java.util.List<String> titles = new java.util.ArrayList<>();
            while (m.find()) titles.add(m.group(2).replaceAll("<[^>]+>", "").replaceAll("&[a-z]+;", " ").trim());
            StringBuilder sb = new StringBuilder("Web search results for: " + query + "\n\n");
            for (int i = 0; i < results.size(); i++) {
                String title = i < titles.size() ? titles.get(i) : "Result " + (i+1);
                sb.append(i+1).append(". ").append(title).append("\n   ").append(results.get(i)[1]).append("\n   ").append(results.get(i)[0]).append("\n\n");
            }
            if (results.isEmpty()) sb.append("No results found.");
            return sb.toString();
        } catch (Exception e) {
            return "Search failed: " + e.getMessage();
        }
    }

    private String searchImages(String query, int maxResults) {
        try {
            String encoded = Uri.encode(query);
            // DuckDuckGo image search HTML endpoint with safe search off (kp=-1)
            String url = "https://duckduckgo.com/?q=" + encoded + "&iax=images&ia=images&kp=-1";
            String html = Net.readAll(new URL(url).openStream());
            java.util.List<String[]> results = new java.util.ArrayList<>();
            // Pattern for image results in DuckDuckGo HTML
            java.util.regex.Pattern p = java.util.regex.Pattern.compile("<img[^>]*class=\"tile--img__img\"[^>]*data-src=\"([^\"]*)\"[^>]*>", java.util.regex.Pattern.DOTALL);
            java.util.regex.Matcher m = p.matcher(html);
            while (m.find() && results.size() < maxResults) {
                String imgUrl = m.group(1);
                if (!imgUrl.isEmpty() && (imgUrl.startsWith("http") || imgUrl.startsWith("//"))) {
                    if (imgUrl.startsWith("//")) imgUrl = "https:" + imgUrl;
                    results.add(new String[]{imgUrl, ""});
                }
            }
            // Also try to get titles from nearby elements
            p = java.util.regex.Pattern.compile("<a[^>]*class=\"tile--img__link\"[^>]*title=\"([^\"]*)\"", java.util.regex.Pattern.DOTALL);
            m = p.matcher(html);
            java.util.List<String> titles = new java.util.ArrayList<>();
            while (m.find()) titles.add(m.group(1).replaceAll("&[a-z]+;", " ").trim());
            StringBuilder sb = new StringBuilder("Image search results for: " + query + "\n\n");
            for (int i = 0; i < results.size(); i++) {
                String title = i < titles.size() && !titles.get(i).isEmpty() ? titles.get(i) : "Image " + (i+1);
                sb.append(i+1).append(". ").append(title).append("\n   ").append(results.get(i)[0]).append("\n\n");
            }
            if (results.isEmpty()) sb.append("No images found.");
            return sb.toString();
        } catch (Exception e) {
            return "Image search failed: " + e.getMessage();
        }
    }

    private String fetchImage(String url) {
        try {
            byte[] data = Net.getBytes(url);
            // Save to Sevz picture cache with a generated name
            String name = "web-" + System.currentTimeMillis() + ".jpg";
            java.io.File dir = new java.io.File(c.getFilesDir(), "sevz_pics");
            if (!dir.exists()) dir.mkdirs();
            java.io.File f = new java.io.File(dir, name);
            try (java.io.FileOutputStream fos = new java.io.FileOutputStream(f)) { fos.write(data); }
            // Return the name so it can be shown via onPicture logic
            return "Image saved as " + name + " (" + data.length + " bytes). Use the picture viewer to see it.";
        } catch (Exception e) {
            return "Failed to fetch image: " + e.getMessage();
        }
    }

    // ---------------- sending ----------------
    private boolean granted(String p) { return c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

    private String sendSms(String to, String body) throws Exception {
        if (!Gate.approveSend("SMS", to, null, body, activeJob)) return "Not sent (she cancelled or didn't approve).";
        String num = number(to);
        if (granted(Manifest.permission.SEND_SMS)) {
            SmsManager sm = c.getSystemService(SmsManager.class);
            if (sm == null) sm = SmsManager.getDefault();
            sm.sendMultipartTextMessage(num, null, sm.divideMessage(Vault.scrub(body)), null, null);
            CC.logSent("SMS", to + (num.equals(to) ? "" : " (" + num + ")"), body, "SMS API");
            return "Text sent to " + to + ".";
        }
        start(new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(num))).putExtra("sms_body", body));
        if (!HandsService.on()) return "Opened the text to " + to + ", but Sevz hands is off and SMS permission isn't granted, so she has to tap Send.";
        String r = pressSend();
        if (r.startsWith("Pressed")) CC.logSent("SMS", to, body, "Messages app (pressed Send)");
        return r;
    }

    private String sendEmail(String to, String subject, String body) throws Exception {
        if (!Gate.approveSend("email", to, subject, body, activeJob)) return "Not sent (she cancelled or didn't approve).";
        Intent i = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(to) + "?subject=" + Uri.encode(subject) + "&body=" + Uri.encode(body)));
        i.putExtra(Intent.EXTRA_EMAIL, new String[]{to}).putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, body);
        try { c.getPackageManager().getPackageInfo("com.google.android.gm", 0); i.setPackage("com.google.android.gm"); } catch (Exception ignored) {}
        if (i.resolveActivity(c.getPackageManager()) == null) return "No email app is installed to send with.";
        android.content.pm.ResolveInfo ri = c.getPackageManager().resolveActivity(i, 0);
        if (ri != null && !"android".equals(ri.activityInfo.packageName)) HandsService.targetPkg = ri.activityInfo.packageName;
        start(i);
        if (!HandsService.on()) return "Opened the email to " + to + " in her mail app, filled in. Sevz hands is off, so she has to tap Send.";
        String r = pressSend();
        if (r.startsWith("Pressed")) CC.logSent("email", to, "Subject: " + subject + "\n" + body, "mail app (pressed Send)");
        return r;
    }

    private String sendInApp(String app, String chat, String text) throws Exception {
        if (!HandsService.on()) return HandsService.need();
        if (text == null || text.trim().isEmpty()) return "send_message needs the exact message text (so she approves exactly what is sent).";
        if (!Gate.approveSend(app, chat, null, text, activeJob)) return "Not sent (she cancelled or didn't approve).";
        {
            AccessibilityNodeInfo root = HandsService.inst.targetRoot();
            if (root == null) return HandsService.SEVZ_FRONT;
            AccessibilityNodeInfo f = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (f == null || !f.isEditable()) f = firstEditable(root);
            if (f == null) return "Couldn't find the message box, so nothing was sent.";
            if (f.getText() == null || !f.getText().toString().equals(text)) {
                android.os.Bundle b = new android.os.Bundle();
                b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
                f.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
                f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
                Thread.sleep(300);
                f.refresh();
            }
            // never press Send on anything other than the exact approved text
            if (f.getText() == null || !f.getText().toString().equals(text)) {
                S.t("send_message: message box text didn't match the approved text; not sending");
                return "The message box didn't contain the approved text, so I did NOT press Send.";
            }
        }
        String r = pressSend();
        if (r.startsWith("Pressed")) CC.logSent(app, chat, text, "pressed Send");
        return r;
    }

    static AccessibilityNodeInfo firstEditable(AccessibilityNodeInfo n) {
        if (n == null) return null;
        if (n.isEditable()) return n;
        for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo r = firstEditable(n.getChild(i)); if (r != null) return r; }
        return null;
    }

    /** Waits for the compose screen and presses its Send button (approval already given). */
    private String pressSend() throws InterruptedException {
        for (int t = 0; t < 30 && !Gate.stopAll; t++) {
            Thread.sleep(300);
            if (Gate.showing != null) continue;
            AccessibilityNodeInfo root = HandsService.inst == null ? null : HandsService.inst.targetRoot();
            if (root == null) continue;
            AccessibilityNodeInfo s = findSend(root);
            if (s != null) {
                HandsService.sendAllowanceUntil = System.currentTimeMillis() + 5000;
                AccessibilityNodeInfo x = s; while (x != null && !x.isClickable()) x = x.getParent();
                boolean ok = x != null && x.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                HandsService.sendAllowanceUntil = 0;
                S.t("pressSend in " + root.getPackageName() + " -> " + ok);
                return ok ? "Pressed Send in " + root.getPackageName() + "." : "Found Send but couldn't press it; she should tap Send.";
            }
        }
        return "Couldn't find a Send button; the draft is open for her to send.";
    }

    static AccessibilityNodeInfo findSend(AccessibilityNodeInfo n) {
        if (n == null) return null;
        String l = HandsService.labelOf(n).trim();
        if (n.isVisibleToUser() && HandsService.SEND.matcher(l).find()) return n;
        for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo r = findSend(n.getChild(i)); if (r != null) return r; }
        return null;
    }
}
