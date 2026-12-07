package com.skorpadel.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.SoundPool;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** Memutar efek (SoundPool) dan antrean klip suara pembawa acara (MediaPlayer). */
public class SoundBoard {
    private final Context ctx;
    private SoundPool pool;
    private final HashMap<String, Integer> fxIds = new HashMap<>();
    private final ArrayList<Object> queue = new ArrayList<>(); // Integer = klip, String = teks TTS
    private TextToSpeech tts;
    private final Handler main = new Handler(Looper.getMainLooper());
    private MediaPlayer player;

    public SoundBoard(Context c) {
        ctx = c.getApplicationContext();
        AudioAttributes aa = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        pool = new SoundPool.Builder().setMaxStreams(4).setAudioAttributes(aa).build();
        for (String n : new String[]{"ding", "cheer", "cheer_big", "fanfare"}) {
            int res = ctx.getResources().getIdentifier("fx_" + n, "raw", ctx.getPackageName());
            if (res != 0) fxIds.put(n, pool.load(ctx, res, 1));
        }
    }

    public void playFx(String name, float vol) {
        Integer id = fxIds.get(name);
        if (id == null || pool == null) return;
        pool.play(id, vol, vol, 1, 0, 1f);
    }

    public void setTts(TextToSpeech t) {
        tts = t;
        if (tts == null) return;
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) { }
            @Override public void onDone(String id) { advance(id); }
            @Override public void onError(String id) { advance(id); }
            private void advance(final String id) {
                if (!id.startsWith("sb")) return;
                main.post(new Runnable() { @Override public void run() {
                    if (id.equals("sb" + generation)) next();
                }});
            }
        });
    }

    /** Hentikan suara yang sedang berjalan lalu putar klip berurutan. Item "tts:teks" dibacakan TTS. */
    public void playClips(List<String> names, int delayMs) {
        stopVoice();
        for (String n : names) {
            if (n.startsWith("tts:")) { queue.add(n.substring(4)); continue; }
            if (n.startsWith("file:")) { queue.add(new java.io.File(n.substring(5))); continue; }
            int res = ctx.getResources().getIdentifier("v_" + n, "raw", ctx.getPackageName());
            if (res != 0) queue.add(res);
        }
        if (delayMs > 0) {
            final int gen = ++generation;
            main.postDelayed(new Runnable() {
                @Override public void run() { if (gen == generation) next(); }
            }, delayMs);
        } else {
            next();
        }
    }

    private int generation = 0;

    private void next() {
        if (queue.isEmpty()) return;
        Object item = queue.remove(0);
        if (item instanceof String) {
            if (tts == null) { next(); return; }
            try {
                Bundle b = new Bundle();
                b.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f);
                int r = tts.speak((String) item, TextToSpeech.QUEUE_FLUSH, b, "sb" + generation);
                if (r != TextToSpeech.SUCCESS) next();
            } catch (Exception e) { next(); }
            return;
        }
        try {
            if (item instanceof java.io.File) {
                player = new MediaPlayer();
                player.setDataSource(((java.io.File) item).getAbsolutePath());
                player.prepare();
            } else {
                player = MediaPlayer.create(ctx, (Integer) item);
            }
            if (player == null) { next(); return; }
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer mp) {
                    mp.release();
                    if (player == mp) player = null;
                    next();
                }
            });
            player.start();
        } catch (Exception e) {
            player = null;
            next();
        }
    }

    public void stopVoice() {
        generation++;
        queue.clear();
        if (tts != null) { try { tts.stop(); } catch (Exception ignored) { } }
        if (player != null) {
            try { player.stop(); } catch (Exception ignored) { }
            try { player.release(); } catch (Exception ignored) { }
            player = null;
        }
    }

    public void release() {
        stopVoice();
        if (pool != null) { pool.release(); pool = null; }
    }
}
