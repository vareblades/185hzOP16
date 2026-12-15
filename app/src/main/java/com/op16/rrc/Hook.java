package com.op16.rrc;

import android.content.Context;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/** Точка входа LSPosed. Скоуп: только system_server ("android"). Термальные классы не затрагиваются. */
public class Hook implements IXposedHookLoadPackage {
    private static final String POLICY = "com.android.server.wm.OplusRefreshRatePolicyImpl";

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam p) {
        if (!"android".equals(p.packageName)) return;
        ClassLoader cl = p.classLoader;
        Engine.cl = cl;
        try {
            hookPolicy(cl);
        } catch (Throwable t) { XposedBridge.log("[RRC] policy hooks: " + t); }
        try {
            hookForeground(cl);
        } catch (Throwable t) { XposedBridge.log("[RRC] fg hooks: " + t); }
        XposedBridge.log("[RRC] hooks attached: " + Engine.HOOKS);
    }

    private static void ctxFrom(Object o) {
        try {
            Object c = XposedHelpers.getObjectField(o, "mContext");
            if (c instanceof Context) Engine.ensure((Context) c);
        } catch (Throwable ignored) {}
    }

    private static void hook(Class<?> c, String method, XC_MethodHook cb, String tag) {
        if (c == null) { XposedBridge.log("[RRC] class missing for " + tag); return; }
        try {
            java.util.Set<?> s = XposedBridge.hookAllMethods(c, method, cb);
            if (s != null && !s.isEmpty()) Engine.HOOKS.append(tag).append(';');
            else XposedBridge.log("[RRC] method not found: " + c.getName() + "." + method);
        } catch (Throwable t) { XposedBridge.log("[RRC] hook " + tag + ": " + t); }
    }

    private static void hookQuiet(Class<?> c, String method, XC_MethodHook cb) {
        if (c == null) return;
        try { XposedBridge.hookAllMethods(c, method, cb); } catch (Throwable ignored) {}
    }

    private static String fmt(Object o) {
        if (o == null) return "null";
        if (o instanceof Number || o instanceof Boolean || o instanceof String) { String s = String.valueOf(o); return s.length() > 60 ? s.substring(0, 60) : s; }
        return o.getClass().getSimpleName();
    }

    private static final class Trace extends XC_MethodHook {
        private final String n;
        Trace(String n) { this.n = n; }
        @Override protected void afterHookedMethod(MethodHookParam m) {
            try {
                String fg = Engine.fgPkg();
                if (!Engine.allow(fg)) return;
                StringBuilder sb = new StringBuilder(fg).append(' ').append(n).append('(');
                if (m.args != null) for (Object a : m.args) sb.append(fmt(a)).append(',');
                sb.append(")=").append(fmt(m.getResult()));
                Engine.trace(sb.toString());
            } catch (Throwable ignored) {}
        }
    }

    /** id режима с максимальной частотой при том же разрешении, что у текущего режима дисплея. */
    private static int modeFor(Object di, int want) throws Exception {
        Object[] modes = (Object[]) di.getClass().getField("supportedModes").get(di);
        int curId = di.getClass().getField("modeId").getInt(di);
        android.view.Display.Mode cur = null;
        for (Object o : modes) if (((android.view.Display.Mode) o).getModeId() == curId) cur = (android.view.Display.Mode) o;
        if (cur == null) return -1;
        android.view.Display.Mode best = cur;
        for (Object o : modes) {
            android.view.Display.Mode x = (android.view.Display.Mode) o;
            if (x.getPhysicalWidth() == cur.getPhysicalWidth() && x.getPhysicalHeight() == cur.getPhysicalHeight() && Math.abs(x.getRefreshRate() - want) < Math.abs(best.getRefreshRate() - want)) best = x;
        }
        return best.getModeId();
    }

    private void hookPolicy(ClassLoader cl) {
        Class<?> pol = XposedHelpers.findClassIfExists(POLICY, cl);

        // Источник истины для всей политики ColorOS: текущий выбранный режим.
        hook(pol, "getCurrentSettingMode", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam m) {
                ctxFrom(m.thisObject);
                Engine.policy = m.thisObject;
                int i = Engine.idx;
                if (i >= 0 && m.getResult() instanceof Integer) m.setResult(i);
            }
        }, "cur");

        // Потолок «максимум по умолчанию» для приложений вне списка ColorOS: пропускаем запрошенный id для разрешённых пакетов.
        hook(pol, "adjustRefreshForDefaultMax", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam m) {
                try {
                    // второй аргумент — причина ограничения ("limit winOverride" и т.п.), а не пакет; пакет берём с переднего плана
                    if (m.args.length >= 1 && m.args[0] instanceof Integer && Engine.allow(Engine.fgPkg()))
                        m.setResult(m.args[0]);
                } catch (Throwable ignored) {}
            }
        }, "dmax");

        // Приложение само просит конкретный режим экрана (напр. игра просит 120): для выбранных пакетов подменяем на самый частый режим того же разрешения.
        hook(pol, "getWindowPreferredModeId", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam m) {
                try {
                    if (!Engine.allow(Engine.fgPkg()) || m.args.length < 2 || !(m.getResult() instanceof Integer)) return;
                    if (((Integer) m.getResult()) <= 0) return;      // приложение режим не просило — не трогаем
                    int best = modeFor(m.args[1], Engine.modeHz());
                    if (best > 0) m.setResult(best);
                } catch (Throwable ignored) {}
            }
        }, "wpm");

        String[] tr = {"getWindowPreferredModeId", "getPreferredModeId", "getPreferredModeIdInternal", "getPreferredMaxRefreshRate",
                "getPreferredMinRefreshRate", "getPkgRefreshRateId", "requestGameRefreshRate", "applyPreferredMode", "setVendorPreferredRefreshRate",
                "adjustRefreshRateId", "getFinalDisplayRefreshRateId", "overrideWindowRefreshRate", "requestRefreshRate", "setDynamicFrameRate",
                "setPreferredDisplayMode", "adjustRefreshForDefaultMax"};
        for (String n : tr) hookQuiet(pol, n, new Trace(n));
        hookQuiet(XposedHelpers.findClassIfExists("com.android.server.wm.OplusRefreshRateCore", cl), "getFinalDisplayModeIdLocked", new Trace("coreFinalModeId"));
        hookQuiet(XposedHelpers.findClassIfExists("com.android.server.wm.OplusRefreshRateCore", cl), "updateVoteLocked", new Trace("coreVote"));

        // Для высоких частот не даём политике опустить выбор ниже заданного (кроме камеры).
        hook(XposedHelpers.findClassIfExists(POLICY + "$PickRefreshRateData", cl), "getPickPreferredId", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam m) {
                int i = Engine.idx;
                if (i < 0 || i > Cfg.IDX_185 || !(m.getResult() instanceof Integer)) return;
                try {
                    Object outer = XposedHelpers.getObjectField(m.thisObject, "this$0");
                    if (Boolean.TRUE.equals(XposedHelpers.callMethod(outer, "isCameraOpening"))) return;
                } catch (Throwable ignored) {}
                if ((Integer) m.getResult() > i) m.setResult(i);   // больший индекс = меньшая частота
            }
        }, "pick");

        // Снимает ограничение "OP MAX только для приложений из белого списка ColorOS".
        hook(XposedHelpers.findClassIfExists("com.oplus.vrr.OPlusExternalRefreshRateManager", cl), "checkStatusByList", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam m) {
                if (Engine.idx >= 0 && m.getResult() instanceof Boolean) m.setResult(Boolean.TRUE);
            }
        }, "list");
    }

    private void hookForeground(ClassLoader cl) {
        final XC_MethodHook resumed = new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam m) {
                try {
                    ctxFrom(m.thisObject);
                    Object r = (m.args != null && m.args.length > 0) ? m.args[0] : null;
                    if (r == null) return;
                    Object pk = XposedHelpers.getObjectField(r, "packageName");
                    if (pk instanceof String) Engine.onForeground((String) pk);
                } catch (Throwable ignored) {}
            }
        };
        Class<?> atms = XposedHelpers.findClassIfExists("com.android.server.wm.ActivityTaskManagerService", cl);
        hook(atms, "setResumedActivityUncheckLocked", resumed, "fg1");
        hook(atms, "setLastResumedActivityUncheckLocked", resumed, "fg2");
        hook(atms, "systemReady", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam m) { ctxFrom(m.thisObject); }
        }, "rdy");

        hook(XposedHelpers.findClassIfExists("com.android.server.wm.ActivityRecord", cl), "setState", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam m) {
                try {
                    if (m.args == null || m.args.length == 0 || !"RESUMED".equals(String.valueOf(m.args[0]))) return;
                    Object pk = XposedHelpers.getObjectField(m.thisObject, "packageName");
                    if (pk instanceof String) Engine.onForeground((String) pk);
                } catch (Throwable ignored) {}
            }
        }, "fg3");
    }
}
