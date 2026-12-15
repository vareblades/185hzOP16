package com.op16.rrc;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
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
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Интерфейс в стиле Material 3 (динамические цвета Material You на Android 12+). */
public class MainActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private SharedPreferences pr;

    private int cBg, cCard, cOn, cOnVar, cPrim, cOnPrim, cPrimC, cOnPrimC, cSecC, cOnSecC, cErr, cOnErr, cErrC, cOnErrC, cTerC, cOnTerC, cHigh;

    private String cur = Cfg.STOCK, last = Cfg.APP200;
    private boolean busy, lastOk = true, resumed, syncing;
    private int hz = 200;
    private String lastMsg = "";
    private Set<String> sel = new LinkedHashSet<>();
    private final Set<String> games = new HashSet<>();
    private final List<String[]> all = new ArrayList<>(), shown = new ArrayList<>();
    private final Map<String, Drawable> icons = new HashMap<>();
    private final Map<String, String> labels = new HashMap<>();

    private TextView pill, status, counter, diag, hzText, hzSub;
    private LinearProgressIndicator prog;
    private MaterialButton startBtn, b185, b200, bAll, bNone, bGames, bChk, bDump;
    private MaterialButtonToggleGroup grp;
    private Slider slider;
    private MaterialCardView hzCard;
    private com.google.android.material.materialswitch.MaterialSwitch optSw;
    private MaterialButton bKeep;
    private com.google.android.material.materialswitch.MaterialSwitch briSw;
    private boolean optOn, briOn, pendingApply;
    private Set<String> keep = new LinkedHashSet<>();
    private final Runnable auto = this::commitHz;
    private Adapter adapter;
    private String query = "";

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private int col(int attr, int def) { return MaterialColors.getColor(this, attr, def); }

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

    /** Карточка MD3 (filled, радиус 28dp); возвращает внутренний контейнер. */
    private LinearLayout card(LinearLayout parent, MaterialCardView[] holder) {
        MaterialCardView c = new MaterialCardView(this);
        c.setRadius(dp(28)); c.setCardElevation(0); c.setStrokeWidth(0);
        c.setCardBackgroundColor(cCard);
        LinearLayout in = new LinearLayout(this);
        in.setOrientation(LinearLayout.VERTICAL);
        in.setPadding(dp(20), dp(18), dp(20), dp(18));
        c.addView(in, new ViewGroup.LayoutParams(-1, -2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(12);
        parent.addView(c, lp);
        if (holder != null) holder[0] = c;
        return in;
    }

    private MaterialButton tonal(String t) {
        MaterialButton b = new MaterialButton(this);
        b.setText(t); b.setAllCaps(false);
        b.setBackgroundTintList(ColorStateList.valueOf(cSecC));
        b.setTextColor(cOnSecC);
        return b;
    }

    @Override protected void onCreate(Bundle bundle) {
        DynamicColors.applyToActivityIfAvailable(this);
        super.onCreate(bundle);
        cBg = col(com.google.android.material.R.attr.colorSurface, 0xFF111318);
        cCard = col(com.google.android.material.R.attr.colorSurfaceContainer, 0xFF1D2024);
        cHigh = col(com.google.android.material.R.attr.colorSurfaceContainerHighest, 0xFF2E3036);
        cOn = col(com.google.android.material.R.attr.colorOnSurface, 0xFFE2E2E9);
        cOnVar = col(com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFFC4C6D0);
        cPrim = col(com.google.android.material.R.attr.colorPrimary, 0xFFAAC7FF);
        cOnPrim = col(com.google.android.material.R.attr.colorOnPrimary, 0xFF0A305F);
        cPrimC = col(com.google.android.material.R.attr.colorPrimaryContainer, 0xFF284777);
        cOnPrimC = col(com.google.android.material.R.attr.colorOnPrimaryContainer, 0xFFD6E3FF);
        cSecC = col(com.google.android.material.R.attr.colorSecondaryContainer, 0xFF3E4759);
        cOnSecC = col(com.google.android.material.R.attr.colorOnSecondaryContainer, 0xFFDAE2F9);
        cErr = col(com.google.android.material.R.attr.colorError, 0xFFFFB4AB);
        cOnErr = col(com.google.android.material.R.attr.colorOnError, 0xFF690005);
        cErrC = col(com.google.android.material.R.attr.colorErrorContainer, 0xFF93000A);
        cOnErrC = col(com.google.android.material.R.attr.colorOnErrorContainer, 0xFFFFDAD6);
        cTerC = col(com.google.android.material.R.attr.colorTertiaryContainer, 0xFF583E5B);
        cOnTerC = col(com.google.android.material.R.attr.colorOnTertiaryContainer, 0xFFFBD7FC);
        pr = getSharedPreferences("rrc", MODE_PRIVATE);
        last = pr.getString("last", Cfg.APP200);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(cBg);
        root.setOnApplyWindowInsetsListener((v, i) -> {
            v.setPadding(dp(16), i.getSystemWindowInsetTop() + dp(8), dp(16), i.getSystemWindowInsetBottom());
            return i;
        });

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        TextView title = tv("Частота экрана", 30, cOn, false);
        title.setPadding(dp(4), dp(16), 0, 0);
        head.addView(title);
        TextView sub = tv("OnePlus 16 · ColorOS 17 · LSPosed", 13, cOnVar, false);
        sub.setPadding(dp(4), dp(2), 0, dp(4));
        head.addView(sub);

        // --- статус + старт/стоп
        LinearLayout st = card(head, null);
        pill = tv("", 12, cOnPrimC, true);
        pill.setPadding(dp(14), dp(6), dp(14), dp(6));
        st.addView(pill, new LinearLayout.LayoutParams(-2, -2));
        prog = new LinearProgressIndicator(this);
        prog.setIndeterminate(true);
        LinearLayout.LayoutParams pgp = new LinearLayout.LayoutParams(-1, -2);
        pgp.topMargin = dp(12);
        st.addView(prog, pgp);
        status = tv("", 13, cOn, false);
        status.setPadding(0, dp(12), 0, dp(12));
        status.setLineSpacing(0, 1.2f);
        st.addView(status);
        startBtn = new MaterialButton(this);
        startBtn.setAllCaps(false); startBtn.setTextSize(16);
        startBtn.setOnClickListener(v -> apply(cur.equals(Cfg.STOCK) ? last : Cfg.STOCK));
        st.addView(startBtn, new LinearLayout.LayoutParams(-1, dp(56)));
        LinearLayout tools = new LinearLayout(this);
        bChk = tonal("Проверка"); bDump = tonal("Дамп");
        bChk.setOnClickListener(v -> { diag.setVisibility(View.VISIBLE); diag.setText("Проверка…");
            io.execute(() -> { String d = Ctl.dumpsys(); ui.post(() -> diag.setText(d)); }); });
        bDump.setOnClickListener(v -> io.execute(() -> { String d = Ctl.dump(); ui.post(() -> { diag.setVisibility(View.VISIBLE); diag.setText(d); }); }));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, dp(48), 1);
        tp.topMargin = dp(8); tp.rightMargin = dp(4);
        LinearLayout.LayoutParams tp2 = new LinearLayout.LayoutParams(0, dp(48), 1);
        tp2.topMargin = dp(8); tp2.leftMargin = dp(4);
        tools.addView(bChk, tp); tools.addView(bDump, tp2);
        st.addView(tools);
        diag = tv("", 10, cOnVar, false);
        diag.setTypeface(Typeface.MONOSPACE);
        diag.setVisibility(View.GONE);
        diag.setMaxLines(12);
        st.addView(diag);

        // --- режим
        LinearLayout md = card(head, null);
        md.addView(tv("Режим работы", 14, cOnVar, true));
        grp = new MaterialButtonToggleGroup(this);
        grp.setSingleSelection(true); grp.setSelectionRequired(true);
        b185 = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        b200 = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        b185.setText("185 Гц везде"); b200.setText("Свои Гц по приложениям");
        b185.setAllCaps(false); b200.setAllCaps(false);
        b185.setId(View.generateViewId()); b200.setId(View.generateViewId());
        grp.addView(b185, new LinearLayout.LayoutParams(0, dp(48), 1));
        grp.addView(b200, new LinearLayout.LayoutParams(0, dp(48), 1.3f));
        grp.check(last.equals(Cfg.F185) ? b185.getId() : b200.getId());
        grp.addOnButtonCheckedListener((g, id, checked) -> { if (checked && !syncing) pick(id == b185.getId() ? Cfg.F185 : Cfg.APP200); });
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, -2);
        gp.topMargin = dp(10); gp.bottomMargin = dp(8);
        md.addView(grp, gp);
        md.addView(tv("Остальные приложения работают на 120 Гц с адаптивной частотой.", 12, cOnVar, false));

        // --- ползунок частоты
        MaterialCardView[] hold = new MaterialCardView[1];
        LinearLayout hc = card(head, hold);
        hzCard = hold[0];
        hc.addView(tv("Частота в выбранных приложениях", 14, cOnVar, true));
        hzText = tv("", 40, cPrim, false);
        hzText.setPadding(0, dp(4), 0, 0);
        hc.addView(hzText);
        hzSub = tv("", 12, cOnVar, false);
        hc.addView(hzSub);
        slider = new Slider(this);
        slider.setValueFrom(0); slider.setValueTo(Cfg.MODES.length - 1); slider.setStepSize(1); slider.setValue(idxOf(hz));
        slider.setLabelFormatter(v -> Cfg.MODES[(int) v] + " Гц");
        slider.addOnChangeListener((s, v, user) -> {
            hz = Cfg.MODES[(int) v]; updHz();
            if (user) { ui.removeCallbacks(auto); ui.postDelayed(auto, 450); }   // применить сразу, без перезапуска
        });
        hc.addView(slider, new LinearLayout.LayoutParams(-1, -2));
        hc.addView(tv("60 · 90 · 120 · 165 · 185 · 200", 12, cOnVar, false));
        hc.addView(tv("Показаны только режимы, которые панель реально поддерживает. 200 Гц — разгон панели (DDIC) поверх 185 Гц.", 11, cOnVar, false));

        // --- оптимизация
        LinearLayout oc = card(head, null);
        oc.addView(tv("Оптимизация", 14, cOnVar, true));
        LinearLayout orow = new LinearLayout(this);
        orow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout otx = new LinearLayout(this);
        otx.setOrientation(LinearLayout.VERTICAL);
        otx.addView(tv("Очищать фон при входе в игру", 15, cOn, false));
        otx.addView(tv("Закрывает фоновые процессы обычных приложений (кроме исключений, системных и музыки/навигации). Нужные службы система поднимет сама.", 11, cOnVar, false));
        orow.addView(otx, new LinearLayout.LayoutParams(0, -2, 1));
        optSw = new com.google.android.material.materialswitch.MaterialSwitch(this);
        optSw.setOnCheckedChangeListener((c, on) -> {
            if (syncing) return;
            optOn = on;
            io.execute(() -> Ctl.put(this, Cfg.K_OPT, on ? "1" : "0"));
        });
        orow.addView(optSw);
        oc.addView(orow);
        bKeep = tonal("Исключения");
        bKeep.setOnClickListener(v -> showKeep());
        LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(-1, dp(48));
        kp.topMargin = dp(10);
        oc.addView(bKeep, kp);

        // --- для игр
        LinearLayout gc = card(head, null);
        gc.addView(tv("Для игр", 14, cOnVar, true));
        LinearLayout grow = new LinearLayout(this);
        grow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout gtx = new LinearLayout(this);
        gtx.setOrientation(LinearLayout.VERTICAL);
        gtx.addView(tv("Заблокировать автояркость", 15, cOn, false));
        gtx.addView(tv("В выбранных приложениях яркость не меняется сама; после выхода автояркость возвращается как была.", 11, cOnVar, false));
        grow.addView(gtx, new LinearLayout.LayoutParams(0, -2, 1));
        briSw = new com.google.android.material.materialswitch.MaterialSwitch(this);
        briSw.setOnCheckedChangeListener((c, on) -> {
            if (syncing) return;
            briOn = on;
            io.execute(() -> Ctl.put(this, Cfg.K_BRI, on ? "1" : "0"));
        });
        grow.addView(briSw);
        gc.addView(grow);

        // --- приложения: заголовок списка
        LinearLayout ap = card(head, null);
        LinearLayout hd = new LinearLayout(this);
        hd.setGravity(Gravity.CENTER_VERTICAL);
        hd.addView(tv("Приложения", 14, cOnVar, true), new LinearLayout.LayoutParams(0, -2, 1));
        counter = tv("", 13, cPrim, true);
        hd.addView(counter);
        ap.addView(hd);
        LinearLayout sb = new LinearLayout(this);
        bAll = tonal("Все"); bNone = tonal("Снять"); bGames = tonal("Игры");
        bAll.setOnClickListener(v -> { Set<String> n = new LinkedHashSet<>(); for (String[] a : all) n.add(a[0]); setSel(n); });
        bNone.setOnClickListener(v -> setSel(new LinkedHashSet<>()));
        bGames.setOnClickListener(v -> { Set<String> n = new LinkedHashSet<>(sel); n.addAll(games); setSel(n); });
        for (MaterialButton b : new MaterialButton[]{bAll, bNone, bGames}) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(44), 1);
            p.topMargin = dp(10); p.rightMargin = dp(3); p.leftMargin = dp(3);
            b.setPadding(dp(4), 0, dp(4), 0);
            sb.addView(b, p);
        }
        ap.addView(sb);
        TextInputLayout til = new TextInputLayout(this, null, com.google.android.material.R.attr.textInputOutlinedStyle);
        til.setHint("Поиск приложения");
        TextInputEditText search = new TextInputEditText(til.getContext());
        search.setSingleLine();
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
            public void onTextChanged(CharSequence s, int a, int b2, int c) { query = s.toString().toLowerCase(); filter(); }
            public void afterTextChanged(Editable s) {}
        });
        til.addView(search, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = dp(10);
        ap.addView(til, sp);

        ListView lv = new ListView(this);
        lv.setDivider(null);
        lv.setClipToPadding(false);
        lv.addHeaderView(head, null, false);
        adapter = new Adapter();
        lv.setAdapter(adapter);
        root.addView(lv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        updHz();

        io.execute(() -> {
            Ctl.ensurePerm(this);
            PackageManager pm = getPackageManager();
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<String[]> l = new ArrayList<>();
            Set<String> seen = new LinkedHashSet<>();
            Set<String> g = new HashSet<>();
            for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
                String p = ri.activityInfo.packageName;
                if (seen.add(p)) {
                    String lb = String.valueOf(ri.loadLabel(pm));
                    l.add(new String[]{p, lb});
                    labels.put(p, lb);
                    try { icons.put(p, ri.loadIcon(pm)); } catch (Throwable ignored) {}
                    ApplicationInfo ai = ri.activityInfo.applicationInfo;
                    if (ai != null && (ai.category == ApplicationInfo.CATEGORY_GAME || (ai.flags & ApplicationInfo.FLAG_IS_GAME) != 0)) g.add(p);
                }
            }
            Set<String> s = Ctl.apps(this);
            Collections.sort(l, (x, y) -> {
                boolean a = s.contains(x[0]), c2 = s.contains(y[0]);
                return a != c2 ? (a ? -1 : 1) : x[1].compareToIgnoreCase(y[1]);
            });
            String m = Ctl.mode(this);
            int h = Cfg.eff(Ctl.hz(this));
            boolean o = "1".equals(Ctl.get(this, Cfg.K_OPT, "0"));
            Set<String> kk = Ctl.keep(this);
            ui.post(() -> { all.addAll(l); games.addAll(g); sel = new LinkedHashSet<>(s); cur = m; hz = h; optOn = o; keep = kk; briOn = "1".equals(Ctl.get(this, Cfg.K_BRI, "0"));
                if (!m.equals(Cfg.STOCK)) last = m;
                slider.setValue(idxOf(hz)); updHz(); filter(); render(); });
        });
    }

    private void filter() {
        shown.clear();
        for (String[] a : all) if (query.isEmpty() || a[1].toLowerCase().contains(query) || a[0].contains(query)) shown.add(a);
        adapter.notifyDataSetChanged();
    }

    private int idxOf(int h) {
        int e = Cfg.eff(h);
        for (int i = 0; i < Cfg.MODES.length; i++) if (Cfg.MODES[i] == e) return i;
        return Cfg.MODES.length - 1;
    }

    /** Диалог исключений: выбранные сверху, подсвечены, с галочкой и счётчиком. */
    private void showKeep() {
        if (all.isEmpty()) return;
        final Set<String> work = new LinkedHashSet<>(keep);
        final List<String[]> items = new ArrayList<>(all);
        Collections.sort(items, (x, y) -> {
            boolean p = work.contains(x[0]), q = work.contains(y[0]);
            return p != q ? (p ? -1 : 1) : x[1].compareToIgnoreCase(y[1]);
        });
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(8), dp(20), dp(8), 0);
        final TextView ttl = tv("", 18, cOn, false);
        ttl.setPadding(dp(16), 0, dp(16), dp(10));
        box.addView(ttl);
        final Runnable upd = () -> ttl.setText("Не закрывать в фоне · выбрано " + work.size());
        upd.run();
        ListView dl = new ListView(this);
        dl.setDivider(null);
        final BaseAdapter ad = new BaseAdapter() {
            public int getCount() { return items.size(); }
            public Object getItem(int i) { return items.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View v, ViewGroup g) {
                final String[] a = items.get(i);
                boolean on = work.contains(a[0]);
                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(12), dp(8), dp(12), dp(8));
                if (on) row.setBackground(rr(cPrimC, 16));
                ImageView ic = new ImageView(MainActivity.this);
                ic.setImageDrawable(icons.get(a[0]));
                row.addView(ic, new LinearLayout.LayoutParams(dp(36), dp(36)));
                TextView t = tv(a[1], 15, on ? cOnPrimC : cOn, on);
                t.setSingleLine();
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1);
                tp.leftMargin = dp(12);
                row.addView(t, tp);
                com.google.android.material.checkbox.MaterialCheckBox cb = new com.google.android.material.checkbox.MaterialCheckBox(MainActivity.this);
                cb.setChecked(on); cb.setClickable(false); cb.setFocusable(false);
                row.addView(cb);
                row.setOnClickListener(x -> { if (!work.remove(a[0])) work.add(a[0]); upd.run(); notifyDataSetChanged(); });
                return row;
            }
        };
        dl.setAdapter(ad);
        box.addView(dl, new LinearLayout.LayoutParams(-1, getResources().getDisplayMetrics().heightPixels * 55 / 100));
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setView(box)
            .setPositiveButton("Готово", (d, w) -> {
                keep = new LinkedHashSet<>(work);
                final Set<String> n = keep;
                io.execute(() -> Ctl.saveKeep(this, n));
                render();
            })
            .setNegativeButton("Отмена", null).show();
    }

    private void updHz() {
        hzText.setText(hz + " Гц");
        hzSub.setText(hz >= 200 ? "разгон панели до 200 Гц (регистр DDIC)" : "режим панели " + hz + " Гц");
    }

    private void pick(String m) {
        last = m;
        pr.edit().putString("last", m).apply();
        if (!cur.equals(Cfg.STOCK) && !cur.equals(m)) apply(m); else render();
    }

    private void apply(final String m) { run(m, sel, hz); }

    /** Применить конфигурацию (режим, приложения, частота); UI обновляется только по результату. */
    private void run(final String m, final Set<String> next, final int h) {
        if (busy) return;
        busy = true; render();
        io.execute(() -> {
            Ctl.setHz(this, h);
            Ctl.Res r = Ctl.apply(this, m, next);
            ui.post(() -> {
                busy = false; lastOk = r.ok; lastMsg = r.msg;
                cur = r.ok ? m : Ctl.mode(this);
                if (r.ok && !m.equals(Cfg.STOCK)) { last = m; pr.edit().putString("last", m).apply(); }
                sel = new LinkedHashSet<>(Ctl.apps(this));
                render();
                if (pendingApply) { pendingApply = false; commitHz(); }
            });
        });
    }

    private void setSel(Set<String> next) {
        if (busy) return;
        sel = next; render();
        if (cur.equals(Cfg.STOCK)) { io.execute(() -> Ctl.saveApps(this, next)); return; }
        run(cur, next, hz);
    }

    private void commitHz() {
        final int h = hz;
        if (busy) { pendingApply = true; return; }
        if (cur.equals(Cfg.STOCK)) { io.execute(() -> Ctl.setHz(this, h)); return; }
        run(cur, sel, h);
    }

    private void render() {
        boolean run = !cur.equals(Cfg.STOCK);
        Ctl.Status st = Ctl.status(this);
        boolean f185 = last.equals(Cfg.F185);
        int pbg, pfg;
        String pt;
        if (busy) { pbg = cTerC; pfg = cOnTerC; pt = "ПРИМЕНЯЮ…"; }
        else if (!lastOk) { pbg = cErrC; pfg = cOnErrC; pt = "ОШИБКА"; }
        else if (run) { pbg = cPrimC; pfg = cOnPrimC; pt = "РАБОТАЕТ"; }
        else { pbg = cHigh; pfg = cOnVar; pt = "ОСТАНОВЛЕНО"; }
        pill.setText(pt); pill.setTextColor(pfg); pill.setBackground(rr(pbg, 20));
        prog.setVisibility(busy ? View.VISIBLE : View.INVISIBLE);

        StringBuilder sb = new StringBuilder();
        if (run) {
            sb.append("Режим: ").append(cur.equals(Cfg.F185) ? "185 Гц везде" : "по приложениям, цель " + Cfg.eff(hz) + " Гц").append('\n');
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
        startBtn.setBackgroundTintList(ColorStateList.valueOf(run ? cErr : cPrim));
        startBtn.setTextColor(run ? cOnErr : cOnPrim);
        startBtn.setEnabled(!busy);
        int want = f185 ? b185.getId() : b200.getId();
        if (grp.getCheckedButtonId() != want) { syncing = true; grp.check(want); syncing = false; }
        b185.setEnabled(!busy); b200.setEnabled(!busy);
        hzCard.setVisibility(f185 ? View.GONE : View.VISIBLE);
        slider.setEnabled(!busy);
        if (optSw.isChecked() != optOn) { syncing = true; optSw.setChecked(optOn); syncing = false; }
        if (briSw.isChecked() != briOn) { syncing = true; briSw.setChecked(briOn); syncing = false; }
        bKeep.setText("Исключения (" + keep.size() + ")");
        for (MaterialButton b : new MaterialButton[]{bAll, bNone, bGames}) b.setEnabled(!busy);
        counter.setText("выбрано " + sel.size() + " из " + all.size());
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
            LinearLayout row; ImageView ic; TextView t1, t2; MaterialSwitch sw;
            if (v == null) {
                row = new LinearLayout(MainActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(8), dp(8), dp(8), dp(8));
                ic = new ImageView(MainActivity.this);
                row.addView(ic, new LinearLayout.LayoutParams(dp(44), dp(44)));
                LinearLayout colm = new LinearLayout(MainActivity.this);
                colm.setOrientation(LinearLayout.VERTICAL);
                t1 = tv("", 15, cOn, false); t1.setSingleLine();
                t2 = tv("", 11, cOnVar, false); t2.setSingleLine();
                colm.addView(t1); colm.addView(t2);
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1);
                cp.leftMargin = dp(14);
                row.addView(colm, cp);
                sw = new MaterialSwitch(MainActivity.this);
                row.addView(sw);
                row.setTag(new Object[]{ic, t1, t2, sw});
            } else row = (LinearLayout) v;
            Object[] h = (Object[]) row.getTag();
            ic = (ImageView) h[0]; t1 = (TextView) h[1]; t2 = (TextView) h[2]; sw = (MaterialSwitch) h[3];
            final String[] a = shown.get(i);
            final MaterialSwitch fsw = sw;
            ic.setImageDrawable(icons.get(a[0]));
            t1.setText(a[1]); t2.setText(a[0]);
            sw.setOnCheckedChangeListener(null);
            sw.setChecked(sel.contains(a[0]));
            sw.setEnabled(!busy);
            sw.setOnCheckedChangeListener((c, on) -> {
                Set<String> n = new LinkedHashSet<>(sel);
                if (on) n.add(a[0]); else n.remove(a[0]);
                setSel(n);
            });
            row.setOnClickListener(x -> { if (!busy) fsw.toggle(); });
            return row;
        }
    }
}
