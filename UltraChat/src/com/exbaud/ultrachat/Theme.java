package com.exbaud.ultrachat;

public class Theme {
    public static final int THEME_DARK = 0;
    public static final int THEME_LIGHT = 1;
    public static final int THEME_MATRIX = 2;
    public static final int THEME_BLUE = 3;
    public static final int COUNT = 4;

    public int bg;
    public int topBarBg;
    public int topBarFg;
    public int bottomBarBg;
    public int bottomBarFg;
    public int barBorder;
    public int userBubbleBg;
    public int userBubbleFg;
    public int aiBubbleBg;
    public int aiBubbleFg;
    public int aiBubbleBorder;
    public int errBubbleBg;
    public int errBubbleFg;
    public int accent;
    public int statusOk;
    public int statusWait;
    public int statusErr;
    public int muted;

    private static final Theme[] THEMES = new Theme[COUNT];

    static {
        // 0: Sombre
        Theme t0 = new Theme();
        t0.bg = 0x12151C;
        t0.topBarBg = 0x1B202B;
        t0.topBarFg = 0xF3F6FA;
        t0.bottomBarBg = 0x1B202B;
        t0.bottomBarFg = 0xE5EAF2;
        t0.barBorder = 0x2C3446;
        t0.userBubbleBg = 0x2563EB;
        t0.userBubbleFg = 0xFFFFFF;
        t0.aiBubbleBg = 0x222836;
        t0.aiBubbleFg = 0xE5EAF2;
        t0.aiBubbleBorder = 0x333C50;
        t0.errBubbleBg = 0x4A1D24;
        t0.errBubbleFg = 0xFFD6DC;
        t0.accent = 0x3B82F6;
        t0.statusOk = 0x22C55E;
        t0.statusWait = 0xF59E0B;
        t0.statusErr = 0xEF4444;
        t0.muted = 0x8B95A7;
        THEMES[THEME_DARK] = t0;

        // 1: Clair
        Theme t1 = new Theme();
        t1.bg = 0xF2F4F8;
        t1.topBarBg = 0xFFFFFF;
        t1.topBarFg = 0x111827;
        t1.bottomBarBg = 0xFFFFFF;
        t1.bottomBarFg = 0x1F2937;
        t1.barBorder = 0xD1D5DB;
        t1.userBubbleBg = 0x1D4ED8;
        t1.userBubbleFg = 0xFFFFFF;
        t1.aiBubbleBg = 0xE5E7EB;
        t1.aiBubbleFg = 0x111827;
        t1.aiBubbleBorder = 0xD1D5DB;
        t1.errBubbleBg = 0xFEE2E2;
        t1.errBubbleFg = 0x991B1B;
        t1.accent = 0x2563EB;
        t1.statusOk = 0x16A34A;
        t1.statusWait = 0xD97706;
        t1.statusErr = 0xDC2626;
        t1.muted = 0x6B7280;
        THEMES[THEME_LIGHT] = t1;

        // 2: Matrix
        Theme t2 = new Theme();
        t2.bg = 0x030804;
        t2.topBarBg = 0x08140B;
        t2.topBarFg = 0x4ADE80;
        t2.bottomBarBg = 0x08140B;
        t2.bottomBarFg = 0x4ADE80;
        t2.barBorder = 0x14532D;
        t2.userBubbleBg = 0x166534;
        t2.userBubbleFg = 0xECFDF5;
        t2.aiBubbleBg = 0x0A1A0E;
        t2.aiBubbleFg = 0x4ADE80;
        t2.aiBubbleBorder = 0x166534;
        t2.errBubbleBg = 0x3F0D12;
        t2.errBubbleFg = 0xFCA5A5;
        t2.accent = 0x22C55E;
        t2.statusOk = 0x22C55E;
        t2.statusWait = 0xA3E635;
        t2.statusErr = 0xF87171;
        t2.muted = 0x2E8B57;
        THEMES[THEME_MATRIX] = t2;

        // 3: Bleu
        Theme t3 = new Theme();
        t3.bg = 0x0B192C;
        t3.topBarBg = 0x102542;
        t3.topBarFg = 0xE0F2FE;
        t3.bottomBarBg = 0x102542;
        t3.bottomBarFg = 0xBAE6FD;
        t3.barBorder = 0x1E3A5F;
        t3.userBubbleBg = 0x0284C7;
        t3.userBubbleFg = 0xFFFFFF;
        t3.aiBubbleBg = 0x163254;
        t3.aiBubbleFg = 0xE0F2FE;
        t3.aiBubbleBorder = 0x244B7A;
        t3.errBubbleBg = 0x4C1D24;
        t3.errBubbleFg = 0xFECDD3;
        t3.accent = 0x38BDF8;
        t3.statusOk = 0x34D399;
        t3.statusWait = 0xFBBF24;
        t3.statusErr = 0xFB7185;
        t3.muted = 0x7DD3FC;
        THEMES[THEME_BLUE] = t3;
    }

    public static Theme get(int index) {
        if (index < 0 || index >= COUNT) {
            return THEMES[THEME_DARK];
        }
        return THEMES[index];
    }

    public static String getName(int index, boolean en) {
        switch (index) {
            case THEME_LIGHT:
                return en ? "Light" : "Clair";
            case THEME_MATRIX:
                return "Matrix";
            case THEME_BLUE:
                return en ? "Blue" : "Bleu";
            default:
                return en ? "Dark" : "Sombre";
        }
    }
}
