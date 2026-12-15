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
                    if (m.args.length >= 2 && m.args[0] instanceof Integer && m.args[1] instanceof String && Engine.allow((String) m.args[1]))
                        m.setResult(m.args[0]);
                } catch (Throwable ignored) {}
            }
        }, "dmax");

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
