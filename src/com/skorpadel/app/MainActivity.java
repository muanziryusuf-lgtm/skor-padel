package com.skorpadel.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.media.AudioManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import java.util.Locale;
import android.text.InputType;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;

public class MainActivity extends Activity {

    private static final int[] TEAM_COLORS = {0xFF0E7C66, 0xFF1F5FBF};
    private static final int BG = 0xFF0B0F14;
    private static final int BALL = 0xFFE6F53B;

    private Match match = new Match();
    private final ArrayList<String> undoStack = new ArrayList<>();
    private String[] names = {"TIM A", "TIM B"};

    private TextView[] nameTv = new TextView[2];
    private TextView[] pointTv = new TextView[2];
    private TextView[] gamesTv = new TextView[2];
    private TextView[] setsTv = new TextView[2];
    private TextView[] serveTv = new TextView[2];
    private TextView statusTv, historyTv, infoTv;

    private SharedPreferences prefs;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private int voiceMode = 0; // 0 = pembawa acara (rekaman), 1 = suara HP (TTS), 2 = mati
    private boolean fxOn = true;
    private SoundBoard board;
    private NameVoice nameVoice;
    private String apiKey = "";
    private TextView[] tagTv = new TextView[2];
    private int lang = Announcer.LANG_ID;
    private int faultCount = 0; // 1 = servis pertama fault, berikutnya servis ke-2
    private final String[] comments = {"", "", ""};
    private TextView[] faultTv = new TextView[2];
    private TextView[] juaraTv = new TextView[2];
    private Button komBtn;
    private LinearLayout midCol;
    private TextView setNumTv;
    private final TextView[] midGame = new TextView[2];
    private final TextView[] midSet = new TextView[2];
    private LinearLayout setRow;
    private int midGameH, midGameHSmall;
    private int pillMaxW = 0;
    private float pillMaxSp = 22;

    /** Perkecil huruf skor set sampai muat di ruang tengah (tidak terpotong). */
    private void fitPill() {
        if (historyTv == null || pillMaxW <= 0) return;
        float sp = pillMaxSp;
        String t = historyTv.getText().toString();
        android.graphics.Paint pt = new android.graphics.Paint(historyTv.getPaint());
        int avail = pillMaxW - historyTv.getPaddingLeft() - historyTv.getPaddingRight() - dp(4);
        while (sp > 11) {
            pt.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, getResources().getDisplayMetrics()));
            if (pt.measureText(t) <= avail) break;
            sp -= 1;
        }
        historyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
    }
    private TextView timerTv;
    private long timerBase = 0;      // ms terkumpul saat timer dijeda
    private long timerStartWall = 0; // System.currentTimeMillis() saat mulai berjalan, 0 = berhenti
    private boolean timerUserPaused = false;
    private final android.os.Handler tick = new android.os.Handler();
    private final Runnable tickRun = new Runnable() {
        @Override public void run() { updateTimer(); tick.postDelayed(this, 500); }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = getSharedPreferences("skor", MODE_PRIVATE);
        load();
        buildUi();
        refresh();
        initTts();
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        board = new SoundBoard(this);
        if (ttsReady) board.setTts(tts);
        nameVoice = new NameVoice(this);
        ensureName(0);
        ensureName(1);
    }

    /** Klip nama tim dengan suara pembawa acara (rekaman bawaan atau hasil rekam otomatis), atau null. */
    private String nameClip(int t) {
        String slug = NameVoice.slug(names[t]);
        if (slug.length() > 0 && getResources().getIdentifier("v_nm_" + slug, "raw", getPackageName()) != 0) return "nm_" + slug;
        java.io.File f = nameVoice == null ? null : nameVoice.find(names[t]);
        return f == null ? null : "file:" + f.getAbsolutePath();
    }

    private final String[] nameStatus = {"", ""};

    private void refreshStatus() {
        for (int i = 0; i < 2; i++) {
            if (tagTv[i] == null) continue;
            String st = nameClip(i) != null ? "" : nameStatus[i];
            if (voiceMode != 0) st = "";
            tagTv[i].setText(st);
            tagTv[i].setVisibility(st.length() == 0 ? View.GONE : View.VISIBLE);
        }
    }

    private boolean[] named() {
        // Nama tim selalu disebut: rekaman pembawa acara jika ada, selain itu dibacakan suara HP.
        return new boolean[]{names[0].trim().length() > 0, names[1].trim().length() > 0};
    }

    private void ensureName(final int t) {
        if (nameVoice == null || nameClip(t) != null) return;
        if (apiKey == null || apiKey.trim().length() == 0) return;
        nameStatus[t] = "🎤 merekam suara nama…";
        refreshStatus();
        nameVoice.ensure(names[t], apiKey, new NameVoice.Callback() {
            @Override public void done(String name, boolean ok, String msg) {
                for (int i = 0; i < 2; i++) if (names[i].equals(name)) nameStatus[i] = ok ? "✓ suara nama siap" : "✗ gagal rekam (ketuk nama → Rekam ulang)";
                refreshStatus();
                if (ok) Toast.makeText(MainActivity.this, "Suara nama \"" + name + "\" siap 🎤", Toast.LENGTH_SHORT).show();
                else new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Gagal merekam nama \"" + name + "\"")
                        .setMessage("Pastikan HP tersambung internet. Kirim tangkapan layar pesan ini ke pembuat aplikasi:\n\n" + msg)
                        .setPositiveButton("OK", null).show();
            }
        });
    }

    /** Ganti penanda nama (#N0/#N1) dengan rekaman nama (jika ada) atau suara HP. */
    private java.util.List<String> resolve(java.util.List<String> clips) {
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        for (String c : clips) {
            if (c.startsWith("#N")) {
                int t = c.charAt(2) - '0';
                String clip = nameClip(t);
                out.add(clip != null ? clip : "tts:" + names[t] + "!");
            } else out.add(c);
        }
        return out;
    }

    private void chooseServer() {
        if (match.isOver()) return;
        final String[] opts = {names[0], names[1]};
        new AlertDialog.Builder(this)
                .setTitle("Siapa yang servis?")
                .setSingleChoiceItems(opts, match.currentServer(), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        d.dismiss();
                        if (which != match.currentServer()) { pushUndo(); match.setServer(which); save(); refresh(); }
                        if (voiceMode == 0) {
                            if (true) {
                                java.util.ArrayList<String> c = new java.util.ArrayList<>();
                                c.add("servis_untuk"); c.add("#N" + which);
                                board.playClips(resolve(c), 0);
                            } else if (fxOn) board.playFx("ding", 0.6f);
                        } else speak((lang == Announcer.LANG_EN ? "Serving: " : "Servis untuk ") + names[which]);
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void announce(Announcer.Cue c, Match fallback) {
        if (fxOn && c.fx != null) {
            if ("fanfare".equals(c.fx)) { board.playFx("fanfare", 0.9f); board.playFx("cheer_big", 0.45f); }
            else if ("cheer".equals(c.fx)) board.playFx("cheer", 0.5f);
            else board.playFx(c.fx, 0.6f);
        }
        if (voiceMode != 0) return;
        if (c.clips.isEmpty()) return;
        int delay = !fxOn || c.fx == null ? 0 : ("fanfare".equals(c.fx) ? 1500 : ("cheer".equals(c.fx) ? 350 : 120));
        board.playClips(resolve(c.clips), delay);
    }

    // ---------- Suara ----------
    private void initTts() {
        tts = new TextToSpeech(this, new TextToSpeech.OnInitListener() {
            @Override public void onInit(int status) {
                ttsReady = status == TextToSpeech.SUCCESS;
                if (ttsReady) { applyLang(); if (board != null) board.setTts(tts); }
            }
        });
    }

    private void applyLang() {
        if (tts == null || !ttsReady) return;
        try {
            if (lang == Announcer.LANG_EN) {
                tts.setLanguage(Locale.US);
            } else {
                int r = tts.setLanguage(new Locale("id", "ID"));
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts.setLanguage(new Locale("in", "ID"));
                }
            }
            pickBestVoice();
            tts.setSpeechRate(1.05f);
            tts.setPitch(1.0f);
        } catch (Exception ignored) { }
    }

    /** Pilih suara Indonesia paling alami yang terpasang di HP (kualitas tertinggi, tanpa internet). */
    private void pickBestVoice() {
        if (android.os.Build.VERSION.SDK_INT < 21 || tts == null) return;
        try {
            String want = lang == Announcer.LANG_EN ? "en" : "id";
            android.speech.tts.Voice best = null;
            int bestScore = -1;
            for (android.speech.tts.Voice v : tts.getVoices()) {
                String l = v.getLocale().getLanguage();
                if ("in".equals(l)) l = "id";
                if (!want.equals(l)) continue;
                if (v.getFeatures() != null && v.getFeatures().contains("notInstalled")) continue;
                int sc = v.getQuality() * 10 + (v.isNetworkConnectionRequired() ? 0 : 5);
                if (v.getName().toLowerCase(java.util.Locale.ROOT).contains("local")) sc += 2;
                if (sc > bestScore) { bestScore = sc; best = v; }
            }
            if (best != null) tts.setVoice(best);
        } catch (Exception ignored) { }
    }

    private void speak(String text) {
        if (voiceMode != 1) return;
        ttsSpeak(text);
    }

    private void ttsSpeak(String text) {
        if (tts == null || !ttsReady || text == null || text.length() == 0) return;
        try {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "skor");
        } catch (Exception ignored) { }
    }

    @Override
    protected void onDestroy() {
        if (tts != null) {
            try { tts.stop(); tts.shutdown(); } catch (Exception ignored) { }
        }
        if (board != null) board.release();
        super.onDestroy();
    }

    // ---------- UI ----------
    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private TextView text(float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        if (bold) t.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        t.setIncludeFontPadding(false);
        return t;
    }

    private void buildUi() {
        boolean landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float wDp = dm.widthPixels / dm.density, hDp = dm.heightPixels / dm.density;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(10), dp(10), dp(10), dp(10));

        // Bar atas: logo MALEA (kiri), status deuce/golden (tengah), KOMENTATOR + timer (kanan)
        float rowH = landscape ? 46 : 40;
        float logoW = landscape ? 100 : 84, komW = landscape ? 130 : 104, timerW = landscape ? 110 : 96;
        android.widget.FrameLayout top = new android.widget.FrameLayout(this);
        android.widget.ImageView logo = new android.widget.ImageView(this);
        logo.setImageResource(R.drawable.logo_malea);
        logo.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        logo.setAdjustViewBounds(true);
        top.addView(logo, new android.widget.FrameLayout.LayoutParams(dp(logoW), dp(rowH), Gravity.START | Gravity.CENTER_VERTICAL));
        komBtn = button("💬 KOMENTATOR ▾", 0xFF3A2A5C, new View.OnClickListener() {
            @Override public void onClick(View v) { showCommentMenu(v); }
        });
        komBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, landscape ? 12 : 10);
        GradientDrawable kb = rounded(0xFF3A2A5C, 12); kb.setStroke(dp(1), 0xFF7B5CC4); komBtn.setBackground(kb);
        android.widget.FrameLayout.LayoutParams klp = new android.widget.FrameLayout.LayoutParams(dp(komW), dp(rowH - 6), Gravity.END | Gravity.CENTER_VERTICAL);
        klp.rightMargin = dp(timerW + 6);
        top.addView(komBtn, klp);
        timerTv = text(landscape ? 15 : 13, Color.WHITE, true);
        timerTv.setTypeface(Typeface.create("monospace", Typeface.BOLD));
        GradientDrawable tb = rounded(0xFF1D2330, 10); tb.setStroke(dp(1), 0xFF3A4558); timerTv.setBackground(tb);
        timerTv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleTimer(); }
        });
        top.addView(timerTv, new android.widget.FrameLayout.LayoutParams(dp(timerW), dp(rowH - 6), Gravity.END | Gravity.CENTER_VERTICAL));
        statusTv = text(landscape ? 24 : 16, BALL, true);
        statusTv.setLetterSpacing(0.12f);
        statusTv.setSingleLine(true);
        android.widget.FrameLayout.LayoutParams slp0 = new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(rowH), Gravity.CENTER);
        slp0.leftMargin = dp(logoW + 6);
        slp0.rightMargin = dp(landscape ? logoW + 6 : komW + timerW + 12);
        if (!landscape) { slp0.leftMargin = 0; slp0.rightMargin = 0; slp0.topMargin = dp(rowH); }
        top.addView(statusTv, slp0);
        historyTv = text(20, 0xFF111111, true); // tidak ditampilkan lagi (permintaan pengguna)
        root.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(landscape ? rowH + 2 : rowH * 2)));
        View gapTop = new View(this);
        root.addView(gapTop, new LinearLayout.LayoutParams(1, dp(6)));

        // Kolom tengah: SET n, GAME (warna tim), FAULT SERVIS
        float panelHc = landscape ? hDp - 20 - (rowH + 2) - 6 - 8 - 38 : 200;
        float gameH = landscape ? Math.max(64, Math.min(140, panelHc - 140)) : 70;
        float midW = landscape ? 150 : 0;
        midCol = new LinearLayout(this);
        midCol.setOrientation(landscape ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        midCol.setGravity(Gravity.CENTER);
        setNumTv = text(landscape ? 28 : 20, 0xFF111111, true);
        setNumTv.setLetterSpacing(0.08f);
        GradientDrawable snb = rounded(0xFFF5B700, 12); setNumTv.setBackground(snb);
        if (android.os.Build.VERSION.SDK_INT >= 21) setNumTv.setElevation(dp(4));
        LinearLayout.LayoutParams snlp = landscape ? new LinearLayout.LayoutParams(dp(midW - 4), dp(Math.min(52, Math.max(40, gameH * 0.45f))))
                : new LinearLayout.LayoutParams(dp(90), dp(56));
        if (landscape) snlp.bottomMargin = dp(6); else snlp.rightMargin = dp(10);
        midCol.addView(setNumTv, snlp);
        LinearLayout gameBox = new LinearLayout(this);
        gameBox.setOrientation(LinearLayout.VERTICAL);
        gameBox.setGravity(Gravity.CENTER);
        TextView gl = text(landscape ? 13 : 11, 0xFFB8C2CC, true);
        gl.setText("GAME");
        gl.setLetterSpacing(0.3f);
        gameBox.addView(gl, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout gr = new LinearLayout(this);
        for (int k = 0; k < 2; k++) {
            midGame[k] = text(landscape ? Math.min(80, gameH * 0.62f) : 40, Color.WHITE, true);
            LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(landscape ? (midW - 10) / 2f : 56), landscape ? ViewGroup.LayoutParams.MATCH_PARENT : dp(56));
            if (landscape) {
                final TextView gt = midGame[k];
                gt.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                    @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                        int hh = b - t;
                        if (hh <= 0 || hh == ob - ot) return;
                        final float px = Math.min(dp(80), hh * 0.68f);
                        gt.post(new Runnable() { @Override public void run() { gt.setTextSize(TypedValue.COMPLEX_UNIT_PX, px); } });
                    }
                });
            }
            if (k == 1) glp.leftMargin = dp(6);
            gr.addView(midGame[k], glp);
        }
        LinearLayout.LayoutParams grlp = landscape
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 0, 1f)
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        grlp.topMargin = dp(3);
        gameBox.addView(gr, grlp);
        if (landscape) {
            // GAME mengisi sisa ruang (maks 140dp), jadi SET n, SET MENANG dan FAULT SERVIS selalu muat
            LinearLayout.LayoutParams gbl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 0, 1f);
            midCol.addView(gameBox, gbl);
        } else midCol.addView(gameBox);
        midGameH = dp(landscape ? gameH : 56);
        midGameHSmall = dp(landscape ? Math.max(56, gameH * 0.7f) : 56);
        setRow = new LinearLayout(this);
        setRow.setOrientation(LinearLayout.VERTICAL);
        setRow.setGravity(Gravity.CENTER);
        TextView sl = text(landscape ? 12 : 10, 0xFFB8C2CC, true);
        sl.setText("SET MENANG");
        sl.setLetterSpacing(0.2f);
        setRow.addView(sl);
        LinearLayout sr = new LinearLayout(this);
        for (int k = 0; k < 2; k++) {
            midSet[k] = text(landscape ? 26 : 22, Color.WHITE, true);
            LinearLayout.LayoutParams sp2 = new LinearLayout.LayoutParams(dp(landscape ? (midW - 10) / 2f : 44), dp(landscape ? 38 : 40));
            if (k == 1) sp2.leftMargin = dp(6);
            sr.addView(midSet[k], sp2);
        }
        LinearLayout.LayoutParams srl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srl.topMargin = dp(3);
        setRow.addView(sr, srl);
        LinearLayout.LayoutParams setRowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (landscape) setRowLp.topMargin = dp(5); else setRowLp.leftMargin = dp(10);
        midCol.addView(setRow, setRowLp);
        Button faultBtn = button("⚠ FAULT SERVIS", 0xFFB8860B, new View.OnClickListener() {
            @Override public void onClick(View v) { fault(); }
        });
        faultBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, landscape ? 12 : 11);
        LinearLayout.LayoutParams fblp = landscape ? new LinearLayout.LayoutParams(dp(midW - 4), dp(32))
                : new LinearLayout.LayoutParams(dp(110), dp(48));
        if (landscape) fblp.topMargin = dp(7); else fblp.leftMargin = dp(10);
        midCol.addView(faultBtn, fblp);

        // Panel tim
        LinearLayout panels = new LinearLayout(this);
        panelsLayout = panels;
        isLandscape = landscape;
        panels.setOrientation(landscape ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        float panelW = landscape ? (wDp - 40) / 2f : wDp - 20;
        float panelH = landscape ? hDp - 150 : (hDp - 230) / 2f;
        float pointSp = Math.max(40, Math.min(panelW * 0.45f, (panelH - 100) * 0.85f));
        statNumSp = landscape ? Math.max(20, Math.min(28, (hDp - 150) * 0.09f)) : 22;

        for (int i = 0; i < 2; i++) {
            final int team = i;
            LinearLayout p = new LinearLayout(this);
            p.setOrientation(LinearLayout.VERTICAL);
            p.setGravity(Gravity.CENTER);
            p.setBackground(rounded(TEAM_COLORS[i], 22));
            p.setPadding(dp(10), dp(8), dp(10), dp(8));
            p.setClickable(true);
            p.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { scorePoint(team, v); }
            });

            LinearLayout nameRow = new LinearLayout(this);
            nameRow.setGravity(Gravity.CENTER);
            serveTv[i] = new TextView(this);
            serveTv[i].setBackgroundResource(R.drawable.ball);
            nameTv[i] = text(landscape ? 30 : 24, Color.WHITE, true);
            nameTv[i].setSingleLine(true);
            nameTv[i].setEllipsize(android.text.TextUtils.TruncateAt.END);
            nameTv[i].setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { editName(team); }
            });
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(28), dp(28));
            blp.rightMargin = dp(10);
            nameRow.addView(serveTv[i], blp);
            nameRow.addView(nameTv[i], new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            p.addView(nameRow);
            tagTv[i] = text(13, 0xCCFFFFFF, true);
            tagTv[i].setText(i == 0 ? "TIM HIJAU" : "TIM BIRU");
            tagTv[i].setLetterSpacing(0.15f);
            p.addView(tagTv[i]);
            faultTv[i] = text(14, 0xFF1A1A1A, true);
            faultTv[i].setText("⚠ SERVIS KE-2");
            faultTv[i].setBackground(rounded(0xFFF5B700, 20));
            faultTv[i].setPadding(dp(12), dp(4), dp(12), dp(4));
            faultTv[i].setVisibility(View.GONE);
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            flp.setMargins(0, dp(4), 0, 0);
            p.addView(faultTv[i], flp);
            juaraTv[i] = text(landscape ? 22 : 18, 0xFF111111, true);
            juaraTv[i].setText("🏆  JUARA");
            juaraTv[i].setLetterSpacing(0.1f);
            juaraTv[i].setBackground(rounded(0xFFF5B700, 12));
            juaraTv[i].setPadding(dp(18), dp(4), dp(18), dp(4));
            if (android.os.Build.VERSION.SDK_INT >= 21) juaraTv[i].setElevation(dp(4));
            juaraTv[i].setVisibility(View.GONE);
            LinearLayout.LayoutParams jlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            jlp.setMargins(0, dp(6), 0, 0);
            p.addView(juaraTv[i], jlp);

            pointTv[i] = new TextView(this) {
                private final android.graphics.Rect rb = new android.graphics.Rect();
                @Override protected void onDraw(android.graphics.Canvas c) {
                    // gambar angka tepat di tengah berdasarkan bentuk hurufnya (tidak terpotong walau sangat besar)
                    String tx = getText().toString();
                    if (tx.length() == 0) return;
                    android.graphics.Paint pp = getPaint();
                    pp.setColor(getCurrentTextColor());
                    pp.getTextBounds(tx, 0, tx.length(), rb);
                    float x = (getWidth() - pp.measureText(tx)) / 2f;
                    float y = getHeight() / 2f - rb.exactCenterY();
                    c.drawText(tx, x, y, pp);
                }
            };
            pointTv[i].setTextSize(TypedValue.COMPLEX_UNIT_SP, pointSp);
            pointTv[i].setTextColor(Color.WHITE);
            pointTv[i].setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            pointTv[i].setIncludeFontPadding(false);
            pointTv[i].setSingleLine(true);
            pointTv[i].addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                    int h = b - t, w = r - l;
                    if (h <= 0 || (h == ob - ot && w == or - ol && v.getTag() != null)) return;
                    v.setTag("fit");
                    // tinggi angka (cap height ~0.72 em) mengisi ~92% ruang; lebar "50" ~1.15 em
                    float px = Math.min(h * 0.92f / 0.72f, w * 0.92f / 1.2f);
                    final TextView tv = (TextView) v;
                    final float fpx = px;
                    tv.post(new Runnable() { @Override public void run() { tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, fpx); } });
                }
            });
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            p.addView(pointTv[i], plp);

            gamesTv[i] = statBox();
            setsTv[i] = statBox();

            LinearLayout.LayoutParams lp = landscape
                    ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                    : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            if (landscape) lp.setMargins(i == 0 ? 0 : dp(5), 0, i == 0 ? dp(5) : 0, 0);
            else lp.setMargins(0, i == 0 ? 0 : dp(5), 0, i == 0 ? dp(5) : 0);
            panelViews[i] = p;
            panels.addView(p, lp);
        }
        root.addView(panels, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        applySides();

        infoTv = text(13, 0xFF7F8B96, false);
        infoTv.setPadding(0, dp(6), 0, dp(4));
        // keterangan tidak ditampilkan (permintaan pengguna)
        View gap = new View(this);
        root.addView(gap, new LinearLayout.LayoutParams(1, dp(8)));

        // Tombol bawah
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.addView(button("↶ UNDO", 0xFF2A3440, new View.OnClickListener() {
            @Override public void onClick(View v) { undo(); }
        }), btnLp());
        bar.addView(button(landscape ? "⇄ TUKAR POSISI" : "⇄ TUKAR\nPOSISI", 0xFF2A3440, new View.OnClickListener() {
            @Override public void onClick(View v) { swapSides(); }
        }), btnLp());
        bar.addView(ballButton("SERVIS", 0xFF2A3440, new View.OnClickListener() {
            @Override public void onClick(View v) { chooseServer(); }
        }), btnLp());
        bar.addView(button("☰ MENU", 0xFF2A3440, new View.OnClickListener() {
            @Override public void onClick(View v) { showSettings(); }
        }), btnLp());
        bar.addView(button("↻ RESET", 0xFF7A1F1F, new View.OnClickListener() {
            @Override public void onClick(View v) { confirmReset(); }
        }), btnLp());
        if (!landscape) for (int bi = 0; bi < bar.getChildCount(); bi++) ((Button) bar.getChildAt(bi)).setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        root.addView(bar);

        setContentView(root);
    }

    private View scrollOf(View v) {
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(v);
        return sv;
    }

    private LinearLayout panelsLayout;
    private final View[] panelViews = new View[2];
    private boolean isLandscape;
    private boolean swapped = false;

    /** Kotak GAME menyesuaikan sisa tinggi kolom tengah supaya SET dan FAULT SERVIS tidak terpotong. */
    private void fitMidCol(View snum, View glab, View fbtn) {
        int avail = midCol.getHeight();
        if (avail <= 0) return;
        int used = snum.getHeight() + dp(6) + glab.getHeight() + dp(3) + fbtn.getHeight() + dp(7) + dp(10);
        if (setRow.getVisibility() == View.VISIBLE) used += setRow.getHeight() + dp(5);
        int want = Math.max(dp(34), Math.min(dp(140), avail - used));
        for (int k = 0; k < 2; k++) {
            final TextView g = midGame[k];
            final ViewGroup.LayoutParams lp = g.getLayoutParams();
            if (Math.abs(lp.height - want) > 1) {
                lp.height = want;
                final float px = Math.min(dp(80), want * 0.7f);
                g.post(new Runnable() { @Override public void run() {
                    g.setTextSize(TypedValue.COMPLEX_UNIT_PX, px); g.setLayoutParams(lp); } });
            }
        }
    }

    /** Susun panel sesuai posisi (tukar posisi hanya mengubah tampilan, skor tetap). */
    private void applySides() {
        if (panelsLayout == null) return;
        panelsLayout.removeAllViews();
        if (midCol != null && midCol.getParent() != null) ((ViewGroup) midCol.getParent()).removeView(midCol);
        for (int slot = 0; slot < 2; slot++) {
            if (slot == 1 && midCol != null) {
                LinearLayout.LayoutParams mlp = isLandscape
                        ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (isLandscape) mlp.setMargins(dp(3), 0, dp(3), 0); else mlp.setMargins(0, dp(3), 0, dp(3));
                panelsLayout.addView(midCol, mlp);
            }
            View v = panelViews[swapped ? 1 - slot : slot];
            LinearLayout.LayoutParams lp = isLandscape
                    ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                    : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            if (isLandscape) lp.setMargins(slot == 0 ? 0 : dp(5), 0, slot == 0 ? dp(5) : 0, 0);
            else lp.setMargins(0, slot == 0 ? 0 : dp(5), 0, slot == 0 ? dp(5) : 0);
            panelsLayout.addView(v, lp);
        }
    }

    private void swapSides() {
        swapped = !swapped;
        applySides();
        refresh();
        save();
        if (fxOn && board != null) board.playFx("ding", 0.5f);
        Toast.makeText(this, "Posisi tim ditukar", Toast.LENGTH_SHORT).show();
    }

    private float statNumSp = 34;

    private TextView statBox() {
        TextView t = text(13, Color.WHITE, true);
        t.setBackground(rounded(0x38000000, 12));
        t.setPadding(dp(6), dp(2), dp(6), dp(2));
        t.setMinHeight(dp(34));
        return t;
    }

    /** Label kecil (SET/GAME) di atas angka besar. */
    private CharSequence stat(String label, int n) {
        String num = String.valueOf(n);
        android.text.SpannableString sp = new android.text.SpannableString(label + "   " + num);
        sp.setSpan(new android.text.style.ForegroundColorSpan(0xD9FFFFFF), 0, label.length(), 0);
        sp.setSpan(new android.text.style.AbsoluteSizeSpan((int) statNumSp, true), label.length() + 3, sp.length(), 0);
        return sp;
    }

    private LinearLayout.LayoutParams btnLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(38), 1f);
        lp.setMargins(dp(4), 0, dp(4), 0);
        return lp;
    }

    private Button ballButton(String label, int color, View.OnClickListener l) {
        Button b = button(label, color, l);
        android.graphics.drawable.Drawable d = getResources().getDrawable(R.drawable.ball);
        d.setBounds(0, 0, dp(18), dp(18));
        android.text.SpannableString sp = new android.text.SpannableString("\u00A0 " + label);
        sp.setSpan(new android.text.style.ImageSpan(d, android.text.style.DynamicDrawableSpan.ALIGN_BOTTOM), 0, 1, 0);
        b.setText(sp);
        return b;
    }

    private Button button(String label, int color, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        b.setPadding(0, 0, 0, 0);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setAllCaps(false);
        b.setBackground(rounded(color, 14));
        b.setOnClickListener(l);
        return b;
    }

    /** Teks skor set; L = tim yang tampil di kiri layar. */
    private String pillText(int L) {
        int R = 1 - L;
        StringBuilder h = new StringBuilder();
        for (int[] s : match.history) {
            if (h.length() > 0) h.append("  |  ");
            h.append(Match.setLabel(L == 1 ? new int[]{s[1], s[0], s[3], s[2], s[4]} : s));
        }
        if (!match.isOver()) {
            if (h.length() > 0) h.append("  |  ");
            h.append("SET ").append(match.currentSetNumber()).append("  •  ")
             .append(match.superTb ? "SUPER TB" : match.games[L] + " - " + match.games[R]);
        }
        return h.toString();
    }

    // ---------- Layar TV (Smart View / layar kedua) ----------
    private TvScreen tv;
    private boolean tvOn = true, tvFlip = true;
    private android.hardware.display.DisplayManager dmgr;
    private final android.hardware.display.DisplayManager.DisplayListener dl = new android.hardware.display.DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) { checkTv(); }
        @Override public void onDisplayRemoved(int id) { checkTv(); }
        @Override public void onDisplayChanged(int id) { checkTv(); }
    };

    private void checkTv() {
        if (dmgr == null) return;
        android.view.Display[] ds = dmgr.getDisplays(android.hardware.display.DisplayManager.DISPLAY_CATEGORY_PRESENTATION);
        android.view.Display d = tvOn && ds.length > 0 ? ds[0] : null;
        if (tv != null && (d == null || tv.getDisplay().getDisplayId() != d.getDisplayId())) {
            try { tv.dismiss(); } catch (Exception ignored) { }
            tv = null;
        }
        if (d != null && tv == null && !isFinishing()) {
            try {
                tv = new TvScreen(this, d);
                tv.show();
                Toast.makeText(this, "📺 Papan skor tampil di TV" + (tvFlip ? " (posisi dibalik)" : ""), Toast.LENGTH_SHORT).show();
            } catch (Exception e) { tv = null; }
        }
        updateTv();
    }

    private void updateTv() {
        if (tv == null) return;
        int phoneLeft = swapped ? 1 : 0;
        int tvLeft = tvFlip ? 1 - phoneLeft : phoneLeft;
        String st = match.isOver() ? "🏆 " + names[match.winner] + " MENANG!" : match.statusText();
        String tt = timerTv == null ? "" : timerTv.getText().toString();
        try { tv.update(match, names, tvLeft, pillText(tvLeft), st, tt, faultCount > 0); } catch (Exception ignored) { }
    }

    private void refresh() {
        for (int i = 0; i < 2; i++) {
            nameTv[i].setText(names[i]);
            String col = i == 0 ? "HIJAU" : "BIRU";
            tagTv[i].setVisibility(View.GONE);
            if (i == 1) refreshStatus();
            pointTv[i].setText(match.isOver() ? (match.winner == i ? "🏆" : "") : match.pointText(i));
            gamesTv[i].setText(stat("G A M E", match.games[i]));
            setsTv[i].setText(stat("S E T", match.sets[i]));
            faultTv[i].setVisibility(faultCount > 0 && !match.isOver() && match.currentServer() == i ? View.VISIBLE : View.GONE);
            serveTv[i].setVisibility(!match.isOver() && match.currentServer() == i ? View.VISIBLE : View.INVISIBLE);
            serveTv[i].setVisibility(match.isOver() ? View.GONE : serveTv[i].getVisibility());
            juaraTv[i].setVisibility(match.isOver() && match.winner == i ? View.VISIBLE : View.GONE);
        }
        int Lm = swapped ? 1 : 0;
        for (int k = 0; k < 2; k++) {
            int tm = k == 0 ? Lm : 1 - Lm;
            midGame[k].setText(String.valueOf(match.games[tm]));
            midGame[k].setBackground(rounded(TEAM_COLORS[tm], 12));
            midSet[k].setText(String.valueOf(match.sets[tm]));
            midSet[k].setBackground(rounded(TEAM_COLORS[tm], 10));
        }
        setRow.setVisibility(View.VISIBLE);
        setNumTv.setText(match.isOver() ? "SELESAI" : match.superTb ? "SUPER TB" : "SET " + match.currentSetNumber());
        String h = pillText(swapped ? 1 : 0);
        historyTv.setText(h);
        historyTv.setVisibility(h.length() == 0 ? View.INVISIBLE : View.VISIBLE);
        fitPill();
        if (match.isOver()) statusTv.setText("🏆 " + names[match.winner] + " MENANG!");
        else statusTv.setText(match.statusText());
        statusTv.setVisibility(statusTv.getText().length() == 0 ? View.GONE : View.VISIBLE);
        updateTv();

        infoTv.setText("Ketuk panel = poin  •  Ketuk nama = ganti nama  •  SERVIS = pilih yang servis  •  TUKAR = tukar posisi tim  •  "
                + (match.goldenPoint ? "Golden point" : match.starPoint ? "Deuce 40-45-50" : "Advantage") + "  •  "
                + (match.bestOf == 1 ? "1 set" : "Best of " + match.bestOf)
                + (match.superTieBreak && match.bestOf > 1 ? " + super TB" : "")
                + "  •  Suara: " + (voiceMode == 0 ? "pembawa acara" : voiceMode == 1 ? "suara HP" : "mati"));
    }

    // ---------- Aksi ----------
    private void pushUndo() {
        undoStack.add(match.serialize());
        if (undoStack.size() > 300) undoStack.remove(0);
    }

    private void scorePoint(int team, View v) { scorePoint(team, v, false); }

    private void scorePoint(int team, View v, boolean doubleFault) {
        if (match.isOver()) return;
        if (v != null) v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        pushUndo();
        Match before = match.copy();
        match.addPoint(team);
        faultCount = 0;
        if (match.isOver()) stopTimer(); else if (!timerUserPaused) startTimer();
        save();
        refresh();
        Announcer.Cue cue = Announcer.cueAfterPoint(before, match, team, named());
        if (doubleFault) cue.clips.add(0, "dfault");
        boolean simple = cue.clips.isEmpty() && !"ding".equals(cue.fx);
        announce(cue, simple ? null : match);
        speak((doubleFault ? "Double fault! " : "") + Announcer.afterPoint(before, match, team, names, lang));
    }

    /** FAULT SERVIS: pertama = servis ke-2, kedua = double fault (poin untuk penerima). */
    private void fault() {
        if (match.isOver()) return;
        if (faultCount == 0) {
            faultCount = 1;
            refresh();
            if (fxOn) board.playFx("ding", 0.5f);
            if (voiceMode == 0) board.playClips(java.util.Collections.singletonList("fault"), fxOn ? 150 : 0);
            else speak(lang == Announcer.LANG_EN ? "Fault! Second serve." : "Fault! Servis kedua.");
        } else {
            scorePoint(1 - match.currentServer(), null, true);
        }
    }

    // ---------- Timer ----------
    private long timerElapsed() {
        return timerBase + (timerStartWall > 0 ? Math.max(0, System.currentTimeMillis() - timerStartWall) : 0);
    }

    private void updateTimer() {
        if (timerTv == null) return;
        long t = timerElapsed() / 1000;
        String hms = String.format(Locale.ROOT, "%02d:%02d:%02d", t / 3600, (t / 60) % 60, t % 60);
        timerTv.setText((timerStartWall > 0 ? "\u25B6\uFE0E " : "\u275A\u275A ") + hms);
        timerTv.setTextColor(timerStartWall > 0 ? Color.WHITE : 0xFFB8C2CC);
        updateTv();
    }

    private void startTimer() { if (timerStartWall == 0) { timerStartWall = System.currentTimeMillis(); saveTimer(); updateTimer(); } }

    private void stopTimer() {
        if (timerStartWall > 0) { timerBase = timerElapsed(); timerStartWall = 0; saveTimer(); updateTimer(); }
    }

    private void toggleTimer() {
        if (timerStartWall > 0) { stopTimer(); timerUserPaused = true; Toast.makeText(this, "Timer dijeda", Toast.LENGTH_SHORT).show(); }
        else if (!match.isOver()) { timerUserPaused = false; startTimer(); Toast.makeText(this, "Timer berjalan", Toast.LENGTH_SHORT).show(); }
        saveTimer();
    }

    private void resetTimer() { timerBase = 0; timerStartWall = 0; timerUserPaused = false; saveTimer(); updateTimer(); }

    private void saveTimer() {
        prefs.edit().putLong("tBase", timerBase).putLong("tStart", timerStartWall).putBoolean("tPaused", timerUserPaused).apply();
    }

    @Override protected void onResume() {
        super.onResume(); tick.removeCallbacks(tickRun); tick.post(tickRun);
        if (android.os.Build.VERSION.SDK_INT >= 17) {
            dmgr = (android.hardware.display.DisplayManager) getSystemService(DISPLAY_SERVICE);
            dmgr.registerDisplayListener(dl, null);
            checkTv();
        }
    }
    @Override protected void onPause() {
        tick.removeCallbacks(tickRun);
        if (dmgr != null) dmgr.unregisterDisplayListener(dl);
        super.onPause();
    }
    @Override protected void onStop() {
        if (tv != null) { try { tv.dismiss(); } catch (Exception ignored) { } tv = null; }
        super.onStop();
    }

    // ---------- Komentator ----------
    private void showCommentMenu(View anchor) {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = rounded(0xFF1D2330, 12); bg.setStroke(dp(1), 0xFF7B5CC4);
        list.setBackground(bg);
        final android.widget.PopupWindow pw = new android.widget.PopupWindow(list, dp(320), ViewGroup.LayoutParams.WRAP_CONTENT, true);
        pw.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        pw.setOutsideTouchable(true);
        if (android.os.Build.VERSION.SDK_INT >= 21) pw.setElevation(dp(10));
        for (int i = 0; i < 3; i++) {
            final int k = i;
            boolean empty = comments[i].trim().length() == 0;
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(6), dp(8), dp(6));
            TextView t = text(15, empty ? 0xFF8A93A6 : Color.WHITE, true);
            t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            t.setText(empty ? "Komentar " + (i + 1) + ": belum diisi" : "🔊 " + comments[i]);
            t.setMaxLines(2);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t.setMinHeight(dp(40));
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    pw.dismiss();
                    if (comments[k].trim().length() == 0) editComment(k); else playComment(k);
                }
            });
            row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Button e = button("✏️", 0xFF2D3546, new View.OnClickListener() {
                @Override public void onClick(View v) { pw.dismiss(); editComment(k); }
            });
            e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(dp(48), dp(40));
            elp.setMargins(dp(8), 0, 0, 0);
            row.addView(e, elp);
            list.addView(row);
            if (i < 2) {
                View line = new View(this); line.setBackgroundColor(0xFF2D3546);
                list.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
            }
        }
        pw.showAsDropDown(anchor, 0, dp(4));
    }

    private void editComment(final int k) {
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        et.setHint("Tulis kalimat komentator…");
        et.setText(comments[k]);
        et.setSelectAllOnFocus(true);
        et.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(120)});
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(et, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this)
                .setTitle("Komentar " + (k + 1))
                .setView(box)
                .setPositiveButton("Simpan", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        comments[k] = et.getText().toString().trim();
                        save();
                        if (comments[k].length() > 0) prepareComment(k, false);
                    }
                })
                .setNeutralButton("Hapus", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { comments[k] = ""; save(); }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    /** Rekam kalimat dengan suara pembawa acara (sekali, disimpan di HP). */
    private void prepareComment(final int k, final boolean playWhenReady) {
        final String txt = comments[k];
        if (nameVoice.find(txt) != null) { if (playWhenReady) playComment(k); return; }
        if (apiKey == null || apiKey.trim().length() == 0) { if (playWhenReady) board.playClips(java.util.Collections.singletonList("tts:" + txt), 0); return; }
        Toast.makeText(this, "🎤 Menyiapkan suara komentar…", Toast.LENGTH_SHORT).show();
        nameVoice.ensure(txt, apiKey, new NameVoice.Callback() {
            @Override public void done(String name, boolean ok, String msg) {
                if (ok) {
                    if (playWhenReady) playComment(k);
                    else Toast.makeText(MainActivity.this, "Suara komentar siap 🎤", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(MainActivity.this, "Gagal merekam (cek internet). Pakai suara HP dulu.", Toast.LENGTH_LONG).show();
                    if (playWhenReady) board.playClips(java.util.Collections.singletonList("tts:" + name), 0);
                }
            }
        });
    }

    private void playComment(int k) {
        String txt = comments[k];
        if (txt.trim().length() == 0) return;
        if (voiceMode == 2) { Toast.makeText(this, "Suara sedang mati (ATUR)", Toast.LENGTH_SHORT).show(); return; }
        java.io.File f = nameVoice.find(txt);
        if (f != null) board.playClips(java.util.Collections.singletonList("file:" + f.getAbsolutePath()), 0);
        else prepareComment(k, true);
    }

    private void undo() {
        if (undoStack.isEmpty()) return;
        Match m = Match.deserialize(undoStack.remove(undoStack.size() - 1));
        if (m != null) {
            // pertahankan pengaturan terbaru
            m.goldenPoint = match.goldenPoint; m.starPoint = match.starPoint; m.bestOf = match.bestOf; m.superTieBreak = match.superTieBreak;
            match = m;
        }
        faultCount = 0;
        save();
        refresh();
        String sc = Announcer.score(match, names, lang);
        if (sc.length() > 0) speak((lang == Announcer.LANG_EN ? "Correction. " : "Koreksi. ") + sc);
        if (voiceMode == 0) {
            Announcer.Cue c = new Announcer.Cue().add("koreksi");
            Announcer.scoreClips(match, c, named());
            board.playClips(resolve(c.clips), 0);
        }
    }

    private void confirmReset() {
        new AlertDialog.Builder(this)
                .setTitle("Reset pertandingan?")
                .setMessage("Semua skor akan kembali ke 0. Nama tim dan pengaturan tetap.")
                .setPositiveButton("Reset", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        pushUndo();
                        Match m = new Match();
                        m.goldenPoint = match.goldenPoint; m.starPoint = match.starPoint; m.bestOf = match.bestOf; m.superTieBreak = match.superTieBreak;
                        match = m;
                        faultCount = 0;
                        resetTimer();
                        save();
                        refresh();
                        if (voiceMode == 0) board.playClips(java.util.Collections.singletonList("start"), 0);
                        else speak(lang == Announcer.LANG_EN ? "Let's play!" : "Ayo mulai!");
                        chooseServer();
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void editName(final int team) {
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        et.setText(names[team]);
        et.setSelectAllOnFocus(true);
        et.setSingleLine(true);
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(et, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this)
                .setTitle("Nama tim " + (team == 0 ? "1" : "2"))
                .setView(box)
                .setPositiveButton("Simpan", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String n = et.getText().toString().trim();
                        if (n.length() > 0) names[team] = n.length() > 24 ? n.substring(0, 24) : n;
                        save();
                        refresh();
                        if (nameClip(team) == null && voiceMode == 0) {
                            if (apiKey.trim().length() > 0) {
                                Toast.makeText(MainActivity.this, "Merekam suara nama…", Toast.LENGTH_SHORT).show();
                                ensureName(team);
                            }
                        }
                    }
                })
                .setNegativeButton("Batal", null)
                .setNeutralButton("Rekam ulang suara", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String n = et.getText().toString().trim();
                        if (n.length() > 0) names[team] = n.length() > 24 ? n.substring(0, 24) : n;
                        save();
                        refresh();
                        ensureName(team);
                    }
                })
                .show();
    }

    private void showSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);

        TextView lblD = new TextView(this);
        lblD.setText("Aturan 40-40:");
        box.addView(lblD);
        final RadioGroup dg = new RadioGroup(this);
        dg.setOrientation(RadioGroup.VERTICAL);
        String[] dNames = {"Deuce 40 → 45 → 50 golden point", "Golden point langsung di 40-40", "Advantage biasa (tanpa batas)"};
        for (int i = 0; i < 3; i++) {
            RadioButton rb = new RadioButton(this); rb.setId(4000 + i); rb.setText(dNames[i]); dg.addView(rb);
        }
        dg.check(match.goldenPoint ? 4001 : (match.starPoint ? 4000 : 4002));
        box.addView(dg);

        TextView lbl = new TextView(this);
        lbl.setText("Jumlah set:");
        lbl.setPadding(0, dp(12), 0, 0);
        box.addView(lbl);
        final RadioGroup rg = new RadioGroup(this);
        rg.setOrientation(RadioGroup.HORIZONTAL);
        final int[] opts = {1, 3, 5};
        for (int i = 0; i < opts.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(1000 + opts[i]);
            rb.setText(opts[i] == 1 ? "1 set" : "Best of " + opts[i]);
            rg.addView(rb);
        }
        rg.check(1000 + match.bestOf);
        box.addView(rg);

        final CheckBox stb = new CheckBox(this);
        stb.setText("Set penentu = super tie-break (10 poin)");
        stb.setChecked(match.superTieBreak);
        box.addView(stb);

        TextView lblV = new TextView(this);
        lblV.setText("Suara skor:");
        lblV.setPadding(0, dp(12), 0, 0);
        box.addView(lblV);
        final RadioGroup vg = new RadioGroup(this);
        vg.setOrientation(RadioGroup.VERTICAL);
        String[] vNames = {"Pembawa acara (meriah)", "Suara HP (menyebut nama tim)", "Tanpa suara"};
        for (int i = 0; i < 3; i++) {
            RadioButton rb = new RadioButton(this); rb.setId(3000 + i); rb.setText(vNames[i]); vg.addView(rb);
        }
        vg.check(3000 + voiceMode);
        box.addView(vg);
        final CheckBox fxc = new CheckBox(this);
        fxc.setText("Efek sorakan, fanfare & bel");
        fxc.setChecked(fxOn);
        box.addView(fxc);
        TextView lblP = new TextView(this);
        lblP.setText("Posisi tim di layar (juga berlaku untuk mirror ke TV):");
        lblP.setPadding(0, dp(12), 0, 0);
        box.addView(lblP);
        final CheckBox swc = new CheckBox(this);
        swc.setText("Tukar posisi tim di layar (kiri ⇄ kanan)");
        swc.setChecked(swapped);
        box.addView(swc);
        TextView lblT = new TextView(this);
        lblT.setText("Layar TV (Smart View):");
        lblT.setPadding(0, dp(12), 0, 0);
        box.addView(lblT);
        final CheckBox tvc = new CheckBox(this);
        tvc.setText("Tampilkan papan skor khusus di TV");
        tvc.setChecked(tvOn);
        box.addView(tvc);
        final CheckBox tvf = new CheckBox(this);
        tvf.setText("Balik posisi tim di TV (kiri ⇄ kanan)");
        tvf.setChecked(tvFlip);
        box.addView(tvf);
        TextView lbl2 = new TextView(this);
        lbl2.setText("Bahasa suara HP:");
        lbl2.setPadding(0, dp(8), 0, 0);
        box.addView(lbl2);
        final RadioGroup lg = new RadioGroup(this);
        lg.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton rid = new RadioButton(this); rid.setId(2000); rid.setText("Indonesia"); lg.addView(rid);
        RadioButton ren = new RadioButton(this); ren.setId(2001); ren.setText("English"); lg.addView(ren);
        lg.check(2000 + lang);
        box.addView(lg);

        new AlertDialog.Builder(this)
                .setTitle("Pengaturan")
                .setView(scrollOf(box))
                .setPositiveButton("Simpan", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        int dm = dg.getCheckedRadioButtonId();
                        match.goldenPoint = dm == 4001;
                        match.starPoint = dm == 4000;
                        int id = rg.getCheckedRadioButtonId();
                        if (id > 1000) match.bestOf = id - 1000;
                        match.superTieBreak = stb.isChecked();
                        int vm = vg.getCheckedRadioButtonId() - 3000;
                        if (vm >= 0 && vm <= 2) voiceMode = vm;
                        fxOn = fxc.isChecked();
                        tvOn = tvc.isChecked();
                        tvFlip = tvf.isChecked();
                        if (swc.isChecked() != swapped) { swapped = swc.isChecked(); applySides(); }
                        board.stopVoice();
                        int l = lg.getCheckedRadioButtonId() == 2001 ? Announcer.LANG_EN : Announcer.LANG_ID;
                        if (l != lang) { lang = l; applyLang(); }
                        save();
                        refresh();
                        checkTv();
                        ensureName(0);
                        ensureName(1);
                        if (voiceMode == 0) board.playClips(java.util.Collections.singletonList("start"), 0);
                        else speak(lang == Announcer.LANG_EN ? "Sound on" : "Suara aktif");
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    // ---------- Penyimpanan ----------
    private void save() {
        StringBuilder u = new StringBuilder();
        int start = Math.max(0, undoStack.size() - 100);
        for (int i = start; i < undoStack.size(); i++) {
            if (u.length() > 0) u.append('|');
            u.append(undoStack.get(i));
        }
        prefs.edit()
                .putString("match", match.serialize())
                .putString("nameA", names[0])
                .putString("nameB", names[1])
                .putString("undo", u.toString())
                .putInt("voiceMode", voiceMode)
                .putBoolean("fx", fxOn)
                .putBoolean("swapped", swapped)
                
                .putInt("lang", lang)
                .putBoolean("tvOn", tvOn).putBoolean("tvFlip", tvFlip)
                .putString("kom0", comments[0]).putString("kom1", comments[1]).putString("kom2", comments[2])
                .apply();
    }

    private void load() {
        names[0] = prefs.getString("nameA", "TIM A");
        names[1] = prefs.getString("nameB", "TIM B");
        voiceMode = prefs.getInt("voiceMode", prefs.getBoolean("sound", true) ? 0 : 2);
        fxOn = prefs.getBoolean("fx", true);
        swapped = prefs.getBoolean("swapped", false);
        apiKey = Secrets.SPEKO_KEY;
        lang = prefs.getInt("lang", Announcer.LANG_ID);
        for (int i = 0; i < 3; i++) comments[i] = prefs.getString("kom" + i, "");
        tvOn = prefs.getBoolean("tvOn", true);
        tvFlip = prefs.getBoolean("tvFlip", true);
        timerBase = prefs.getLong("tBase", 0);
        timerStartWall = prefs.getLong("tStart", 0);
        timerUserPaused = prefs.getBoolean("tPaused", false);
        String s = prefs.getString("match", null);
        if (s != null) {
            Match m = Match.deserialize(s);
            if (m != null) match = m;
        }
        String u = prefs.getString("undo", "");
        undoStack.clear();
        if (u.length() > 0) {
            for (String part : u.split("\\|")) undoStack.add(part);
        }
    }
}
