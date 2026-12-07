package com.skorpadel.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashSet;
import java.util.Locale;

/** Merekam nama tim dengan suara pembawa acara lewat Speko (sekali per nama), lalu disimpan di HP. */
public class NameVoice {
    public interface Callback { void done(String name, boolean ok, String msg); }

    private static final String[] URLS = {"https://api.speko.dev/v1/synthesize", "https://api.speko.ai/v1/synthesize"};
    private static final String STYLE = "Speak like a very excited, energetic Indonesian sports arena announcer hyping up the crowd. Lively, festive, loud and enthusiastic.";
    private final File dir;
    private final HashSet<String> busy = new HashSet<>();
    private final Handler main = new Handler(Looper.getMainLooper());

    public NameVoice(Context c) {
        dir = new File(c.getFilesDir(), "names");
        dir.mkdirs();
    }

    public static String slug(String name) {
        String s = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (s.length() > 60) s = s.substring(0, 60) + "_" + Integer.toHexString(name.trim().hashCode());
        return s;
    }

    /** File rekaman nama, atau null bila belum ada. */
    public File find(String name) {
        String s = slug(name);
        if (s.length() == 0) return null;
        File f = new File(dir, s + ".wav");
        if (f.exists() && f.length() > 100) return f;
        f = new File(dir, s + ".mp3");
        if (f.exists() && f.length() > 100) return f;
        return null;
    }

    public void ensure(final String name, final String apiKey, final Callback cb) {
        if (find(name) != null) return;
        final String s = slug(name);
        if (s.length() == 0 || apiKey == null || apiKey.trim().length() == 0) return;
        synchronized (busy) { if (!busy.add(s)) return; }
        new Thread(new Runnable() {
            @Override public void run() {
                boolean ok = false; String msg = "";
                try {
                    String text = name.trim(); if (!text.matches("(?s).*[.!?]$")) text += "!";
                    StringBuilder errs = new StringBuilder();
                    for (String url : URLS) {
                        for (int attempt = 0; attempt < 2 && !ok; attempt++) {
                            String m;
                            try {
                                m = request(url, text, apiKey.trim(), s, attempt == 0);
                            } catch (Exception e) {
                                m = e.getClass().getSimpleName() + ": " + e.getMessage();
                            }
                            if (m == null) ok = true;
                            else errs.append(url.replace("https://", "").replace("/v1/synthesize", "")).append(" → ").append(m).append("\n");
                        }
                        if (ok) break;
                    }
                    msg = ok ? "" : errs.toString().trim();
                } catch (Exception e) {
                    msg = e.getClass().getSimpleName() + ": " + e.getMessage();
                }
                synchronized (busy) { busy.remove(s); }
                final boolean fOk = ok; final String fMsg = msg;
                if (cb != null) main.post(new Runnable() { @Override public void run() { cb.done(name, fOk, fMsg); } });
            }
        }).start();
    }

    /** Mengembalikan null jika berhasil, atau pesan galat. */
    private String request(String urlStr, String text, String key, String s, boolean withStyle) throws Exception {
        JSONObject body = new JSONObject();
        body.put("text", text);
        body.put("intent", new JSONObject().put("language", "id"));
        body.put("voice", "Puck");
        body.put("constraints", new JSONObject().put("allowedProviders",
                new JSONObject().put("tts", new JSONArray().put("google-tts"))));
        if (withStyle) body.put("instructions", STYLE);
        HttpURLConnection con = (HttpURLConnection) new URL(urlStr).openConnection();
        con.setConnectTimeout(15000);
        con.setReadTimeout(45000);
        con.setRequestMethod("POST");
        con.setDoOutput(true);
        con.setRequestProperty("Authorization", "Bearer " + key);
        con.setRequestProperty("Content-Type", "application/json");
        con.setRequestProperty("Accept", "audio/wav, audio/mpeg, audio/*, application/json");
        OutputStream os = con.getOutputStream();
        os.write(body.toString().getBytes("UTF-8"));
        os.close();
        int code = con.getResponseCode();
        InputStream in = code >= 400 ? con.getErrorStream() : con.getInputStream();
        byte[] data = readAll(in);
        if (code >= 400) {
            String t = new String(data, "UTF-8");
            return "HTTP " + code + " " + (t.length() > 160 ? t.substring(0, 160) : t);
        }
        String ct = con.getContentType() == null ? "" : con.getContentType().toLowerCase(Locale.ROOT);
        if (ct.contains("json")) {
            JSONObject j = new JSONObject(new String(data, "UTF-8"));
            if (j.has("data") && j.get("data") instanceof JSONObject) j = j.getJSONObject("data");
            if (j.has("audio_base64")) {
                data = Base64.decode(j.getString("audio_base64"), Base64.DEFAULT);
                ct = j.optString("content_type", "audio/wav").toLowerCase(Locale.ROOT);
            } else if (j.has("url")) {
                HttpURLConnection c2 = (HttpURLConnection) new URL(j.getString("url")).openConnection();
                data = readAll(c2.getInputStream());
                ct = j.optString("content_type", c2.getContentType() == null ? "audio/wav" : c2.getContentType()).toLowerCase(Locale.ROOT);
            } else {
                return "Format jawaban tidak dikenal";
            }
        }
        if (data.length < 200) return "Audio kosong";
        String ext;
        if (ct.contains("mpeg") || ct.contains("mp3")) ext = ".mp3";
        else if (ct.contains("pcm") || ct.contains("l16") || !startsWith(data, "RIFF")) {
            int rate = 24000;
            java.util.regex.Matcher mm = java.util.regex.Pattern.compile("rate=(\\d+)").matcher(ct);
            if (mm.find()) rate = Integer.parseInt(mm.group(1));
            if (startsWith(data, "ID3") || (data[0] & 0xFF) == 0xFF) ext = ".mp3";
            else { data = wav(data, rate); ext = ".wav"; }
        } else ext = ".wav";
        File tmp = new File(dir, s + ".tmp");
        FileOutputStream fo = new FileOutputStream(tmp);
        fo.write(data);
        fo.close();
        if (!tmp.renameTo(new File(dir, s + ext))) return "Gagal menyimpan";
        return null;
    }

    private static boolean startsWith(byte[] d, String p) {
        if (d.length < p.length()) return false;
        for (int i = 0; i < p.length(); i++) if (d[i] != (byte) p.charAt(i)) return false;
        return true;
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        if (in == null) return bo.toByteArray();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return bo.toByteArray();
    }

    private static byte[] wav(byte[] pcm, int rate) {
        int len = pcm.length;
        byte[] h = new byte[44];
        String riff = "RIFF", wave = "WAVEfmt ", data = "data";
        for (int i = 0; i < 4; i++) h[i] = (byte) riff.charAt(i);
        le(h, 4, 36 + len);
        for (int i = 0; i < 8; i++) h[8 + i] = (byte) wave.charAt(i);
        le(h, 16, 16); h[20] = 1; h[22] = 1;
        le(h, 24, rate); le(h, 28, rate * 2); h[32] = 2; h[34] = 16;
        for (int i = 0; i < 4; i++) h[36 + i] = (byte) data.charAt(i);
        le(h, 40, len);
        byte[] out = new byte[44 + len];
        System.arraycopy(h, 0, out, 0, 44);
        System.arraycopy(pcm, 0, out, 44, len);
        return out;
    }

    private static void le(byte[] b, int o, int v) {
        b[o] = (byte) v; b[o + 1] = (byte) (v >> 8); b[o + 2] = (byte) (v >> 16); b[o + 3] = (byte) (v >> 24);
    }
}
