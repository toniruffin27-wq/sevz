package com.sourceai.sevz;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Her model list (r3): built-in models (some can be hidden) + models she added (online model ids, or on-device GGUF
 * files from Hugging Face). The list always keeps at least one model.
 */
final class Models {
    private Models() {}

    static final String CUSTOM_LOCAL_PREFIX = "local/custom/";

    static final class M {
        final String id, label, url, sha, file; final boolean builtIn, onDevice;
        M(String id, String label, boolean builtIn, boolean onDevice, String url, String sha, String file) {
            this.id = id; this.label = label; this.builtIn = builtIn; this.onDevice = onDevice; this.url = url; this.sha = sha; this.file = file;
        }
    }

    static Set<String> hidden() { return new HashSet<>(S.p().getStringSet("hiddenModels", new HashSet<>())); }

    static JSONArray custom() {
        try { return new JSONArray(S.p().getString("customModels", "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    /** Everything in her list, in order: built-ins (not hidden), then the ones she added. */
    static List<M> list() {
        // r5: Sevz core (her Termux system on this tablet) is the only brain, so the list holds only it.
        List<M> core = new ArrayList<>();
        core.add(new M(S.CORE_ID, S.CORE_LABEL, true, false, null, null, null));
        if (core.size() == 1) return core;
        List<M> out = new ArrayList<>();
        Set<String> hid = hidden();
        for (int i = 0; i < S.MODELS.length; i++) {
            if (hid.contains(S.MODELS[i])) continue;
            out.add(new M(S.MODELS[i], S.MODEL_LABELS[i], true, false, null, null, null));
        }
        JSONArray c = custom();
        for (int i = 0; i < c.length(); i++) {
            JSONObject o = c.optJSONObject(i); if (o == null) continue;
            boolean local = o.optString("id").startsWith(CUSTOM_LOCAL_PREFIX);
            out.add(new M(o.optString("id"), o.optString("label"), false, local, o.optString("url", null), o.optString("sha", ""), o.optString("file", null)));
        }
        return out;
    }

    /** Saved choice for one picker ("model" = Chat, "modelVideo", "modelPictures"); falls back to the first model in her list. */
    static String choice(String pref) {
        if (true) return S.CORE_ID;   // r5: Sevz core only
        if ("model".equals(pref)) return S.model();
        String v = S.p().getString(pref, null);
        if (v != null && find(v) != null) return v;
        return list().get(0).id;
    }

    static M find(String id) { for (M m : list()) if (m.id.equals(id)) return m; return null; }

    /** On-device file for a model she added. */
    static File fileFor(Context c, String id) {
        M m = find(id);
        if (m == null || m.file == null) return null;
        return new File(new File(c.getFilesDir(), "models"), m.file);
    }

    static boolean downloaded(Context c, String id) {
        File f = fileFor(c, id);
        return f != null && f.isFile() && f.length() > 0;
    }

    /** Valid OpenRouter model id like "vendor/model" or "vendor/model:free". Returns an error or null. */
    static String checkOpenRouterId(String id) {
        if (id == null || id.trim().isEmpty()) return "Type the model id, for example meta-llama/llama-3.3-70b-instruct:free";
        if (!id.trim().matches("[A-Za-z0-9._-]+/[A-Za-z0-9._:+-]+")) return "That doesn't look like an OpenRouter model id (it should look like vendor/model-name, e.g. meta-llama/llama-3.3-70b-instruct:free).";
        if (find(id.trim()) != null) return "That model is already in your list.";
        return null;
    }

    static void addOpenRouter(String id) throws Exception {
        if (true) throw new Exception("Sevz runs only on Sevz core (Termux, this tablet) in this version, so other models can't be added.");   // r5
        String e = checkOpenRouterId(id); if (e != null) throw new Exception(e);
        JSONArray c = custom();
        c.put(new JSONObject().put("id", id.trim()).put("label", id.trim() + " (OpenRouter, added by you)"));
        S.p().edit().putString("customModels", c.toString()).apply();
        S.t("models: added OpenRouter model " + id.trim());
    }

    /** Hugging Face file URL -> direct download URL (/blob/ -> /resolve/). Returns null if not a .gguf on huggingface.co. */
    static String hfUrl(String u) {
        if (u == null) return null;
        u = u.trim().replace("?download=true", "");
        if (!u.startsWith("https://huggingface.co/") || !u.toLowerCase(Locale.US).endsWith(".gguf")) return null;
        return u.replace("/blob/", "/resolve/");
    }

    /** Adds an on-device GGUF to her list (not downloaded yet). Returns the new id. */
    static String addGguf(String url, String sha) throws Exception {
        if (true) throw new Exception("Sevz runs only on Sevz core (Termux, this tablet) in this version, so other models can't be added.");   // r5
        String u = hfUrl(url);
        if (u == null) throw new Exception("Paste a Hugging Face link to a .gguf file (https://huggingface.co/…/resolve/main/model.gguf).");
        if (sha != null && !sha.trim().isEmpty() && !sha.trim().matches("[0-9a-fA-F]{64}")) throw new Exception("The sha256 must be 64 hex characters (or leave it empty).");
        String file = u.substring(u.lastIndexOf('/') + 1).replaceAll("[^A-Za-z0-9._-]", "_");
        String id = CUSTOM_LOCAL_PREFIX + file;
        if (find(id) != null) throw new Exception("That model is already in your list.");
        JSONArray c = custom();
        c.put(new JSONObject().put("id", id).put("label", "On-device: " + file + " (added by you)").put("url", u).put("sha", sha == null ? "" : sha.trim().toLowerCase(Locale.US)).put("file", file));
        S.p().edit().putString("customModels", c.toString()).apply();
        S.t("models: added on-device GGUF " + file + " from " + u + (sha == null || sha.trim().isEmpty() ? " (no sha256 given)" : " (sha256 given)"));
        return id;
    }

    /** Removes a model from her list; for on-device models also deletes its downloaded file. Returns bytes freed, or throws. */
    static long delete(Context c, String id) throws Exception {
        List<M> all = list();
        if (all.size() <= 1) throw new Exception("Sevz needs at least one model, so the last one can't be removed.");
        M m = find(id); if (m == null) throw new Exception("That model isn't in your list.");
        long freed = 0;
        if (m.onDevice) {
            if (LocalLlm.loaded()) LocalLlm.unload();
            File f = fileFor(c, id);
            if (f != null) {
                for (File x : new File[]{f, new File(f.getPath() + ".part")}) if (x.exists()) { long n = x.length(); if (x.delete()) freed += n; }
            }
        }
        if (m.builtIn) { Set<String> h = hidden(); h.add(id); S.p().edit().putStringSet("hiddenModels", h).apply(); }
        else {
            JSONArray cs = custom(), out = new JSONArray();
            for (int i = 0; i < cs.length(); i++) { JSONObject o = cs.optJSONObject(i); if (o != null && !id.equals(o.optString("id"))) out.put(o); }
            S.p().edit().putString("customModels", out.toString()).apply();
        }
        for (String pref : new String[]{"modelVideo", "modelPictures"}) if (id.equals(S.p().getString(pref, null))) { S.p().edit().remove(pref).apply(); S.t("models: " + pref + " pointed at the removed model; reset"); }
        if (id.equals(S.model())) { String next = list().get(0).id; S.p().edit().putString("model", next).apply(); S.t("models: the selected model was removed; now using " + next); }
        S.t("models: removed " + id + (m.onDevice ? ", freed " + freed + " bytes" : ""));
        return freed;
    }

    /** Puts every hidden built-in back. */
    static void restoreBuiltIns() { S.p().edit().remove("hiddenModels").apply(); }
}
