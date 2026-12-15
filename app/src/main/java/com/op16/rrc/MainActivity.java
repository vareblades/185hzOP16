package com.op16.rrc;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private SharedPreferences pr;
    private int cBg, cCard, cText, cSub, cAccent, cOk, cWarn, cErr, cLine;

    private String cur = Cfg.STOCK, last = Cfg.APP200;
    private boolean busy, lastOk = true, resumed;
    private String lastMsg = "";
    private Set<String> sel = new LinkedHashSet<>();
    private final List<String[]> all = new ArrayList<>(), shown = new ArrayList<>();
    private final Map<String, Drawable> icons = new HashMap<>();
    private final Map<String, String> labels = new HashMap<>();

    private TextView pill, status, counter, diag;
    private ProgressBar prog;
    private Button startBtn, seg185, seg200;
    private Adapter adapter;
    private String query = "";

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private GradientDrawable rr(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private TextView tv(String t, int sp, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextSize(sp); v.setTextColor(color);
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }

    private LinearLayout card() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(rr(cCard, 20));
        l.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        l.setLayoutParams(lp);
        return l;
    }

    private Button btn(String t, int bg, int fg) {
        Button b = new Button(this);
        b.setText(t); b.setAllCaps(false); b.setTextColor(fg); b.setTextSize(14);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(rr(bg, 14));
        b.setStateListAnimator(null);
        return b;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        cBg = dark ? 0xFF0E1013 : 0xFFF2F3F7; cCard = dark ? 0xFF1B1E24 : 0xFFFFFFFF;
        cText = dark ? 0xFFE8EAED : 0xFF14161A; cSub = dark ? 0xFF9AA0A6 : 0xFF5F6368;
        cAccent = 0xFF3D7BFF; cOk = 0xFF22B455; cWarn = 0xFFF0A020; cErr = 0xFFE5484D; cLine = dark ? 0xFF2A2E36 : 0xFFE3E5EA;
        pr = getSharedPreferences("rrc", MODE_PRIVATE);
        last = pr.getString("last", Cfg.APP200);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(cBg);
        root.setOnApplyWindowInsetsListener((v, i) -> {
            v.setPadding(dp(16), i.getSystemWindowInsetTop() + dp(12), dp(16), i.getSystemWindowInsetBottom() + dp(8));
            return i;
        });

        root.addView(tv("Частота экрана", 24, cText, true));
        root.addView(tv("OnePlus 16 · ColorOS 17 · LSPosed", 12, cSub, false));

        // --- статус + старт/стоп
        LinearLayout st = card();
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        pill = tv("", 12, 0xFFFFFFFF, true);
        pill.setPadding(dp(12), dp(5), dp(12), dp(5));
        top.addView(pill);
        prog = new ProgressBar(this);
        prog.setIndeterminate(true);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(dp(22), dp(22));
        pp.leftMargin = dp(10);
        top.addView(prog, pp);
        st.addView(top);
        status = tv("", 13, cText, false);
        status.setPadding(0, dp(10), 0, dp(10));
        status.setLineSpacing(0, 1.15f);
        st.addView(status);
        startBtn = btn("", cAccent, 0xFFFFFFFF);
        startBtn.setOnClickListener(v -> apply(cur.equals(Cfg.STOCK) ? last : Cfg.STOCK));
        st.addView(startBtn, new LinearLayout.LayoutParams(-1, dp(52)));
        LinearLayout tools = new LinearLayout(this);
        Button chk = btn("Проверка", cLine, cText), dmp = btn("Дамп", cLine, cText);
        chk.setOnClickListener(v -> { diag.setVisibility(View.VISIBLE); diag.setText("Проверка…");
            io.execute(() -> { String d = Ctl.dumpsys(); ui.post(() -> diag.setText(d)); }); });
        dmp.setOnClickListener(v -> io.execute(() -> { String d = Ctl.dump(); ui.post(() -> { diag.setVisibility(View.VISIBLE); diag.setText(d); }); }));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, dp(42), 1);
        tp.topMargin = dp(8); tp.rightMargin = dp(4);
        LinearLayout.LayoutParams tp2 = new LinearLayout.LayoutParams(0, dp(42), 1);
        tp2.topMargin = dp(8); tp2.leftMargin = dp(4);
        tools.addView(chk, tp); tools.addView(dmp, tp2);
        st.addView(tools);
        diag = tv("", 10, cSub, false);
        diag.setTypeface(Typeface.MONOSPACE);
        diag.setVisibility(View.GONE);
        diag.setMaxLines(12);
        st.addView(diag);
        root.addView(st);

        // --- режим
        LinearLayout md = card();
        md.addView(tv("Режим работы", 13, cSub, true));
        LinearLayout seg = new LinearLayout(this);
        seg.setBackground(rr(cLine, 14));
        seg.setPadding(dp(3), dp(3), dp(3), dp(3));
        seg185 = btn("185 Гц везде", 0, cText);
        seg200 = btn("200 Гц по приложениям", 0, cText);
        seg185.setOnClickListener(v -> pick(Cfg.F185));
        seg200.setOnClickListener(v -> pick(Cfg.APP200));
        seg.addView(seg185, new LinearLayout.LayoutParams(0, dp(44), 1));
        seg.addView(seg200, new LinearLayout.LayoutParams(0, dp(44), 1.3f));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = dp(8);
        md.addView(seg, sp);
        md.addView(tv("Остальные приложения в режиме 200 Гц работают на 120 Гц с адаптивной частотой.", 11, cSub, false));
        root.addView(md);

        // --- приложения
        LinearLayout ap = card();
        LinearLayout hd = new LinearLayout(this);
        hd.setGravity(Gravity.CENTER_VERTICAL);
        TextView h1 = tv("Приложения для 200 Гц", 13, cSub, true);
        hd.addView(h1, new LinearLayout.LayoutParams(0, -2, 1));
        counter = tv("", 12, cAccent, true);
        hd.addView(counter);
        ap.addView(hd);
        EditText search = new EditText(this);
        search.setHint("Поиск приложения"); search.setSingleLine();
        search.setTextColor(cText); search.setHintTextColor(cSub); search.setTextSize(14);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
            public void onTextChanged(CharSequence s, int a, int b2, int c) { query = s.toString().toLowerCase(); filter(); }
            public void afterTextChanged(Editable s) {}
        });
        ap.addView(search);
        ListView lv = new ListView(this);
        lv.setDivider(null);
        adapter = new Adapter();
        lv.setAdapter(adapter);
        ap.addView(lv, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, 0, 1);
        alp.topMargin = dp(10);
        ap.setLayoutParams(alp);
        root.addView(ap);
        setContentView(root);

        io.execute(() -> {
            Ctl.ensurePerm(this);
            PackageManager pm = getPackageManager();
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<String[]> l = new ArrayList<>();
            Set<String> seen = new LinkedHashSet<>();
            for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
                String p = ri.activityInfo.packageName;
                if (seen.add(p)) {
                    String lb = String.valueOf(ri.loadLabel(pm));
                    l.add(new String[]{p, lb});
                    labels.put(p, lb);
                    try { icons.put(p, ri.loadIcon(pm)); } catch (Throwable ignored) {}
                }
            }
            Set<String> s = Ctl.apps(this);
            Collections.sort(l, (x, y) -> {
                boolean a = s.contains(x[0]), c2 = s.contains(y[0]);
                return a != c2 ? (a ? -1 : 1) : x[1].compareToIgnoreCase(y[1]);
            });
            String m = Ctl.mode(this);
            ui.post(() -> { all.addAll(l); sel = new LinkedHashSet<>(s); cur = m;
                if (!m.equals(Cfg.STOCK)) last = m;
                filter(); render(); });
        });
    }

    private void filter() {
        shown.clear();
        for (String[] a : all) if (query.isEmpty() || a[1].toLowerCase().contains(query) || a[0].contains(query)) shown.add(a);
        adapter.notifyDataSetChanged();
    }

    private void pick(String m) {
        last = m;
        pr.edit().putString("last", m).apply();
        if (!cur.equals(Cfg.STOCK) && !cur.equals(m)) apply(m); else render();
    }

    private void apply(final String m) {
        if (busy) return;
        busy = true; render();
        io.execute(() -> {
            Ctl.Res r = Ctl.apply(this, m, sel);
            ui.post(() -> {
                busy = false; lastOk = r.ok; lastMsg = r.msg;
                cur = r.ok ? m : Ctl.mode(this);
                if (r.ok && !m.equals(Cfg.STOCK)) { last = m; pr.edit().putString("last", m).apply(); }
                render();
            });
        });
    }

    private void toggle(final String pkg, final boolean on) {
        final Set<String> next = new LinkedHashSet<>(sel);
        if (on) next.add(pkg); else next.remove(pkg);
        sel = next; render();
        if (cur.equals(Cfg.STOCK)) { io.execute(() -> Ctl.saveApps(this, next)); return; }
        if (busy) return;
        busy = true; render();
        io.execute(() -> {
            Ctl.Res r = Ctl.apply(this, cur, next);
            ui.post(() -> {
                busy = false; lastOk = r.ok; lastMsg = r.msg;
                if (!r.ok) sel = new LinkedHashSet<>(Ctl.apps(this));
                adapter.notifyDataSetChanged(); render();
            });
        });
    }

    private void render() {
        boolean run = !cur.equals(Cfg.STOCK);
        Ctl.Status st = Ctl.status(this);
        int pc = busy ? cWarn : (!lastOk ? cErr : (run ? cOk : 0xFF7A808A));
        pill.setText(busy ? "ПРИМЕНЯЮ…" : (!lastOk ? "ОШИБКА" : (run ? "РАБОТАЕТ" : "ОСТАНОВЛЕНО")));
        pill.setBackground(rr(pc, 20));
        prog.setVisibility(busy ? View.VISIBLE : View.GONE);

        StringBuilder sb = new StringBuilder();
        if (run) {
            sb.append("Режим: ").append(cur.equals(Cfg.F185) ? "185 Гц везде" : "200 Гц по приложениям").append('\n');
            if (st.ts > 0 && st.idx > 0) {
                String fg = labels.containsKey(st.fg) ? labels.get(st.fg) : st.fg;
                sb.append("Сейчас: ").append(fg).append(" → ").append(st.idx).append(" Гц\n");
            }
            if (cur.equals(Cfg.APP200)) sb.append("Разгон панели 200 Гц: ").append(st.ddic == 1 ? "включён" : (st.ddic == 0 || !sel.contains(st.fg)) ? "выключен" : "недоступен").append('\n');
            sb.append("Таблица ColorOS: ").append(st.tbl == 1 ? "подключена" : "не подключена").append('\n');
        } else {
            sb.append("Используются стандартные настройки ColorOS.\n");
        }
        if (run && !st.note.isEmpty()) sb.append(st.note).append('\n');
        sb.append(Ctl.displayInfo(this));
        if (!lastMsg.isEmpty()) sb.append("\n\n").append(lastOk ? "✔ " : "✘ ").append(lastMsg);
        if (run && cur.equals(Cfg.APP200) && sel.isEmpty()) sb.append("\n\nВыберите приложения ниже.");
        status.setText(sb.toString());

        startBtn.setText(run ? "■  СТОП — вернуть стандарт" : "▶  СТАРТ");
        startBtn.setBackground(rr(run ? cErr : cAccent, 14));
        startBtn.setEnabled(!busy); startBtn.setAlpha(busy ? 0.5f : 1f);
        boolean s185 = last.equals(Cfg.F185);
        seg185.setBackground(s185 ? rr(cAccent, 12) : rr(0, 12));
        seg185.setTextColor(s185 ? 0xFFFFFFFF : cText);
        seg200.setBackground(!s185 ? rr(cAccent, 12) : rr(0, 12));
        seg200.setTextColor(!s185 ? 0xFFFFFFFF : cText);
        seg185.setEnabled(!busy); seg200.setEnabled(!busy);
        counter.setText("выбрано: " + sel.size());
        adapter.notifyDataSetChanged();
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!resumed) return;
            if (!busy) { cur = Ctl.mode(MainActivity.this); render(); }
            ui.postDelayed(this, 2000);
        }
    };

    @Override protected void onResume() { super.onResume(); resumed = true; ui.post(tick); }
    @Override protected void onPause() { super.onPause(); resumed = false; }

    private class Adapter extends BaseAdapter {
        public int getCount() { return shown.size(); }
        public Object getItem(int i) { return shown.get(i); }
        public long getItemId(int i) { return i; }
        public View getView(int i, View v, ViewGroup g) {
            LinearLayout row; ImageView ic; TextView t1, t2; Switch sw;
            if (v == null) {
                row = new LinearLayout(MainActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, dp(7), 0, dp(7));
                ic = new ImageView(MainActivity.this);
                row.addView(ic, new LinearLayout.LayoutParams(dp(40), dp(40)));
                LinearLayout col = new LinearLayout(MainActivity.this);
                col.setOrientation(LinearLayout.VERTICAL);
                t1 = tv("", 14, cText, true); t1.setSingleLine();
                t2 = tv("", 10, cSub, false); t2.setSingleLine();
                col.addView(t1); col.addView(t2);
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1);
                cp.leftMargin = dp(12);
                row.addView(col, cp);
                sw = new Switch(MainActivity.this);
                row.addView(sw);
                row.setTag(new Object[]{ic, t1, t2, sw});
            } else row = (LinearLayout) v;
            Object[] h = (Object[]) row.getTag();
            ic = (ImageView) h[0]; t1 = (TextView) h[1]; t2 = (TextView) h[2]; sw = (Switch) h[3];
            final String[] a = shown.get(i);
            final Switch fsw = sw;
            ic.setImageDrawable(icons.get(a[0]));
            t1.setText(a[1]); t2.setText(a[0]);
            sw.setOnCheckedChangeListener(null);
            sw.setChecked(sel.contains(a[0]));
            sw.setEnabled(!busy);
            sw.setOnCheckedChangeListener((c, on) -> toggle(a[0], on));
            row.setOnClickListener(x -> { if (!busy) fsw.toggle(); });
            return row;
        }
    }
}
