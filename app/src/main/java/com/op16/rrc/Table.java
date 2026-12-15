package com.op16.rrc;

import android.content.Context;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Per-app таблица ColorOS /my_product/etc/refresh_rate_config.xml: rateId="авто-90-60-120-макс".
 * Коды: 1=90, 2=60, 3=120, 7=165, 8=185 Гц. Запись 8-8-8-8-8 даёт максимум при любой настройке (как у AnTuTu).
 * Оригинал не меняется: патч подмонтируется поверх через bind mount (root), на следующих загрузках — модулем KSU.
 */
final class Table {
    static final String DIR = "/data/adb/rrc", TARGET = "/my_product/etc/refresh_rate_config.xml";
    static final String MARK = "<!-- rrc-patched -->";
    private static final Pattern ITEM = Pattern.compile("<item\\b[^>]*?package=\"([^\"]+)\"[^>]*?rateId=\"([0-9-]+)\"");
    private static final Pattern DEF = Pattern.compile("defaultRateId=\"([0-9-]+)\"");

    static boolean sum(String cmd) { return Ctl.suM(cmd); }

    private static String same(int n, String v) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) { if (i > 0) b.append('-'); b.append(v); }
        return b.toString();
    }

    private static final Pattern TAG = Pattern.compile("<item\\b[^>]*>");
    private static final Pattern PKG = Pattern.compile("\\bpackage=\"([^\"]+)\"");
    private static final Pattern RID = Pattern.compile("\\brateId=\"([0-9-]+)\"");

    private static String code(int e) { return e == 60 ? "2" : e == 90 ? "1" : e == 120 ? "3" : e == 165 ? "7" : "8"; }

    private static String conv(String rid, String pkg, boolean f185, Set<String> sel, Set<String> seen, String code) {
        String[] p = rid.split("-");
        StringBuilder b = new StringBuilder();
        if (!f185 && sel.contains(pkg)) { seen.add(pkg); return same(Math.max(p.length, 5), code); }
        for (int i = 0; i < p.length; i++) {
            if (i > 0) b.append('-');
            String v = p[i];
            if (f185) b.append(v.equals("3") || v.equals("7") ? "8" : v);
            else b.append(v.equals("7") || v.equals("8") ? "3" : v);   // не выбрано: потолок 120 Гц
        }
        return b.toString();
    }

    static String patch(String xml, String mode, Set<String> sel, int hz) {
        String code = code(Cfg.eff(hz));
        boolean f185 = Cfg.F185.equals(mode);
        Set<String> seen = new HashSet<>();
        Matcher d = DEF.matcher(xml);
        StringBuffer s1 = new StringBuffer();
        while (d.find()) d.appendReplacement(s1, Matcher.quoteReplacement(d.group().replaceFirst("[0-9-]+\"$", (f185 ? "8-1-2-8" : "3-1-2-3") + "\"")));
        d.appendTail(s1);
        Matcher m = TAG.matcher(s1.toString());
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String tag = m.group();
            Matcher pk = PKG.matcher(tag), rd = RID.matcher(tag);
            if (pk.find() && rd.find()) {
                String nr = conv(rd.group(1), pk.group(1), f185, sel, seen, code);
                tag = tag.substring(0, rd.start(1)) + nr + tag.substring(rd.end(1));
            }
            m.appendReplacement(out, Matcher.quoteReplacement(tag));
        }
        m.appendTail(out);
        StringBuilder add = new StringBuilder("  " + MARK + "\n");
        if (!f185) for (String s : sel) if (!s.isEmpty() && !seen.contains(s)) add.append("  <item package=\"").append(s).append("\" rateId=\"" + same(5, code) + "\"/>\n");
        String r = out.toString();
        int i = r.lastIndexOf("</refresh_rate_config>");
        return i < 0 ? r : r.substring(0, i) + add + r.substring(i);
    }

    /** @return null если успешно, иначе текст ошибки */
    static String apply(Context c, String mode, Collection<String> apps) {
        if (Cfg.STOCK.equals(mode)) {
            sum("umount " + TARGET + " 2>/dev/null; rm -f " + DIR + "/new.xml");
            return null;
        }
        if (!sum("mkdir -p " + DIR + "; umount " + TARGET + " 2>/dev/null; [ -s " + DIR + "/orig.xml ] || cp " + TARGET + " " + DIR + "/orig.xml; [ -s " + DIR + "/orig.xml ]"))
            return "Нет root или не удалось сохранить оригинал таблицы.";
        String orig = Ctl.suOut("cat " + DIR + "/orig.xml", 10000);
        if (orig == null || !orig.contains("<refresh_rate_config")) return "Не удалось прочитать оригинал таблицы.";
        String x = patch(orig, mode, new HashSet<>(apps), Ctl.hz(c));
        try {
            File f = new File(c.getCacheDir(), "new.xml");
            try (FileOutputStream o = new FileOutputStream(f)) { o.write(x.getBytes("UTF-8")); }
            File mp = new File(c.getCacheDir(), "module.prop");
            try (FileOutputStream o = new FileOutputStream(mp)) {
                o.write("id=rrc_table\nname=RRC refresh table mount\nversion=1\nversionCode=1\nauthor=rrc\ndescription=Mounts patched refresh_rate_config.xml\n".getBytes("UTF-8"));
            }
            File sh = new File(c.getCacheDir(), "post-fs-data.sh");
            try (FileOutputStream o = new FileOutputStream(sh)) {
                o.write(("#!/system/bin/sh\n[ -s " + DIR + "/new.xml ] && mount --bind " + DIR + "/new.xml " + TARGET + "\n").getBytes("UTF-8"));
            }
            String cd = c.getCacheDir().getAbsolutePath();
            if (!sum("cp " + cd + "/new.xml " + DIR + "/new.xml && chmod 644 " + DIR + "/new.xml && chcon u:object_r:system_file:s0 " + DIR + "/new.xml"
                    + " && mkdir -p /data/adb/modules/rrc_table && cp " + cd + "/module.prop /data/adb/modules/rrc_table/module.prop"
                    + " && cp " + cd + "/post-fs-data.sh /data/adb/modules/rrc_table/post-fs-data.sh && chmod 755 /data/adb/modules/rrc_table/post-fs-data.sh"
                    + " && mount --bind " + DIR + "/new.xml " + TARGET))
                return "Не удалось подмонтировать таблицу (mount).";
        } catch (Exception e) { return "Таблица: " + e; }
        return null;
    }

    private Table() {}
}
