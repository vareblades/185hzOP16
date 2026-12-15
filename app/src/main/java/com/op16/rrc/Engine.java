package com.op16.rrc;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.provider.Settings;
import de.robv.android.xposed.XposedBridge;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Работает внутри system_server. Решает, какой режим нужен прямо сейчас, и применяет его. */
final class Engine {
    /** Целевой индекс режима ColorOS для хуков; -1 = режим STOCK, хуки пропускают всё без изменений. */
    static volatile int idx = -1;
    static ClassLoader cl;
    static volatile Object policy;                 // экземпляр OplusRefreshRatePolicyImpl (из хука)
    private static volatile String curMode = Cfg.STOCK;
    private static volatile Set<String> curApps = new HashSet<>();
    static String fgPkg() { return fg; }

    private static final java.util.ArrayDeque<String> TR = new java.util.ArrayDeque<>();
    private static volatile boolean trScheduled;

    /** Трассировка вызовов политики ColorOS, пока на экране разрешённое приложение (для диагностики). */
    static void trace(String s) {
        synchronized (TR) { TR.add((System.currentTimeMillis() % 100000) + " " + s); while (TR.size() > 300) TR.poll(); }
        if (h != null && !trScheduled) { trScheduled = true; h.postDelayed(Engine::flushTrace, 1500); }
    }

    private static void flushTrace() {
        trScheduled = false;
        StringBuilder sb = new StringBuilder();
        synchronized (TR) { for (String l : TR) sb.append(l).append('\n'); }
        try { java.io.FileOutputStream o = new java.io.FileOutputStream("/data/system/op16rrc_trace.txt"); o.write(sb.toString().getBytes("UTF-8")); o.close(); } catch (Throwable ignored) {}
    }

    private static int lastSig, lastDdic = 99;
    private static volatile boolean wantNow;

    /** Панель может сбросить D8 при смене режима/выходе из сна — пока нужен 200 Гц, проверяем и возвращаем. */
    private static final Runnable WD = new Runnable() {
        @Override public void run() {
            if (!wantNow) return;
            try {
                android.os.PowerManager pm = (android.os.PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
                if (pm.isInteractive()) {
                    int r = Ddic.set(true);
                    if (r != lastDdic) recompute(0);
                }
            } catch (Throwable t) { XposedBridge.log("[RRC] wd: " + t); }
            if (wantNow) h.postDelayed(this, 3000);
        }
    };

    /** Можно ли снимать потолок ColorOS для этого пакета. */
    static boolean allow(String pkg) {
        return Cfg.F185.equals(curMode) || (Cfg.APP200.equals(curMode) && pkg != null && curApps.contains(pkg));
    }
    private static volatile Set<String> keep = new HashSet<>();
    private static String lastOptPkg = "";
    private static volatile String optNote = "";

    /** Закрывает фоновые процессы обычных (не системных) приложений, как это делает система при нехватке памяти.
     *  Не трогает: игру, клавиатуру, системные приложения, исключения, процессы с foreground-службами (музыка, навигация). */
    private static String optimize() {
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            android.content.pm.PackageManager pm = ctx.getPackageManager();
            String ime = Settings.Secure.getString(cr, "default_input_method");
            String imePkg = ime == null ? "" : ime.split("/")[0];
            Set<String> done = new HashSet<>();
            for (android.app.ActivityManager.RunningAppProcessInfo p : am.getRunningAppProcesses()) {
                if (p.importance < android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE || p.pkgList == null) continue;
                for (String pk : p.pkgList) {
                    if (pk.equals(fg) || pk.equals("com.op16.rrc") || pk.equals(imePkg) || keep.contains(pk) || done.contains(pk)) continue;
                    try {
                        android.content.pm.ApplicationInfo ai = pm.getApplicationInfo(pk, 0);
                        if ((ai.flags & (android.content.pm.ApplicationInfo.FLAG_SYSTEM | android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0) continue;
                    } catch (Throwable t) { continue; }
                    am.killBackgroundProcesses(pk);
                    done.add(pk);
                }
            }
            optCnt = done.size();
            return "очистка фона: закрыто приложений " + done.size();
        } catch (Throwable t) { return "очистка фона не удалась: " + t; }
    }

    private static void toast(final String t) {
        try {
            new Handler(android.os.Looper.getMainLooper()).post(() -> {
                try { android.widget.Toast.makeText(ctx, t, android.widget.Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) {}
            });
        } catch (Throwable ignored) {}
    }

    private static boolean briLocked;
    private static String lastToastPkg = "";
    private static volatile int optCnt;
    static volatile int effHz = 200;
    /** Целевая частота для окна выбранного приложения: 999 = максимум панели (185/200), иначе ближайший режим. */
    static int modeHz() { return Cfg.F185.equals(curMode) || effHz >= 200 ? 999 : effHz; }
    static final StringBuilder HOOKS = new StringBuilder();

    private static Context ctx;
    private static Handler h;
    private static android.content.ContentResolver cr;
    private static String fg = "";
    private static boolean started;

    static synchronized void ensure(Context c) {
        if (started || c == null) return;
        started = true;
        try {
            ctx = c;
            cr = c.getContentResolver();
            HandlerThread t = new HandlerThread("op16rrc");
            t.start();
            h = new Handler(t.getLooper());
            ContentObserver o = new ContentObserver(h) {
                @Override public void onChange(boolean s) { recompute(0); }
                @Override public void onChange(boolean s, Uri u) { recompute(0); }
            };
            for (String k : new String[]{Cfg.K_MODE, Cfg.K_APPS, Cfg.K_SEQ, Cfg.K_HZ, Cfg.K_OPT, Cfg.K_KEEP, Cfg.K_BRI})
                cr.registerContentObserver(Settings.Secure.getUriFor(k), false, o);
            IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_SCREEN_OFF);
            c.registerReceiver(new BroadcastReceiver() {
                @Override public void onReceive(Context cc, Intent i) {
                    if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) recompute(600); // даём панели проснуться
                }
            }, f, null, h);
            Ddic.orig = Settings.Secure.getString(cr, Cfg.K_D8);
            recompute(3000);
            h.post(Engine::dump);
            XposedBridge.log("[RRC] engine started");
        } catch (Throwable t) {
            XposedBridge.log("[RRC] engine start failed: " + t);
        }
    }

    static void onForeground(String pkg) {
        if (h == null || pkg == null || pkg.equals(fg) || pkg.equals("com.android.systemui")) return;
        fg = pkg;
        recompute(0);
    }

    static void recompute(long delay) {
        if (h == null) return;
        h.removeCallbacks(R);
        h.postDelayed(R, delay);
    }

    private static final Runnable R = new Runnable() {
        @Override public void run() {
            try { doRecompute(); } catch (Throwable t) { XposedBridge.log("[RRC] recompute: " + t); }
        }
    };

    private static String sec(String k) { return Settings.Secure.getString(cr, k); }
    private static String sys(String k) { return Settings.System.getString(cr, k); }

    private static void put(boolean secure, String k, String v) {
        try {
            if (v == null) {
                cr.delete(Uri.withAppendedPath(secure ? Settings.Secure.CONTENT_URI : Settings.System.CONTENT_URI, k), null, null);
            } else if (secure) Settings.Secure.putString(cr, k, v);
            else Settings.System.putString(cr, k, v);
        } catch (Throwable t) {
            XposedBridge.log("[RRC] put " + k + ": " + t);
        }
    }

    private static void putIfDiff(boolean secure, String k, String v) {
        String cur = secure ? sec(k) : sys(k);
        if (!v.equals(cur)) put(secure, k, v);
    }

    private static String enc(String s) { return s == null ? "~" : s; }
    private static String dec(String s) { return "~".equals(s) ? null : s; }

    private static void saveSnapshot() {
        if (sec(Cfg.K_SNAP) != null) return;
        put(true, Cfg.K_SNAP, enc(sec(Cfg.S_CHOICE)) + "|" + enc(sec(Cfg.S_CUSTOM)) + "|" + enc(sys(Cfg.S_PEAK)) + "|" + enc(sys(Cfg.S_MIN)));
    }

    private static void restoreSnapshot() {
        String s = sec(Cfg.K_SNAP);
        if (s == null) return;
        String[] p = s.split("\\|", -1);
        if (p.length == 4) {
            put(true, Cfg.S_CHOICE, dec(p[0]));
            put(true, Cfg.S_CUSTOM, dec(p[1]));
            put(false, Cfg.S_PEAK, dec(p[2]));
            put(false, Cfg.S_MIN, dec(p[3]));
        }
        put(true, Cfg.K_SNAP, null);
    }

    private static Object call(Object o, Class<?> k, String name, Class<?>[] types, Object... args) throws Exception {
        java.lang.reflect.Method m = k.getDeclaredMethod(name, types);
        m.setAccessible(true);
        return m.invoke(o, args);
    }

    /** Перечитать таблицу без перезагрузки: mInit=false + init(Context), затем пересчёт окон. */
    private static void reload(Set<String> apps) {
        StringBuilder log = new StringBuilder();
        try {
            Class<?> k = Class.forName("com.android.server.wm.OplusRefreshRateConfigs", false, cl);
            Object inst = call(null, k, "getInstance", new Class<?>[0]);
            java.lang.reflect.Field fi = k.getDeclaredField("mInit"); fi.setAccessible(true); fi.setBoolean(inst, false);
            call(inst, k, "init", new Class<?>[]{Context.class}, ctx);
            log.append("reload: init OK\n");
            Object pol = policy;
            if (pol != null) {
                try { call(pol, pol.getClass(), "checkWindowRefreshRateChange", new Class<?>[0]); log.append("policy.checkWindowRefreshRateChange OK\n"); }
                catch (Throwable t) { log.append("policy refresh: ").append(t).append('\n'); }
            } else log.append("policy instance unknown\n");
            for (String p : apps) {
                if (p.isEmpty()) continue;
                try {
                    Object it = call(inst, k, "findPolicyItem", new Class<?>[]{String.class, String.class, boolean.class}, p, null, false);
                    log.append(p).append(" -> ").append(it);
                    if (it != null) for (java.lang.reflect.Field f : it.getClass().getDeclaredFields()) { f.setAccessible(true); log.append(' ').append(f.getName()).append('=').append(f.get(it)); }
                    log.append('\n');
                } catch (Throwable t) { log.append(p).append(" item: ").append(t).append('\n'); }
            }
        } catch (Throwable t) { log.append("reload ERR ").append(t).append('\n'); }
        try { java.io.FileOutputStream o = new java.io.FileOutputStream("/data/system/op16rrc_reload.txt"); o.write(log.toString().getBytes("UTF-8")); o.close(); } catch (Throwable ignored) {}
        XposedBridge.log("[RRC] " + log);
    }

    private static void dump() {
        try {
            StringBuilder sb = new StringBuilder();
            for (String n : new String[]{"OplusRefreshRateConfigs", "OplusRefreshRatePolicyImpl", "OplusRefreshRateUtils", "OplusRefreshRateCore"}) {
                try {
                    Class<?> k = Class.forName("com.android.server.wm." + n, false, cl);
                    sb.append("# ").append(n).append('\n');
                    for (java.lang.reflect.Field f : k.getDeclaredFields()) sb.append("F ").append(f.getType().getSimpleName()).append(' ').append(f.getName()).append('\n');
                    for (java.lang.reflect.Method m : k.getDeclaredMethods()) {
                        sb.append("M ").append(m.getReturnType().getSimpleName()).append(' ').append(m.getName()).append('(');
                        for (Class<?> p : m.getParameterTypes()) sb.append(p.getSimpleName()).append(',');
                        sb.append(")\n");
                    }
                } catch (Throwable t) { sb.append("# ").append(n).append(" ERR ").append(t).append('\n'); }
            }
            java.io.FileOutputStream o = new java.io.FileOutputStream("/data/system/op16rrc_dump.txt");
            o.write(sb.toString().getBytes("UTF-8")); o.close();
        } catch (Throwable t) { XposedBridge.log("[RRC] dump: " + t); }
    }

    private static void doRecompute() {
        restoreSnapshot();   // убрать следы v1 (глобальные настройки), если остались
        String mode = sec(Cfg.K_MODE);
        if (mode == null) mode = Cfg.STOCK;
        String appsS = sec(Cfg.K_APPS);
        Set<String> apps = new HashSet<>(Arrays.asList((appsS == null ? "" : appsS).split(",")));
        String seq = sec(Cfg.K_SEQ);
        if (seq == null) seq = "0";
        {   // автояркость: выключаем в выбранном приложении, возвращаем прежний режим при выходе / остановке
            boolean inSel = Cfg.APP200.equals(mode) && apps.contains(fg) && "1".equals(sec(Cfg.K_BRI));
            String sv = sec(Cfg.K_BRISAVE);
            if (!briLocked && sv != null && !inSel) { put(false, "screen_brightness_mode", sv); put(true, Cfg.K_BRISAVE, null); }   // остался с прошлого запуска
            if (inSel && !briLocked) {
                String c0 = sys("screen_brightness_mode");
                if (sv == null) put(true, Cfg.K_BRISAVE, c0 == null ? "1" : c0);
                put(false, "screen_brightness_mode", "0");
                briLocked = true;
            } else if (!inSel && briLocked) {
                String b = sec(Cfg.K_BRISAVE);
                put(false, "screen_brightness_mode", b == null ? "1" : b);
                put(true, Cfg.K_BRISAVE, null);
                briLocked = false;
            }
        }
        int ddic, target = -1;
        String note = "";
        if (Cfg.STOCK.equals(mode)) {
            ddic = Ddic.set(false);
            wantNow = false;
            lastOptPkg = ""; optNote = ""; lastToastPkg = "";
            if (ddic == 0) put(true, Cfg.K_D8, null); else note = "DDIC не откатился: " + Ddic.err;
        } else {
            int hv = 200;
            try { hv = Integer.parseInt(sec(Cfg.K_HZ)); } catch (Throwable ignored) {}
            effHz = Cfg.eff(hv);
            boolean selFg = Cfg.APP200.equals(mode) && apps.contains(fg);
            boolean want200 = selFg && effHz >= 200;
            target = Cfg.F185.equals(mode) ? 185 : selFg ? Math.min(effHz, 185) : 120;
            ddic = Ddic.set(want200);
            wantNow = want200;
            h.removeCallbacks(WD);
            if (want200) h.postDelayed(WD, 3000);
            if (Ddic.orig != null) put(true, Cfg.K_D8, Ddic.orig); else if (!want200) put(true, Cfg.K_D8, null);
            if (!want200 && ddic == -2 && Ddic.orig != null) recompute(2000);   // панель не была готова вернуть D8 — повторить
            if (want200 && ddic != 1) note = "200 Гц не включён (будет 185): " + Ddic.err;
            String ks = sec(Cfg.K_KEEP);
            keep = new HashSet<>(Arrays.asList((ks == null ? "" : ks).split(",")));
            if (selFg && "1".equals(sec(Cfg.K_OPT))) {
                if (!fg.equals(lastOptPkg)) { lastOptPkg = fg; optNote = optimize(); }
                if (!optNote.isEmpty()) note = note.isEmpty() ? optNote : note + "; " + optNote;
            } else { lastOptPkg = ""; optNote = ""; }
            if (selFg) {
                if (!fg.equals(lastToastPkg)) {
                    lastToastPkg = fg;
                    toast("Частота " + (want200 && ddic == 1 ? 200 : target) + " Гц" + ("1".equals(sec(Cfg.K_OPT)) ? " · закрыто приложений: " + optCnt : ""));
                }
            } else lastToastPkg = "";
        }
        curMode = mode; curApps = apps; lastDdic = ddic;
        int tbl = 0;
        try {
            String x = Ddic.rd(Table.TARGET);
            tbl = x.contains(Table.MARK) ? 1 : 0;
            int sig = x.hashCode();
            if (sig != lastSig) { lastSig = sig; reload(apps); }   // таблица изменилась — заставить ColorOS перечитать
        } catch (Throwable ignored) {}
        String st = seq + "|" + mode + "|" + fg + "|" + target + "|" + ddic + "|" + note.replace('|', '/') + "|" + HOOKS + "|" + System.currentTimeMillis() + "|" + tbl;
        put(true, Cfg.K_STATUS, st);
    }

    private Engine() {}
}
