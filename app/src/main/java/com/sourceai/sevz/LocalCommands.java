package com.sourceai.sevz;

import org.json.JSONObject;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Commands handled on the phone with no model. They run in every mode, before the brain (instant, and the only
 * brain in Private mode). Parsing is tolerant: "Sevz, can you open Instagram please?" -> open Instagram.
 */
final class LocalCommands {
    private LocalCommands() {}

    /** Common apps by spoken name -> package, used when the label search doesn't find them. */
    static final String[][] KNOWN = {
            {"instagram", "com.instagram.android"}, {"insta", "com.instagram.android"}, {"facebook", "com.facebook.katana"},
            {"messenger", "com.facebook.orca"}, {"whatsapp", "com.whatsapp"}, {"youtube", "com.google.android.youtube"},
            {"gmail", "com.google.android.gm"}, {"chrome", "com.android.chrome"}, {"google maps", "com.google.android.apps.maps"},
            {"maps", "com.google.android.apps.maps"}, {"spotify", "com.spotify.music"}, {"tiktok", "com.zhiliaoapp.musically"},
            {"twitter", "com.twitter.android"}, {"x", "com.twitter.android"}, {"snapchat", "com.snapchat.android"},
            {"netflix", "com.netflix.mediaclient"}, {"play store", "com.android.vending"}, {"google play", "com.android.vending"},
            {"telegram", "org.telegram.messenger"}, {"pinterest", "com.pinterest"}, {"linkedin", "com.linkedin.android"},
            {"zoom", "us.zoom.videomeetings"}, {"google photos", "com.google.android.apps.photos"}, {"google drive", "com.google.android.apps.docs"},
            {"drive", "com.google.android.apps.docs"}, {"cash app", "com.squareup.cash"}, {"paypal", "com.paypal.android.p2pmobile"},
            {"amazon", "com.amazon.mShop.android.shopping"}, {"uber", "com.ubercab"}, {"doordash", "com.dd.doordash"},
            {"samsung notes", "com.samsung.android.app.notes"}, {"notes", "com.samsung.android.app.notes"}, {"settings", "com.android.settings"},
    };

    /** Lower-case, drop wake words / politeness at the start and punctuation / "please" at the end. */
    static String normalize(String said) {
        String s = said.toLowerCase(Locale.US).trim().replaceAll("[\\s.!?,]+$", "").replace('’', '\'');
        String prev;
        do {
            prev = s;
            s = s.replaceFirst("^(hey|hi|ok|okay|yo)[\\s,]+", "")
                 .replaceFirst("^(sevz|sevs|sev's|seves|sevez|sev)\\b[\\s,]*", "")
                 .replaceFirst("^(please|kindly)\\b[\\s,]*", "")
                 .replaceFirst("^(can|could|would|will) you\\b[\\s,]*(please\\b[\\s,]*)?", "")
                 .replaceFirst("^(i want you to|i need you to|go ahead and)\\b[\\s,]*", "")
                 .trim();
        } while (!s.equals(prev));
        s = s.replaceAll("[\\s,]+(please|for me|now|right now|thanks|thank you)$", "").replaceAll("[\\s.!?,]+$", "").trim();
        return s;
    }

    static String openByName(String name, Tools t) throws Exception {
        String n = name.trim().replaceFirst("^(the|my)\\s+", "").replaceFirst("\\s+app$", "").trim();
        if (n.isEmpty()) return null;
        android.content.pm.PackageManager pm = S.app.getPackageManager();
        for (String[] k : KNOWN) if (k[0].equals(n)) {
            android.content.Intent li = pm.getLaunchIntentForPackage(k[1]);
            if (li != null) return t.launch(li, k[1], n);
            String r = t.run("open_app", new JSONObject().put("name", n));      // maybe a differently named variant is installed
            if (!r.startsWith("No app")) return r;
            return Character.toUpperCase(n.charAt(0)) + n.substring(1) + " isn't installed on this device.";
        }
        String r = t.run("open_app", new JSONObject().put("name", n));
        return r.startsWith("No app") ? "I couldn't find an app called \"" + n + "\" on this device." : r;
    }

    static boolean isQuestion(String reply) { return reply != null && reply.trim().endsWith("?"); }

    static final Pattern OPEN = Pattern.compile("^(?:open|launch|start|pull up|bring up|go to|show me)(?: up)? (?:the |my )?(.+?)(?: app)?$");

    static String openTarget(String said) {
        Matcher om = OPEN.matcher(normalize(said));
        if (!om.find()) return null;
        String n = om.group(1).trim();
        if (n.isEmpty() || n.split("\\s+").length > 4 || n.matches(".*\\b(and|then|file|folder|document|pdf|website|link|url)\\b.*")) return null;
        return n;
    }

    /** An installed launcher app and how well it matches a spoken name (0..1). */
    static final class AppHit { String label, pkg, cls; double score; }

    /** Best matching installed apps for a spoken name, best first (fuzzy, so "cluck" still finds Clock). */
    // r3: launcher apps (label, package, activity) cached in the background, so "open X" doesn't load every label each time
    private static volatile java.util.List<String[]> appCache;
    private static volatile long appCacheAt;
    static void warmApps() {
        new Thread(() -> {
            long t0 = System.currentTimeMillis();
            android.content.pm.PackageManager pm = S.app.getPackageManager();
            android.content.Intent q = new android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER);
            java.util.List<String[]> l = new java.util.ArrayList<>();
            for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(q, 0))
                if (!r.activityInfo.packageName.equals(S.app.getPackageName())) l.add(new String[]{String.valueOf(r.loadLabel(pm)), r.activityInfo.packageName, r.activityInfo.name});
            appCache = l; appCacheAt = System.currentTimeMillis();
            S.t("app list cached: " + l.size() + " apps in " + (appCacheAt - t0) + " ms");
        }, "sevz-apps").start();
    }

    static java.util.List<AppHit> findApps(String name) {
        android.content.pm.PackageManager pm = S.app.getPackageManager();
        java.util.List<String[]> cache = appCache;
        if (cache == null || System.currentTimeMillis() - appCacheAt > 10 * 60 * 1000L) warmApps();   // refresh in the background
        String want = Heard.norm(name);
        String knownPkg = null;
        for (String[] k : KNOWN) if (k[0].equals(want)) knownPkg = k[1];
        java.util.List<AppHit> out = new java.util.ArrayList<>();
        android.content.Intent q = new android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER);
        if (cache == null) {
            cache = new java.util.ArrayList<>();
            for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(q, 0))
                if (!r.activityInfo.packageName.equals(S.app.getPackageName())) cache.add(new String[]{String.valueOf(r.loadLabel(pm)), r.activityInfo.packageName, r.activityInfo.name});
        }
        for (String[] r : cache) {
            AppHit h = new AppHit();
            h.label = r[0]; h.pkg = r[1]; h.cls = r[2];
            String l = Heard.norm(h.label);
            double sc;
            if (h.pkg.equals(knownPkg) || l.equals(want)) sc = 1.0;
            else if (l.startsWith(want + " ") || (want.length() >= 4 && l.startsWith(want))) sc = 0.9;
            else if (want.length() >= 4 && (l.contains(want) || h.pkg.toLowerCase(Locale.US).contains(want.replace(" ", "")))) sc = 0.85;
            else {
                sc = Fuzzy.sim(want, l);
                for (String w : l.split(" ")) if (w.length() >= 3) sc = Math.max(sc, Fuzzy.sim(want, w) - 0.05);   // "photos" for "google photos"
            }
            h.score = sc;
            out.add(h);
        }
        java.util.Collections.sort(out, (a, b) -> Double.compare(b.score, a.score));
        return out;
    }

    /** "open X": uses the recognizer's other guesses too; asks when it's unsure instead of opening the wrong app. */
    static String openFromHeard(Heard h, Tools t) throws Exception {
        java.util.List<String> cands = new java.util.ArrayList<>();
        cands.add(h.text); cands.addAll(h.alts);
        AppHit best = null, second = null; String bestName = null;
        java.util.List<AppHit> tops = new java.util.ArrayList<>();
        for (int ci = 0; ci < cands.size(); ci++) {
            String name = openTarget(cands.get(ci));
            if (name == null) continue;
            if (bestName == null) bestName = name;
            java.util.List<AppHit> hits = findApps(name);
            if (hits.isEmpty()) continue;
            AppHit top = hits.get(0);
            if (top.score >= 0.8) { boolean dup = false; for (AppHit x : tops) if (x.pkg.equals(top.pkg)) dup = true; if (!dup) { AppHit c2 = new AppHit(); c2.label = top.label; c2.pkg = top.pkg; c2.cls = top.cls; c2.score = top.score; tops.add(c2); } }
            double adj = top.score - (ci == 0 ? 0 : 0.02);    // prefer the best guess on ties
            if (best == null || adj > best.score + 1e-9) {
                best = top; best.score = adj;
                second = null;
                for (AppHit x : hits) if (!x.pkg.equals(top.pkg)) { second = x; break; }
            }
        }
        if (bestName == null) return null;                       // not an "open" command
        S.t("local: open '" + bestName + "' best=" + (best == null ? "-" : best.label + " " + String.format(Locale.US, "%.2f", best.score)) + " second=" + (second == null ? "-" : second.label + " " + String.format(Locale.US, "%.2f", second.score)) + " conf=" + h.conf);
        if (h.lowConfidence() && tops.size() >= 2) {   // unsure AND the guesses point at different apps: ask
            java.util.List<String> opts = new java.util.ArrayList<>(); opts.add("open " + tops.get(0).label); opts.add("open " + tops.get(1).label);
            Heard.ask(opts);
            return "Did you mean " + tops.get(0).label + " or " + tops.get(1).label + ", Kate?";
        }
        if (best != null && best.score >= 0.8 && (second == null || second.score < best.score - 0.1)) {
            android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER)
                    .setClassName(best.pkg, best.cls).addFlags(android.content.Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            return t.launch(i, best.pkg, best.label);
        }
        if (best != null && best.score >= 0.5) {
            java.util.List<String> opts = new java.util.ArrayList<>(); opts.add("open " + best.label);
            if (second != null && second.score >= 0.5) opts.add("open " + second.label);
            Heard.ask(opts);
            return opts.size() > 1 ? "Did you mean " + best.label + " or " + second.label + ", Kate?" : "Did you mean " + best.label + ", Kate?";
        }
        for (String[] k : KNOWN) if (k[0].equals(bestName)) return Character.toUpperCase(bestName.charAt(0)) + bestName.substring(1) + " isn't installed on this device.";
        return "I couldn't find an app called \"" + bestName + "\" on this device.";
    }

    static String handle(String said, Tools t) { return handle(Heard.typed(said), t); }

    static String handle(Heard heard, Tools t) {
        final Heard hh = heard;
        String s = normalize(hh.text);
        S.t("local: normalized '" + s + "'");
        try {
            String or = openFromHeard(hh, t);
            if (or != null) return or;
            if (s.matches(".*\\b(power sav(ing|er)|battery sav(ing|er)|low power mode|power mode)\\b.*")) return t.batterySaverSettings();
            if (s.matches(".*\\b(switch|change|use)\\b.*\\bsoft low\\b.*voice.*") || s.matches(".*\\bsoft low voice\\b.*")) {
                MainActivity.setVoicePreset(Speaker.SOFT); return "Soft Low voice on. How's this?";
            }
            if (s.matches(".*\\b(switch|change|use)\\b.*\\b(lady|female|woman)\\b.*voice.*") || s.matches(".*\\b(lady|female) voice\\b.*")) {
                MainActivity.setVoicePreset(Speaker.LADY); return "Southern Lady voice on, sugar. How's this?";
            }
            if (s.matches(".*\\b(switch|change|use)\\b.*\\b(gentleman|male|man)\\b.*voice.*") || s.matches(".*\\b(gentleman|male) voice\\b.*")) {
                MainActivity.setVoicePreset(Speaker.GENT); return "Southern Gentleman back at your service, Kate.";
            }
            // The rest only for short, single commands (so "set an alarm for 7 and text mom" still goes to the brain).
            if (!S.privateMode() && (s.split("\\s+").length > 9 || s.matches(".*\\b(and|then)\\b.*"))) return null;
            if (s.matches(".*\\b(battery|device info|storage)\\b.*")) return t.run("device_info", new JSONObject());
            if (s.matches(".*flash ?light.*\\b(on)\\b.*") || s.matches(".*\\b(turn on|switch on)\\b.*flash ?light.*")) return t.run("flashlight", new JSONObject().put("on", true));
            if (s.matches(".*flash ?light.*\\b(off)\\b.*") || s.matches(".*\\b(turn off|switch off)\\b.*flash ?light.*")) return t.run("flashlight", new JSONObject().put("on", false));
            Matcher m = Pattern.compile("alarm (?:for |at )?(\\d{1,2})(?::(\\d{2}))? ?(am|pm|a\\.m|p\\.m)?").matcher(s);
            if (m.find()) {
                int h = Integer.parseInt(m.group(1)), mi = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
                if (m.group(3) != null && m.group(3).startsWith("p") && h < 12) h += 12;
                if (m.group(3) != null && m.group(3).startsWith("a") && h == 12) h = 0;
                return t.run("set_alarm", new JSONObject().put("hour", h).put("minute", mi));
            }
            m = Pattern.compile("timer (?:for )?(\\d+) ?(second|sec|minute|min|hour)").matcher(s);
            if (m.find()) {
                int n = Integer.parseInt(m.group(1)); String u = m.group(2);
                return t.run("set_timer", new JSONObject().put("seconds", u.startsWith("h") ? n * 3600 : u.startsWith("m") ? n * 60 : n));
            }
            m = Pattern.compile("remind me in (\\d+) ?(minute|min|hour)s? (?:to )?(.+)").matcher(s);
            if (m.find()) {
                int n = Integer.parseInt(m.group(1));
                return t.run("set_reminder", new JSONObject().put("in_minutes", m.group(2).startsWith("h") ? n * 60 : n).put("text", m.group(3)));
            }
        } catch (Exception ignored) {}
        return null;
    }
}
