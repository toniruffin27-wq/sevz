package com.sourceai.sevz;

import android.content.Context;
import android.graphics.BitmapFactory;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;

/**
 * v0.1.12: every picture request from the chat goes through here. Backend "Cloudflare" (Workers AI flux-1-schnell) is
 * used ONLY when Kate turned on "Adult pictures (online, Cloudflare)" and saved her Account ID and API token; otherwise
 * the request goes to Sev core exactly as before. The token and account are kept encrypted (Vault's Keystore key), are
 * never logged, never shown again in full and never sent to Sev core or any model.
 */
final class GenRouter {
    private GenRouter() {}
    static final String PREF_ON = "adultPics", PREF_WARNED = "adultPicsWarned", PREF_ACCT = "cfAcct", PREF_TOKEN = "cfToken";

    static boolean switchOn() { return S.app != null && S.p().getBoolean(PREF_ON, false); }
    static boolean hasCreds() { return S.app != null && !S.p().getString(PREF_ACCT, "").isEmpty() && !S.p().getString(PREF_TOKEN, "").isEmpty(); }

    static GenPolicy.Route route(String said) { return GenPolicy.route(said, switchOn(), hasCreds()); }

    static void saveCreds(String account, String token) throws Exception {
        S.p().edit().putString(PREF_ACCT, Vault.enc(account.trim())).putString(PREF_TOKEN, Vault.enc(token.trim())).apply();
    }
    static void clearCreds() { S.p().edit().remove(PREF_ACCT).remove(PREF_TOKEN).apply(); }

    /** "Saved: ••••1a2b" (last 4 only), or "" when nothing is saved. */
    static String masked(String pref) {
        try { String v = Vault.dec(S.p().getString(pref, "")); return v.length() < 4 ? "••••" : "••••" + v.substring(v.length() - 4); } catch (Exception e) { return ""; }
    }

    /** Refuses or generates; always ends with sink.reply. Runs on a background thread. */
    static void run(Context c, String said, Brain.Sink sink) {
        String p = GenPolicy.prompt(said);
        String why = GenPolicy.refusal(p); if (why == null) why = GenPolicy.refusal(said);
        if (why != null) { sink.reply(why); return; }
        try {
            String acct = Vault.dec(S.p().getString(PREF_ACCT, "")), token = Vault.dec(S.p().getString(PREF_TOKEN, ""));
            if (!GenPolicy.validAccount(acct) || token.isEmpty()) { sink.reply("Your Cloudflare Account ID or API token isn't valid. Paste them again in Settings → Adult pictures."); return; }
            sink.step("Making the picture with Cloudflare (online, only for this picture)…");
            byte[] img = request(acct, token, p);
            BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(img, 0, img.length, o);
            if (o.outWidth <= 0) { sink.reply("Cloudflare didn't send back a picture I could open."); return; }
            String name = "sev-adult-" + new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(new java.util.Date()) + ".jpg";
            MediaSaver.save(c, img, name, false);   // as received: 1024x1024 from flux-1-schnell, never upscaled or resized
            sink.reply("Done. I saved it to your pictures as " + name + " (" + o.outWidth + "x" + o.outHeight + "). Open the Library → Saved to see it.");
        } catch (NetPolicy.Blocked b) {
            sink.reply("Blocked: " + b.host + " isn't allowed right now (" + (S.privateMode() ? "Private mode is on" : "the Adult pictures switch is off") + ").");
        } catch (Net.HttpError e) {
            sink.reply(e.code == 401 || e.code == 403 ? "Cloudflare refused the API token. Check it has Workers AI permission, then paste it again in Settings."
                    : "Cloudflare couldn't make that picture (HTTP " + e.code + "). Its own filters may have refused it.");
        } catch (Exception e) {
            sink.reply("I couldn't make the picture: " + Brain.shortErr(e.getMessage()));
        }
    }

    private static byte[] request(String acct, String token, String prompt) throws Exception {
        HttpURLConnection h = Net.open("POST", GenPolicy.url(acct), token, 120000);
        h.setDoOutput(true);
        h.setRequestProperty("Content-Type", "application/json");
        byte[] body = new JSONObject().put("prompt", prompt).put("steps", 4).toString().getBytes("UTF-8");
        try (OutputStream os = h.getOutputStream()) { os.write(body); }
        int code = h.getResponseCode();
        if (code < 200 || code >= 300) { cfError(Net.readAll(h.getErrorStream())); throw new Net.HttpError(code, "Cloudflare error"); }
        JSONObject j = new JSONObject(Net.readAll(h.getInputStream()));
        JSONObject r = j.optJSONObject("result");
        String b64 = r == null ? "" : r.optString("image", "");
        if (b64.isEmpty()) throw new Exception("no image in Cloudflare's reply");
        return Base64.decode(b64, Base64.DEFAULT);
    }

    /** Test builds log Cloudflare's error text (never the token or account). */
    private static void cfError(String resp) {
        try { JSONArray e = new JSONObject(resp).optJSONArray("errors"); if (e != null && e.length() > 0) S.t("cloudflare error: " + e.getJSONObject(0).optString("message")); } catch (Exception ignored) {}
    }
}
