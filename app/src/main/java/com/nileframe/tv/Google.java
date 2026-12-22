package com.nileframe.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Google sign-in for TVs (device flow) + Google Photos Picker API. NileFrame v1 */
final class Google {

    static final String SCOPE = "https://www.googleapis.com/auth/photospicker.mediaitems.readonly";

    final Context ctx;
    final SharedPreferences prefs;
    String clientId, clientSecret;
    String accessToken;
    long accessExpires;

    Google(Context c) {
        ctx = c.getApplicationContext();
        prefs = ctx.getSharedPreferences("nileframe", Context.MODE_PRIVATE);
        try (InputStream in = ctx.getAssets().open("google-client.txt")) {
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                if (clientId == null) clientId = line;
                else if (clientSecret == null) clientSecret = line;
            }
        } catch (Exception ignored) { }
    }

    boolean configured() {
        return clientId != null && clientId.endsWith(".apps.googleusercontent.com") && clientSecret != null;
    }

    boolean signedIn() { return prefs.getString("refresh", null) != null; }

    void signOut() { prefs.edit().remove("refresh").apply(); accessToken = null; }

    // ---------- device flow ----------
    static final class DeviceCode { String deviceCode, userCode, url; int interval = 5; long expiresAt; }

    DeviceCode startSignIn() throws Exception {
        JSONObject j = postForm("https://oauth2.googleapis.com/device/code",
                "client_id=" + enc(clientId) + "&scope=" + enc(SCOPE));
        if (j.has("error") || !j.has("device_code"))
            throw new Exception("google: " + j.optString("error", "?") + " - " + j.optString("error_description", j.toString()));
        DeviceCode d = new DeviceCode();
        d.deviceCode = j.getString("device_code");
        d.userCode = j.getString("user_code");
        d.url = j.optString("verification_url", "https://www.google.com/device");
        d.interval = Math.max(5, j.optInt("interval", 5));
        d.expiresAt = System.currentTimeMillis() + j.optInt("expires_in", 1800) * 1000L;
        return d;
    }

    /** returns true when signed in, false while still waiting; throws when refused/expired */
    boolean pollSignIn(DeviceCode d) throws Exception {
        JSONObject j = postForm("https://oauth2.googleapis.com/token",
                "client_id=" + enc(clientId) + "&client_secret=" + enc(clientSecret)
                        + "&device_code=" + enc(d.deviceCode)
                        + "&grant_type=" + enc("urn:ietf:params:oauth:grant-type:device_code"));
        String err = j.optString("error", "");
        if (err.equals("authorization_pending")) return false;
        if (err.equals("slow_down")) { d.interval += 5; return false; }
        if (!err.isEmpty()) throw new Exception(err);
        String rt = j.optString("refresh_token", null);
        if (rt != null) prefs.edit().putString("refresh", rt).apply();
        accessToken = j.getString("access_token");
        accessExpires = System.currentTimeMillis() + (j.optInt("expires_in", 3600) - 60) * 1000L;
        return true;
    }

    String token() throws Exception {
        if (accessToken != null && System.currentTimeMillis() < accessExpires) return accessToken;
        String rt = prefs.getString("refresh", null);
        if (rt == null) throw new Exception("not_signed_in");
        JSONObject j = postForm("https://oauth2.googleapis.com/token",
                "client_id=" + enc(clientId) + "&client_secret=" + enc(clientSecret)
                        + "&refresh_token=" + enc(rt) + "&grant_type=refresh_token");
        if (j.has("error")) {
            if ("invalid_grant".equals(j.optString("error"))) signOut();
            throw new Exception(j.optString("error"));
        }
        accessToken = j.getString("access_token");
        accessExpires = System.currentTimeMillis() + (j.optInt("expires_in", 3600) - 60) * 1000L;
        return accessToken;
    }

    // ---------- Picker API ----------
    static final class Session { String id, pickerUri; long pollMs = 5000; boolean done; }

    Session createSession() throws Exception {
        JSONObject j = request("POST", "https://photospicker.googleapis.com/v1/sessions", "{}");
        Session s = new Session();
        s.id = j.getString("id");
        s.pickerUri = j.getString("pickerUri");
        s.pollMs = durMs(j.optJSONObject("pollingConfig"), "pollInterval", 5000);
        return s;
    }

    void pollSession(Session s) throws Exception {
        JSONObject j = request("GET", "https://photospicker.googleapis.com/v1/sessions/" + s.id, null);
        s.done = j.optBoolean("mediaItemsSet", false);
        s.pollMs = durMs(j.optJSONObject("pollingConfig"), "pollInterval", s.pollMs);
    }

    static final class Item { String id, baseUrl, mime; boolean photo; }

    List<Item> listItems(Session s) throws Exception {
        List<Item> out = new ArrayList<>();
        String page = null;
        do {
            String u = "https://photospicker.googleapis.com/v1/mediaItems?sessionId=" + enc(s.id) + "&pageSize=100"
                    + (page != null ? "&pageToken=" + enc(page) : "");
            JSONObject j = request("GET", u, null);
            JSONArray a = j.optJSONArray("mediaItems");
            if (a != null) for (int i = 0; i < a.length(); i++) {
                JSONObject m = a.getJSONObject(i);
                JSONObject f = m.optJSONObject("mediaFile");
                if (f == null) continue;
                Item it = new Item();
                it.id = m.optString("id", String.valueOf(System.nanoTime()));
                it.baseUrl = f.optString("baseUrl", null);
                it.mime = f.optString("mimeType", "");
                it.photo = !"VIDEO".equals(m.optString("type")) && !it.mime.startsWith("video");
                if (it.baseUrl != null) out.add(it);
            }
            page = j.optString("nextPageToken", null);
            if (page != null && page.isEmpty()) page = null;
        } while (page != null);
        return out;
    }

    void deleteSession(Session s) {
        try { request("DELETE", "https://photospicker.googleapis.com/v1/sessions/" + s.id, null); } catch (Exception ignored) { }
    }

    /** downloads a TV-sized copy (max 1920x1080) and saves it as JPEG */
    boolean download(Item it, File dir) {
        try {
            File f = new File(dir, safe(it.id) + ".jpg");
            if (f.exists() && f.length() > 0) return true;
            HttpURLConnection c = (HttpURLConnection) new URL(it.baseUrl + "=w1920-h1080").openConnection();
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            c.setRequestProperty("Authorization", "Bearer " + token());
            if (c.getResponseCode() != 200) return false;
            byte[] data;
            try (InputStream in = c.getInputStream()) { data = readAll(in); }
            Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length);
            if (b == null) return false;
            File tmp = new File(dir, safe(it.id) + ".tmp");
            try (OutputStream o = new FileOutputStream(tmp)) { b.compress(Bitmap.CompressFormat.JPEG, 85, o); }
            b.recycle();
            return tmp.renameTo(f);
        } catch (Exception e) {
            return false;
        }
    }

    // ---------- HTTP helpers ----------
    JSONObject request(String method, String url, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        c.setRequestProperty("Authorization", "Bearer " + token());
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
        }
        int code = c.getResponseCode();
        String txt = readText(code >= 400 ? c.getErrorStream() : c.getInputStream());
        if (code >= 400) throw new Exception("HTTP " + code + ": " + shortErr(txt));
        return txt.trim().isEmpty() ? new JSONObject() : new JSONObject(txt);
    }

    static JSONObject postForm(String url, String form) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        try (OutputStream o = c.getOutputStream()) { o.write(form.getBytes(StandardCharsets.UTF_8)); }
        int code = c.getResponseCode();
        String txt = readText(code >= 400 ? c.getErrorStream() : c.getInputStream());
        JSONObject j = txt.trim().isEmpty() ? new JSONObject() : new JSONObject(txt);
        if (code >= 400 && !j.has("error")) j.put("error", "HTTP " + code);
        return j;
    }

    static String shortErr(String t) {
        try { return new JSONObject(t).getJSONObject("error").optString("message", t); }
        catch (Exception e) { return t.length() > 160 ? t.substring(0, 160) : t; }
    }

    static long durMs(JSONObject o, String key, long def) {
        if (o == null) return def;
        String s = o.optString(key, "");
        try { if (s.endsWith("s")) return Math.max(2000, (long) (Double.parseDouble(s.substring(0, s.length() - 1)) * 1000)); }
        catch (Exception ignored) { }
        return def;
    }

    static String readText(InputStream in) throws Exception {
        if (in == null) return "";
        try (InputStream i = in) { return new String(readAll(i), StandardCharsets.UTF_8); }
    }

    static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        return b.toByteArray();
    }

    static String enc(String s) throws Exception { return URLEncoder.encode(s, "UTF-8"); }

    static String safe(String id) { return id.replaceAll("[^A-Za-z0-9_-]", "_"); }
}
