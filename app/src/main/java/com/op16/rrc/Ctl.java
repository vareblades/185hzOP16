package com.op16.rrc;

import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.provider.Settings;
import android.view.Display;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** Сторона приложения: запись конфига, ожидание подтверждения от модуля, откат, диагностика. */
final class Ctl {
    static final class Res {
        boolean ok; String msg;
        Res(boolean ok, String msg) { this.ok = ok; this.msg = msg; }
    }

    static final class Status {
        String seq = "", mode = "", fg = "", note = "", hooks = "";
        int idx = -1, ddic = 0, tbl = 0; long ts;
    }

    private static final String WSS = "android.permission.WRITE_SECURE_SETTINGS";

    static String suOut(String cmd, long timeoutMs) {
        try {
            Process p = new ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start();
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String l; while ((l = r.readLine()) != null) sb.append(l).append('\n');
            }
            if (!p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) { p.destroyForcibly(); return null; }
            return p.exitValue() == 0 ? sb.toString() : null;
        } catch (Throwable t) { return null; }
    }

    static boolean su(String cmd) { return suOut(cmd, 8000) != null; }

    /** root в глобальном mount-namespace (иначе system_server не увидит mount). */
    static boolean suM(String cmd) {
        try {
            Process p = new ProcessBuilder("su", "-M", "-c", cmd).redirectErrorStream(true).start();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) { while (r.readLine() != null) { } }
            if (p.waitFor(15, TimeUnit.SECONDS) && p.exitValue() == 0) return true;
        } catch (Throwable ignored) {}
        return su(cmd);
    }

    static void ensurePerm(Context c) {
        if (c.checkSelfPermission(WSS) != PackageManager.PERMISSION_GRANTED)
            su("pm grant " + c.getPackageName() + " " + WSS);
    }

    static String get(Context c, String k, String def) {
        try { String v = Settings.Secure.getString(c.getContentResolver(), k); return v == null ? def : v; }
        catch (Throwable t) { return def; }
    }

    static boolean put(Context c, String k, String v) {
        if (!v.matches("[A-Za-z0-9._,|~-]*")) return false;
        try { return Settings.Secure.putString(c.getContentResolver(), k, v); }
        catch (SecurityException e) {
            ensurePerm(c);
            try { return Settings.Secure.putString(c.getContentResolver(), k, v); }
            catch (SecurityException e2) { return su("settings put secure " + k + " '" + v + "'"); }
        }
    }

    static boolean saveApps(Context c, Collection<String> apps) {
        StringBuilder a = new StringBuilder();
        for (String s : apps) { if (a.length() > 0) a.append(','); a.append(s); }
        return put(c, Cfg.K_APPS, a.toString());
    }

    static Set<String> apps(Context c) {
        Set<String> s = new LinkedHashSet<>();
        for (String a : get(c, Cfg.K_APPS, "").split(",")) if (!a.isEmpty()) s.add(a);
        return s;
    }

    static Set<String> keep(Context c) {
        Set<String> s = new LinkedHashSet<>();
        for (String a : get(c, Cfg.K_KEEP, "").split(",")) if (!a.isEmpty()) s.add(a);
        return s;
    }

    static boolean saveKeep(Context c, Collection<String> apps) {
        StringBuilder a = new StringBuilder();
        for (String s : apps) { if (a.length() > 0) a.append(','); a.append(s); }
        return put(c, Cfg.K_KEEP, a.toString());
    }

    static int hz(Context c) {
        try { return Math.max(30, Math.min(200, Integer.parseInt(get(c, Cfg.K_HZ, "200")))); } catch (Throwable t) { return 200; }
    }

    static void setHz(Context c, int hz) { put(c, Cfg.K_HZ, Integer.toString(hz)); }

    static String mode(Context c) { return get(c, Cfg.K_MODE, Cfg.STOCK); }

    static Status status(Context c) {
        Status s = new Status();
        String[] p = get(c, Cfg.K_STATUS, "").split("\\|", -1);
        if (p.length >= 8) {
            try {
                s.seq = p[0]; s.mode = p[1]; s.fg = p[2]; s.idx = Integer.parseInt(p[3]);
                s.ddic = Integer.parseInt(p[4]); s.note = p[5]; s.hooks = p[6]; s.ts = Long.parseLong(p[7]); if (p.length > 8) s.tbl = Integer.parseInt(p[8]);
            } catch (Throwable ignored) {}
        }
        return s;
    }

    /** Блокирующий вызов (не из UI-потока). Успех = модуль подтвердил применение именно этого запроса. */
    static synchronized Res apply(Context c, String mode, Collection<String> apps) {
        String pm = mode(c), pa = get(c, Cfg.K_APPS, "");
        Res r = applyInner(c, mode, apps);
        if (!r.ok && !Cfg.STOCK.equals(mode)) {   // не вышло — вернуть прежнюю конфигурацию, чтобы UI и система не расходились
            put(c, Cfg.K_APPS, pa); put(c, Cfg.K_MODE, pm); put(c, Cfg.K_SEQ, Long.toString(System.currentTimeMillis()));
        }
        return r;
    }

    private static Res applyInner(Context c, String mode, Collection<String> apps) {
        StringBuilder a = new StringBuilder();
        for (String s : apps) { if (a.length() > 0) a.append(','); a.append(s); }
        String terr = Table.apply(c, mode, apps);
        if (terr != null) return new Res(false, terr);
        String seq = Long.toString(System.currentTimeMillis());
        if (!put(c, Cfg.K_APPS, a.toString()) || !put(c, Cfg.K_MODE, mode) || !put(c, Cfg.K_SEQ, seq))
            return new Res(false, "Не удалось записать настройки. Нужен root (su) или разрешение WRITE_SECURE_SETTINGS.");
        Status st = null;
        for (int i = 0; i < 40; i++) {
            try { Thread.sleep(150); } catch (InterruptedException ignored) {}
            Status x = status(c);
            if (seq.equals(x.seq) && mode.equals(x.mode)) { st = x; break; }
        }
        if (st == null) {
            if (Cfg.STOCK.equals(mode)) {
                boolean r = shellRestore(c);
                return new Res(r, r ? "Модуль не ответил — исходные настройки возвращены напрямую (root)."
                        : "Модуль не ответил, откат не удался.");
            }
            return new Res(false, "Модуль не ответил. LSPosed → Модули → включить Refresh Rate Controller (область «Система»/android) → перезагрузка.");
        }
        if (Cfg.STOCK.equals(mode)) return new Res(st.ddic == 0, st.ddic == 0 ? "STOCK: всё возвращено к исходному состоянию." : st.note);
        String m = "Таблица записана" + (st.tbl == 1 ? " и видна системе" : ", НО система её не видит (mount namespace)")
                + ". Цель: " + st.idx + " Гц; панель 200 Гц: " + (st.ddic == 1 ? "включена" : "выкл")
                + ". Таблица читается ColorOS при загрузке: если частота не изменилась — перезагрузите телефон.";
        if (!st.note.isEmpty()) m += ". " + st.note;
        return new Res(true, m);
    }

    /** Аварийный откат без модуля: возвращает значения из снимка. */
    static boolean shellRestore(Context c) {
        String[] p = get(c, Cfg.K_SNAP, "").split("\\|", -1);
        boolean ok = true;
        if (p.length == 4) {
            ok &= setOrDel("secure", Cfg.S_CHOICE, p[0]);
            ok &= setOrDel("secure", Cfg.S_CUSTOM, p[1]);
            ok &= setOrDel("system", Cfg.S_PEAK, p[2]);
            ok &= setOrDel("system", Cfg.S_MIN, p[3]);
            if (ok) su("settings delete secure " + Cfg.K_SNAP);
        }
        return ok;
    }

    private static boolean setOrDel(String table, String k, String v) {
        return "~".equals(v) ? su("settings delete " + table + " " + k)
                : su("settings put " + table + " " + k + " '" + v.replaceAll("[^0-9.]", "") + "'");
    }

    static String displayInfo(Context c) {
        try {
            DisplayManager dm = (DisplayManager) c.getSystemService(Context.DISPLAY_SERVICE);
            Display d = dm.getDisplay(Display.DEFAULT_DISPLAY);
            float max = 0;
            for (Display.Mode m : d.getSupportedModes()) max = Math.max(max, m.getRefreshRate());
            return String.format("Дисплей: активный режим %.1f Гц, макс. в списке %.1f Гц", d.getMode().getRefreshRate(), max);
        } catch (Throwable t) { return "Дисплей: " + t; }
    }

    static String dumpsys() {
        String o = suOut("dumpsys display | grep -E 'mActiveModeId|mActiveSfDisplayMode|renderFrameRate' | head -6", 8000);
        return o == null ? "dumpsys недоступен (нет root?)" : o.trim();
    }

    static List<String> list(Set<String> s) { return new ArrayList<>(s); }

    /** Собирает логи приложения и модуля в Download/rrc_logs.txt. */
    static String exportLogs(Context c) {
        StringBuilder sb = new StringBuilder();
        try {
            String ver = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
            sb.append("Refresh Rate Controller ").append(ver).append('\n');
        } catch (Throwable ignored) {}
        sb.append(android.os.Build.MANUFACTURER).append(' ').append(android.os.Build.MODEL).append(' ').append(android.os.Build.DISPLAY)
          .append(" / Android ").append(android.os.Build.VERSION.RELEASE).append("\n\n");
        sb.append("== Настройки ==\nmode=").append(mode(c)).append("\nhz=").append(hz(c))
          .append("\napps=").append(get(c, Cfg.K_APPS, "")).append("\nopt=").append(get(c, Cfg.K_OPT, "0"))
          .append("\nkeep=").append(get(c, Cfg.K_KEEP, "")).append("\nbri=").append(get(c, Cfg.K_BRI, "0"))
          .append("\nstatus=").append(get(c, Cfg.K_STATUS, "")).append("\n\n");
        sb.append("== Дисплей ==\n").append(displayInfo(c)).append('\n').append(dumpsys()).append("\n\n");
        String[][] f = {{"trace", "cat /data/system/op16rrc_trace.txt"}, {"reload", "cat /data/system/op16rrc_reload.txt"},
                {"logcat (RRC/LSPosed/ошибки)", "logcat -d -t 1500 | grep -iE 'RRC|op16rrc|LSPosed|AndroidRuntime|FATAL'"}};
        for (String[] x : f) {
            String o = suOut(x[1], 15000);
            sb.append("== ").append(x[0]).append(" ==\n").append(o == null ? "(недоступно)" : o).append('\n');
        }
        try {
            java.io.File t = new java.io.File(c.getCacheDir(), "rrc_logs.txt");
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(t)) { o.write(sb.toString().getBytes("UTF-8")); }
            if (su("cp " + t.getAbsolutePath() + " /sdcard/Download/rrc_logs.txt")) return "Логи сохранены: Download/rrc_logs.txt";
            return "Не удалось скопировать в Download (нет root?).";
        } catch (Throwable e) { return "Экспорт не удался: " + e; }
    }

    static String dump() {
        boolean ok = su("cp /data/system/op16rrc_dump.txt /sdcard/Download/rrc_dump.txt; cp /data/system/op16rrc_reload.txt /sdcard/Download/rrc_reload.txt; cp /data/system/op16rrc_trace.txt /sdcard/Download/rrc_trace.txt");
        return ok ? "Дамп классов ColorOS сохранён: Download/rrc_dump.txt и rrc_reload.txt, rrc_trace.txt (пришлите trace)." : "Дампа нет: модуль ещё не создал его (перезагрузка после установки).";
    }

    private Ctl() {}
}
