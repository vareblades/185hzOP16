package de.robv.android.xposed;
public abstract class XC_MethodHook {
    public XC_MethodHook() {}
    protected void beforeHookedMethod(MethodHookParam param) throws Throwable {}
    protected void afterHookedMethod(MethodHookParam param) throws Throwable {}
    public static abstract class MethodHookParam {
        public java.lang.reflect.Member method; public Object thisObject; public Object[] args;
        public abstract Object getResult();
        public abstract void setResult(Object result);
    }
    public class Unhook {}
}
