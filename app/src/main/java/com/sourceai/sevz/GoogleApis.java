package com.sourceai.sevz;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.*;

/**
 * 0.1.29 real REST clients behind Kate's OAuth tokens (all network calls run off the UI thread):
 *  - Google Drive v3: list the files Sevz may see (drive.file) and sync Sevz's shared memory to the private
 *    app-data folder (drive.appdata) as sevz-memory.json.
 *  - Google Home via Smart Device Management (SDM): list real devices of Kate's Device Access project and run
 *    real commands, reading the device back afterwards. API gap (honest): SDM exposes Nest thermostats,
 *    cameras, doorbells and displays only; lights, plugs, locks, alarms and garage doors are not in SDM, so
 *    Sevz can't control those through it (the Android Google Home APIs need Google partner approval).
 */
final class GoogleApis {
    private GoogleApis() {}
    static final String DRIVE_FILES = "https://www.googleapis.com/drive/v3/files";
    static final String DRIVE_UPLOAD = "https://www.googleapis.com/upload/drive/v3/files";
    static final String SDM_BASE = "https://smartdevicemanagement.googleapis.com/v1/enterprises/";
    static final String MEMORY_FILE = "sevz-memory.json";
    static final String SDM_GAP = "Google's Smart Device Management API only covers Nest thermostats, cameras, doorbells and displays. Lights, plugs, locks, alarms and garage doors aren't available through it, so Sevz can't control those yet.";

    static String call(String method, String url, String token, String contentType, byte[] body) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(10000); h.setReadTimeout(30000);
        if ("PATCH".equals(method)) { h.setRequestMethod("POST"); h.setRequestProperty("X-HTTP-Method-Override", "PATCH"); } else h.setRequestMethod(method);
        h.setRequestProperty("Authorization", "Bearer " + token);
        if (body != null) { h.setDoOutput(true); h.setRequestProperty("Content-Type", contentType); try (OutputStream o = h.getOutputStream()) { o.write(body); } }
        int code = h.getResponseCode(); InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
        String text = in == null ? "" : new String(HydrationManager.readAll(in), "UTF-8"); h.disconnect();
        if (code < 200 || code >= 300) { String m = text; try { m = new JSONObject(text).getJSONObject("error").optString("message", text); } catch (Exception ignored) {} throw new Exception("HTTP " + code + " " + m); }
        return text;
    }
    static String q(String s) { try { return URLEncoder.encode(s, "UTF-8").replace("+", "%20"); } catch (Exception e) { return s; } }

    // ---------------- Drive ----------------
    static List<String> driveList(Context c) throws Exception {
        String tok = GoogleOAuth.accessToken(c, OAuthPkce.DRIVE); if (tok == null) throw new Exception("Google Drive isn't linked");
        List<String> out = new ArrayList<>();
        for (String space : new String[]{"drive", "appDataFolder"}) {
            JSONArray f = new JSONObject(call("GET", DRIVE_FILES + "?spaces=" + space + "&pageSize=50&orderBy=" + q("modifiedTime desc") + "&q=" + q("trashed=false") + "&fields=" + q("files(id,name,modifiedTime,size)"), tok, null, null)).optJSONArray("files");
            if (f != null) for (int i = 0; i < f.length(); i++) { JSONObject o = f.getJSONObject(i); out.add((space.equals("drive") ? "" : "[Sevz app data] ") + o.optString("name") + " · " + o.optString("modifiedTime").replace('T', ' ').replaceAll("\\..*", "") + (o.has("size") ? " · " + o.optLong("size") + " bytes" : "")); }
        }
        return out;
    }
    /** Uploads the shared memory (newest 500 rows) to appDataFolder/sevz-memory.json, creating or updating it. */
    static String driveSyncMemory(Context c) throws Exception {
        String tok = GoogleOAuth.accessToken(c, OAuthPkce.DRIVE); if (tok == null) throw new Exception("Google Drive isn't linked");
        List<UniversalMemoryStore.Hit> rows = UniversalMemoryStore.get(c).recent(500);
        byte[] json = new JSONObject().put("app", "Source AI Sevz").put("exportedAt", System.currentTimeMillis()).put("memories", new JSONArray(UniversalMemoryStore.toJson(rows))).toString(2).getBytes("UTF-8");
        JSONArray found = new JSONObject(call("GET", DRIVE_FILES + "?spaces=appDataFolder&q=" + q("name='" + MEMORY_FILE + "' and trashed=false") + "&fields=" + q("files(id)"), tok, null, null)).optJSONArray("files");
        if (found != null && found.length() > 0) {
            call("PATCH", DRIVE_UPLOAD + "/" + found.getJSONObject(0).getString("id") + "?uploadType=media", tok, "application/json; charset=utf-8", json);
            return "Updated " + MEMORY_FILE + " in Sevz's private Drive app folder (" + rows.size() + " memories).";
        }
        String boundary = "sevz" + Long.toHexString(System.nanoTime());
        String meta = new JSONObject().put("name", MEMORY_FILE).put("parents", new JSONArray().put("appDataFolder")).put("mimeType", "application/json").toString();
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        b.write(("--" + boundary + "\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n" + meta + "\r\n--" + boundary + "\r\nContent-Type: application/json\r\n\r\n").getBytes("UTF-8"));
        b.write(json); b.write(("\r\n--" + boundary + "--\r\n").getBytes("UTF-8"));
        call("POST", DRIVE_UPLOAD + "?uploadType=multipart", tok, "multipart/related; boundary=" + boundary, b.toByteArray());
        return "Saved " + MEMORY_FILE + " to Sevz's private Drive app folder (" + rows.size() + " memories).";
    }

    /** 0.1.30 Priority 2: Google Drive manual lookup by voice (searches Drive files matching query + manual/guide/PDF). */
    static String driveFindManual(Context c, String query) throws Exception {
        String tok = GoogleOAuth.accessToken(c, OAuthPkce.DRIVE);
        if (tok == null) throw new Exception("Google Drive isn't linked");
        String clean = query == null ? "" : query.replace("'", "").trim();
        String filter = clean.isEmpty()
                ? "trashed=false and (name contains 'manual' or name contains 'guide' or mimeType='application/pdf')"
                : "trashed=false and (name contains '" + clean + "' or fullText contains '" + clean + "')";
        JSONArray files = new JSONObject(call("GET",
                DRIVE_FILES + "?spaces=drive&pageSize=8&orderBy=" + q("modifiedTime desc") + "&q=" + q(filter)
                        + "&fields=" + q("files(id,name,mimeType,modifiedTime,size)"),
                tok, null, null)).optJSONArray("files");
        if (files == null || files.length() == 0) {
            return clean.isEmpty() ? "No manuals found in Google Drive." : "No Google Drive manuals matched \"" + clean + "\".";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Found ").append(files.length()).append(" Drive file").append(files.length() == 1 ? "" : "s").append(": ");
        for (int i = 0; i < Math.min(files.length(), 4); i++) {
            JSONObject o = files.getJSONObject(i);
            if (i > 0) sb.append("; ");
            sb.append(o.optString("name"));
        }
        return sb.toString();
    }

    // ---------------- Google Home (SDM) ----------------
    static final class SdmPlatform implements SmartHomeConnector.Platform {
        private final Context c; private volatile List<SmartHomeConnector.Device> cache = Collections.emptyList();
        SdmPlatform(Context c) { this.c = c.getApplicationContext(); }
        public boolean linked() { return GoogleOAuth.linked(c, OAuthPkce.SDM) && OAuthPkce.plausibleProjectId(GoogleOAuth.sdmProject(c)); }
        public List<SmartHomeConnector.Device> devices() { return cache; }
        /** Lists the real devices of the Device Access project (network). */
        List<SmartHomeConnector.Device> refresh() throws Exception {
            String tok = GoogleOAuth.accessToken(c, OAuthPkce.SDM); if (tok == null) throw new Exception("Google Home isn't linked");
            JSONArray ds = new JSONObject(call("GET", SDM_BASE + q(GoogleOAuth.sdmProject(c)) + "/devices", tok, null, null)).optJSONArray("devices");
            List<SmartHomeConnector.Device> out = new ArrayList<>();
            if (ds != null) for (int i = 0; i < ds.length(); i++) out.add(toDevice(ds.getJSONObject(i)));
            cache = Collections.unmodifiableList(out); return cache;
        }
        static String typeOf(String sdmType) {
            if (sdmType == null) return "unknown";
            if (sdmType.endsWith(".THERMOSTAT")) return "thermostat";
            if (sdmType.endsWith(".CAMERA") || sdmType.endsWith(".DOORBELL") || sdmType.endsWith(".DISPLAY")) return "camera";
            return "unknown";
        }
        static SmartHomeConnector.Device toDevice(JSONObject o) {
            JSONObject tr = o.optJSONObject("traits"); if (tr == null) tr = new JSONObject();
            String name = tr.optJSONObject("sdm.devices.traits.Info") != null ? tr.optJSONObject("sdm.devices.traits.Info").optString("customName") : "";
            JSONArray pr = o.optJSONArray("parentRelations");
            if (name.isEmpty() && pr != null && pr.length() > 0) name = pr.optJSONObject(0).optString("displayName");
            String type = typeOf(o.optString("type"));
            if (name.isEmpty()) name = type.equals("thermostat") ? "Thermostat" : type.equals("camera") ? "Camera" : "Device";
            SmartHomeConnector.Device d = new SmartHomeConnector.Device(name, type);
            d.state.put("_resource", o.optString("name"));
            JSONObject mode = tr.optJSONObject("sdm.devices.traits.ThermostatMode"); if (mode != null) d.state.put("_mode", mode.optString("mode"));
            JSONObject amb = tr.optJSONObject("sdm.devices.traits.Temperature"); if (amb != null && amb.has("ambientTemperatureCelsius")) d.state.put("_ambientF", Math.round(cToF(amb.optDouble("ambientTemperatureCelsius"))));
            return d;
        }
        static double fToC(double f) { return (f - 32) * 5.0 / 9.0; }
        static double cToF(double c) { return c * 9.0 / 5.0 + 32; }
        public Map<String, Object> execute(SmartHomeConnector.Device d, String command, Map<String, Object> args) throws Exception {
            String tok = GoogleOAuth.accessToken(c, OAuthPkce.SDM); if (tok == null) throw new Exception("Google Home isn't linked");
            String res = String.valueOf(d.state.get("_resource"));
            if (!"thermostat".equals(d.type) || !"set_temperature".equals(command)) throw new Exception("Sevz can only set Nest thermostat temperatures through Google's SDM API right now");
            int f = (Integer) args.get("degrees"); double cel = Math.round(fToC(f) * 10) / 10.0;
            String mode = String.valueOf(d.state.get("_mode"));
            JSONObject body = new JSONObject();
            if ("HEAT".equals(mode)) body.put("command", "sdm.devices.commands.ThermostatTemperatureSetpoint.SetHeat").put("params", new JSONObject().put("heatCelsius", cel));
            else if ("COOL".equals(mode)) body.put("command", "sdm.devices.commands.ThermostatTemperatureSetpoint.SetCool").put("params", new JSONObject().put("coolCelsius", cel));
            else throw new Exception("the thermostat is in " + mode + " mode; switch it to Heat or Cool first");
            call("POST", "https://smartdevicemanagement.googleapis.com/v1/" + res + ":executeCommand", tok, "application/json; charset=utf-8", body.toString().getBytes("UTF-8"));
            JSONObject back = new JSONObject(call("GET", "https://smartdevicemanagement.googleapis.com/v1/" + res, tok, null, null));   // read the real state back
            JSONObject sp = back.optJSONObject("traits") == null ? null : back.optJSONObject("traits").optJSONObject("sdm.devices.traits.ThermostatTemperatureSetpoint");
            Map<String, Object> st = new HashMap<>();
            if (sp != null) { double v = sp.has("heatCelsius") ? sp.optDouble("heatCelsius") : sp.optDouble("coolCelsius"); if (!Double.isNaN(v)) st.put("degrees", Math.round(cToF(v)) + "°F"); }
            return st;
        }
    }
}
