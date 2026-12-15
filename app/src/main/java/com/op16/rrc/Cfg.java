package com.op16.rrc;

/** Общие ключи. Конфиг лежит в Settings.Secure: туда пишет приложение, оттуда читает модуль в system_server. */
final class Cfg {
    static final String K_MODE = "op16rrc_mode";     // stock | f185 | app200
    static final String K_APPS = "op16rrc_apps";     // pkg1,pkg2
    static final String K_SEQ = "op16rrc_seq";       // меняется при каждом применении
    static final String K_STATUS = "op16rrc_status"; // ответ модуля: seq|mode|fg|idx|ddic|note|hooks|ts
    static final String K_SNAP = "op16rrc_snap";     // снимок исходных настроек для отката
    static final String K_D8 = "op16rrc_d8orig";     // исходное значение регистра D8 (пока включён DDIC 200)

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
