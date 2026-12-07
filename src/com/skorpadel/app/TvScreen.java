package com.skorpadel.app;

import android.app.Presentation;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Papan skor khusus untuk layar kedua (TV lewat Smart View / Miracast). Posisi tim bisa dibalik dari HP. */
public class TvScreen extends Presentation {

    /** Angka besar yang digambar tepat di tengah dan otomatis memenuhi ruangnya. */
    static class BigText extends TextView {
        private final Rect rb = new Rect();
        BigText(Context c) { super(c); setIncludeFontPadding(false); setSingleLine(true); }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            if (w > 0 && h > 0) setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.min(h * 0.92f / 0.72f, w * 0.92f / 1.2f));
        }
        @Override protected void onDraw(Canvas c) {
            String tx = getText().toString();
            if (tx.length() == 0) return;
            Paint pp = getPaint();
            pp.setColor(getCurrentTextColor());
            pp.getTextBounds(tx, 0, tx.length(), rb);
            c.drawText(tx, (getWidth() - pp.measureText(tx)) / 2f, getHeight() / 2f - rb.exactCenterY(), pp);
        }
    }

    private static final int[] COLORS = {0xFF0E7C66, 0xFF1F5FBF};
    private final LinearLayout[] panel = new LinearLayout[2];
    private final TextView[] juara = new TextView[2];
    private final TextView[] name = new TextView[2], sets = new TextView[2], games = new TextView[2], fault = new TextView[2];
    private final View[] ball = new View[2];
    private final BigText[] point = new BigText[2];
    private LinearLayout panels;
    private TextView pill, status, timer, setNum;
    private LinearLayout mid;
    private final TextView[] midGame = new TextView[2];
    private final TextView[] midSet = new TextView[2];
    private LinearLayout setRow;
    private int leftTeam = -1;

    public TvScreen(Context outer, Display display) { super(outer, display); }

    private int dp(float v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getContext().getResources().getDisplayMetrics()); }

    private TextView text(float sp, int color) {
        TextView t = new TextView(getContext());
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        return t;
    }

    private GradientDrawable rounded(int color, float r) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(r)); return d;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout root = new LinearLayout(getContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0B0F14);
        root.setPadding(dp(16), dp(12), dp(16), dp(16));

        FrameLayout top = new FrameLayout(getContext());
        ImageView logo = new ImageView(getContext());
        logo.setImageResource(R.drawable.logo_malea);
        logo.setScaleType(ImageView.ScaleType.FIT_START);
        top.addView(logo, new FrameLayout.LayoutParams(dp(140), dp(56), Gravity.START | Gravity.CENTER_VERTICAL));
        pill = text(30, 0xFF111111);
        GradientDrawable hb = rounded(0xFFF5B700, 16); hb.setStroke(dp(2), 0xFFFFE27A); pill.setBackground(hb);
        pill.setPadding(dp(22), 0, dp(22), 0);
        pill.setLetterSpacing(0.06f);
        status = text(30, 0xFFE6F53B);
        status.setLetterSpacing(0.12f);
        top.addView(status, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(54), Gravity.CENTER));
        timer = text(24, Color.WHITE);
        timer.setTypeface(Typeface.create("monospace", Typeface.BOLD));
        top.addView(timer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(54), Gravity.END | Gravity.CENTER_VERTICAL));
        root.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(60)));

        mid = new LinearLayout(getContext());
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER);
        setNum = text(36, 0xFF111111);
        setNum.setBackground(rounded(0xFFF5B700, 14));
        LinearLayout.LayoutParams snl = new LinearLayout.LayoutParams(dp(190), dp(70));
        snl.bottomMargin = dp(10);
        mid.addView(setNum, snl);
        TextView gl = text(16, 0xFFB8C2CC);
        gl.setText("GAME"); gl.setLetterSpacing(0.3f);
        mid.addView(gl);
        LinearLayout gr = new LinearLayout(getContext());
        for (int k = 0; k < 2; k++) {
            midGame[k] = text(80, Color.WHITE);
            LinearLayout.LayoutParams g = new LinearLayout.LayoutParams(dp(90), ViewGroup.LayoutParams.MATCH_PARENT);
            if (k == 1) g.leftMargin = dp(8);
            gr.addView(midGame[k], g);
        }
        gr.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams grl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 0, 1f);
        grl.topMargin = dp(4); grl.bottomMargin = dp(4);
        mid.addView(gr, grl);
        setRow = new LinearLayout(getContext());
        setRow.setOrientation(LinearLayout.VERTICAL);
        setRow.setGravity(Gravity.CENTER);
        TextView sl = text(15, 0xFFB8C2CC);
        sl.setText("SET MENANG"); sl.setLetterSpacing(0.2f);
        setRow.addView(sl);
        LinearLayout sr = new LinearLayout(getContext());
        for (int k = 0; k < 2; k++) {
            midSet[k] = text(40, Color.WHITE);
            LinearLayout.LayoutParams g = new LinearLayout.LayoutParams(dp(90), dp(70));
            if (k == 1) g.leftMargin = dp(8);
            sr.addView(midSet[k], g);
        }
        setRow.addView(sr);
        LinearLayout.LayoutParams srl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srl.topMargin = dp(12);
        mid.addView(setRow, srl);

        panels = new LinearLayout(getContext());
        panels.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 2; i++) {
            LinearLayout p = new LinearLayout(getContext());
            p.setOrientation(LinearLayout.VERTICAL);
            p.setGravity(Gravity.CENTER_HORIZONTAL);
            p.setBackground(rounded(COLORS[i], 26));
            p.setPadding(dp(14), dp(10), dp(14), dp(12));
            LinearLayout nr = new LinearLayout(getContext());
            nr.setGravity(Gravity.CENTER);
            ball[i] = new View(getContext());
            ball[i].setBackgroundResource(R.drawable.ball);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(32), dp(32));
            blp.rightMargin = dp(12);
            nr.addView(ball[i], blp);
            name[i] = text(36, Color.WHITE);
            nr.addView(name[i]);
            p.addView(nr);
            fault[i] = text(18, 0xFF1A1A1A);
            fault[i].setText("⚠ SERVIS KE-2");
            fault[i].setBackground(rounded(0xFFF5B700, 22));
            fault[i].setPadding(dp(14), dp(4), dp(14), dp(4));
            p.addView(fault[i], new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            juara[i] = text(28, 0xFF111111);
            juara[i].setText("🏆  JUARA");
            juara[i].setBackground(rounded(0xFFF5B700, 14));
            juara[i].setPadding(dp(22), dp(6), dp(22), dp(6));
            LinearLayout.LayoutParams jl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            jl.topMargin = dp(8);
            p.addView(juara[i], jl);
            point[i] = new BigText(getContext());
            point[i].setTextColor(Color.WHITE);
            point[i].setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            p.addView(point[i], new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            sets[i] = text(22, Color.WHITE);
            games[i] = text(22, Color.WHITE);
            panel[i] = p;
        }
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        plp.topMargin = dp(8);
        root.addView(panels, plp);
        setContentView(root);
    }

    private CharSequence stat(String label, int n) {
        String s = label + "   " + n;
        android.text.SpannableString sp = new android.text.SpannableString(s);
        sp.setSpan(new android.text.style.RelativeSizeSpan(0.6f), 0, label.length(), 0);
        sp.setSpan(new android.text.style.ForegroundColorSpan(0xD9FFFFFF), 0, label.length(), 0);
        sp.setSpan(new android.text.style.RelativeSizeSpan(1.5f), label.length() + 3, s.length(), 0);
        return sp;
    }

    /** Perbarui isi layar TV. left = tim yang tampil di kiri TV. */
    public void update(Match m, String[] names, int left, String pillText, String statusText, String timerText, boolean faultOn) {
        if (panels == null) return;
        if (left != leftTeam) {
            leftTeam = left;
            panels.removeAllViews();
            for (int slot = 0; slot < 2; slot++) {
                if (slot == 1) {
                    LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
                    ml.setMargins(dp(6), 0, dp(6), 0);
                    panels.addView(mid, ml);
                }
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                lp.setMargins(0, 0, 0, 0);
                panels.addView(panel[slot == 0 ? left : 1 - left], lp);
            }
        }
        for (int i = 0; i < 2; i++) {
            name[i].setText(names[i]);
            point[i].setText(m.isOver() ? (m.winner == i ? "🏆" : "") : m.pointText(i));
            sets[i].setText(stat("S E T", m.sets[i]));
            games[i].setText(stat("G A M E", m.games[i]));
            boolean srv = !m.isOver() && m.currentServer() == i;
            ball[i].setVisibility(srv ? View.VISIBLE : (m.isOver() ? View.GONE : View.INVISIBLE));
            fault[i].setVisibility(faultOn && srv ? View.VISIBLE : View.GONE);
            juara[i].setVisibility(m.isOver() && m.winner == i ? View.VISIBLE : View.GONE);
        }
        for (int k = 0; k < 2; k++) {
            int tm = k == 0 ? left : 1 - left;
            midGame[k].setText(String.valueOf(m.games[tm]));
            midGame[k].setBackground(rounded(COLORS[tm], 14));
            midSet[k].setText(String.valueOf(m.sets[tm]));
            midSet[k].setBackground(rounded(COLORS[tm], 12));
        }
        setRow.setVisibility(m.bestOf > 1 ? View.VISIBLE : View.GONE);
        setNum.setText(m.isOver() ? "SELESAI" : m.superTb ? "SUPER TB" : "SET " + m.currentSetNumber());
        status.setText(statusText);
        status.setVisibility(statusText.length() == 0 ? View.INVISIBLE : View.VISIBLE);
        timer.setText(timerText);
    }
}
