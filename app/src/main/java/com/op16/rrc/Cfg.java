package com.op16.rrc;

/** Общие ключи. Конфиг лежит в Settings.Secure: туда пишет приложение, оттуда читает модуль в system_server. */
final class Cfg {
    static final String K_MODE = "op16rrc_mode";     // stock | f185 | app200
    static final String K_APPS = "op16rrc_apps";     // pkg1,pkg2
    static final String K_SEQ = "op16rrc_seq";       // меняется при каждом применении
    static final String K_STATUS = "op16rrc_status"; // ответ модуля: seq|mode|fg|idx|ddic|note|hooks|ts
    static final String K_SNAP = "op16rrc_snap";     // снимок исходных настроек для отката
    static final String K_D8 = "op16rrc_d8orig";     // исходное значение регистра D8 (пока включён DDIC 200)

    static final String K_OPT = "op16rrc_opt";       // 1 = чистить фон при входе в выбранное приложение
    static final String K_KEEP = "op16rrc_keep";     // исключения: пакеты, которые не закрываем
    static final String K_BRI = "op16rrc_bri";       // 1 = в выбранных приложениях отключать автояркость
    static final String K_BRISAVE = "op16rrc_brisave"; // прежний режим яркости, пока автояркость заблокирована
    static final String K_HZ = "op16rrc_hz";         // целевая частота в выбранных приложениях, 30..200

    /** Реальные режимы панели: 30 Гц и промежуточные значения невозможны — берётся ближайший (при равенстве — больший). */
    static final int[] MODES = {60, 90, 120, 165, 185, 200};
    static int eff(int hz) {
        int best = 60, bd = 9999;
        for (int m : MODES) { int d = Math.abs(m - hz); if (d <= bd) { bd = d; best = m; } }
        return hz <= 60 ? 60 : best;
    }

    static final String STOCK = "stock", F185 = "f185", APP200 = "app200";

    // индексы режимов ColorOS (из OP16HzUnlock: hzToRateIndexFallback)
    static final int IDX_120 = 10, IDX_185 = 5;

    // системные настройки ColorOS, которые использует политика
    static final String S_CHOICE = "choice_mode_rate";                      // Secure
    static final String S_CUSTOM = "oplus_customize_screen_refresh_rate";   // Secure
    static final String S_PEAK = "peak_refresh_rate";                       // System
    static final String S_MIN = "min_refresh_rate";                         // System

    private Cfg() {}
}
