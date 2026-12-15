package com.op16.rrc;

import de.robv.android.xposed.XposedBridge;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Locale;

/**
 * Разгон панели до 200 Гц через регистр D8 (страница 0x22). Последовательность и защитные проверки
 * взяты из OP16HzUnlock 2.0: только панель с ID "5c 04 00", только при включённой панели
 * (reg 0x0A == 0x9c), только если D8 содержит известное значение; страница 0 восстанавливается всегда.
 * НЕ трогает температуру, частоты CPU/GPU, напряжения.
 */
final class Ddic {
    static final String REG = "/sys/kernel/oplus_display/write_panel_reg";
    static final String ID = "/sys/kernel/oplus_display/panel_id";
    static final String HZ200 = "00 dd 00 10 24";
    static final String STOCK = "5a a5 4f 10 24 1a 15"; // штатное значение, снятое с панели пользователя (OP16)
    static volatile String orig;   // исходные 7 байт D8, пока 200 включён
    static volatile String err = "";
    private static Boolean sup;

    static String rd(String p) throws Exception {
        try (FileInputStream in = new FileInputStream(p)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[512]; int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            return o.toString("UTF-8");
        }
    }

    static void wr(String p, String s) throws Exception {
        try (FileOutputStream o = new FileOutputStream(p)) { o.write(s.getBytes("UTF-8")); }
    }

    static String norm(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replace("0x", " ").replaceAll("[^0-9a-f]+", " ").trim();
    }

    static String readD8() throws Exception {
        wr(REG, "r d8 7\n");
        return norm(rd(REG));
    }

    static boolean supported() {
        if (sup == null) {
            try {
                String id = norm(rd(ID));
                sup = id.startsWith("5c 04 00");
                if (!sup) err = "ID панели '" + id + "' не 5c 04 00: 200 Гц на этой панели не поддерживается";
            } catch (Throwable t) {
                sup = false;
                err = "panel_id недоступен: " + t;
            }
        }
        return sup;
    }

    private static String first7(String s) {
        String[] t = s.split(" ");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 7 && i < t.length; i++) { if (i > 0) b.append(' '); b.append(t[i]); }
        return b.toString();
    }

    /** @return 1 = 200 Гц включён, 0 = штатно, -1 = панель не поддерживается, -2 = ошибка/отказ (регистры не тронуты или откатены) */
    static synchronized int set(boolean on) {
        if (!on && orig == null) return 0;       // мы ничего не включали
        if (!supported()) return -1;
        try {
            wr(REG, "r 0a 1\n");
            if (!norm(rd(REG)).startsWith("9c")) { err = "панель выключена/не готова"; return -2; }
            try {
                wr(REG, "ff 5a a5 22\n");
                String cur = readD8();
                String h3 = cur.length() >= 8 ? cur.substring(0, 8) : cur;
                boolean known = cur.endsWith("10 24 1a 15") && (h3.equals("5a a5 4f") || h3.equals("00 ee 00")
                        || h3.equals("00 dd 00") || h3.equals("00 dc 00") || h3.equals("00 de 00"));
                if (!known) { err = "неожиданное значение D8='" + cur + "' — запись отменена"; return -2; }
                boolean is200 = cur.startsWith(HZ200);
                if (on) {
                    if (is200) { if (orig == null) orig = STOCK; return 1; }
                    orig = first7(cur);
                    wr(REG, "d8 " + HZ200 + " 1a 15\n");
                    if (readD8().startsWith(HZ200)) return 1;
                    wr(REG, "d8 " + orig + "\n");   // не подтвердилось — откат
                    orig = null; err = "D8 не принял значение 200 Гц (откат выполнен)";
                    return -2;
                } else {
                    if (is200) {
                        String t = (orig != null && !orig.startsWith("00 dd")) ? orig : STOCK;
                        wr(REG, "d8 " + t + "\n");
                        if (readD8().startsWith(HZ200)) { err = "не удалось вернуть D8 в штатное значение"; return -2; }
                    }
                    orig = null;
                    return 0;
                }
            } finally {
                try { wr(REG, "ff 5a a5 00\n"); } catch (Throwable t) { XposedBridge.log("[RRC] CRITICAL: page 0 not restored: " + t); }
            }
        } catch (Throwable t) {
            err = "DDIC: " + t;
            return -2;
        }
    }

    private Ddic() {}
}
