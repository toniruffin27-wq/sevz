package com.sourceai.sevz;

import android.graphics.Color;

/** v0.1.21 colour bridge: gold #D4AF37 / #F3D27A / #B8902E / #9A741E, cream #FFFDF8 / #F3E2B3, warm obsidian field #151112 (0.1.29: the old navy field is retired, zero blue), charcoal #1C1C20 shared with Great Source AI and SourceBots.
 *  Colour palettes. LIGHT (white-and-gold) is the default; NIGHT is the original dark starry black-and-gold. */
public final class Theme {
    public final boolean night;
    // backdrop
    public final int baseTop, baseBottom, hazeA, hazeB, starA, starB, lineRgb;
    public final float geoAlpha, motifAlpha, lockAlpha;
    // chrome
    public final int headerBg, inputBarBg, fieldBg, fieldStroke, fieldText, hint, icon, divider, statusBar;
    public final boolean lightStatusIcons;
    // bubbles
    public final int asstA, asstB, asstStroke, asstText;
    public final int userA, userB, userStroke, userText;
    public final float userStrokeDp;
    public final int sysBg, sysStroke, sysText;
    public final int meta; // badges/links under bubbles
    // dialogs
    public final int dialogBg, dialogText, dialogAccent;
    // logo gradient
    public final int[] logo;
    // chart
    public final int chartPanel, chartAxis, chartText;
    public final int[] chartSeries;
    // v0.1.4: text over the animated sky (light = bright day sky with a sun, so dark text; night = moon and stars, light text)
    public final int captionText, heardText, noticeText, captionShadow;
    // v0.1.4: Settings / Library pages (rounded cards on the sky)
    public final int pageText, pageSub, cardBg, cardStroke, cardDivider, accent, accentText, navBg, navSel, chipBg, dangerText;

    private Theme(boolean night) {
        this.night = night;
        if (!night) {
            // r11b "room" palette: the former white/cream chrome now uses the r11_room.webp
            // warm obsidian tones (0.1.29; navy retired) so bars and fields read as part of the room.
            baseTop = c("#D6B874"); baseBottom = c("#AE5B35");   // 0.1.32 v7 zero-blue matte gold -> dark matte peach   // 0.1.31 classic pastel baby blue top -> richer peach bottom   // v0.1.27: GSAI lock-screen sky ends in soft light peach   // v0.1.25: pearl-white into blush rose-pink, no gold wash, no blue
            hazeA = Color.argb(40, 223, 197, 245); hazeB = Color.argb(30, 249, 213, 229);
            starA = Color.rgb(247, 236, 250); starB = Color.rgb(223, 197, 245);
            lineRgb = 0xD4AF37; geoAlpha = 0.07f; motifAlpha = 0.09f; lockAlpha = 0.25f;
            headerBg = c("#D9050810"); inputBarBg = c("#D9050810"); fieldBg = c("#CC151112"); fieldStroke = c("#D4AF37");
            fieldText = c("#F3E2B3"); hint = c("#B8A67E"); icon = c("#D4AF37"); divider = 0xD4AF37; statusBar = c("#1C1C20");
            lightStatusIcons = false;
            asstA = c("#E6C46A"); asstB = c("#CFA845"); asstStroke = c("#D4AF37"); asstText = c("#2A1A04");   // gold bubble kept, plasma stroke
            userA = c("#E61E1816"); userB = c("#E6151112"); userStroke = c("#D4AF37"); userText = c("#F3E2B3");
            userStrokeDp = 1.5f;
            sysBg = c("#E61C0C12"); sysStroke = c("#C0503A"); sysText = c("#FF9F8F");
            meta = c("#D9C48A");
            dialogBg = c("#F0151112"); dialogText = c("#F4E4C1"); dialogAccent = c("#D4AF37");
            logo = new int[]{c("#FFF8EC"), c("#FAEBC8"), c("#D4AF37"), c("#9A741E")};
            chartPanel = c("#CC151112"); chartAxis = c("#D9C48A"); chartText = c("#F4E4C1");
            chartSeries = new int[]{c("#D4AF37"), c("#F4E4C1"), c("#F3D27A"), c("#B8902E"), c("#F5C6AA"), c("#F0A8C8")};
            captionText = c("#2A1A04"); heardText = c("#6B4300"); noticeText = c("#8E1F12"); captionShadow = c("#CCFFFFFF");
            pageText = c("#2A1A04"); pageSub = c("#4A3A22"); cardBg = c("#E6FFFDF8"); cardStroke = c("#D4AF37"); cardDivider = c("#33A8842A");
            accent = c("#5C4108"); accentText = Color.WHITE; navBg = c("#F2FFFDF8"); navSel = c("#FFF3E2B3"); chipBg = c("#FFFBF0D4"); dangerText = c("#B3261E");
        } else {
            baseTop = c("#D6B874"); baseBottom = c("#AE5B35");   // 0.1.32 v7 zero-blue matte gold -> dark matte peach   // 0.1.31 classic pastel in night mode too (no dark blue)   // v0.1.25: pure black night, no purple, no blue, no tan wash
            hazeA = Color.argb(0, 0, 0, 0); hazeB = Color.argb(0, 0, 0, 0);
            starA = Color.WHITE; starB = Color.rgb(255, 238, 190);
            lineRgb = 0xD4AF37; geoAlpha = 0.07f; motifAlpha = 0.09f; lockAlpha = 0.25f;
            headerBg = Color.argb(170, 0, 0, 0); inputBarBg = Color.argb(190, 0, 0, 0); fieldBg = c("#CC151112"); fieldStroke = c("#D4AF37");
            fieldText = Color.WHITE; hint = c("#B0B0B0"); icon = c("#D4AF37"); divider = 0xD4AF37; statusBar = c("#1C1C20");
            lightStatusIcons = true;
            asstA = c("#7A5A12"); asstB = c("#94701E"); asstStroke = c("#D4AF37"); asstText = Color.WHITE;  // 6.4 / 4.6 : 1
            userA = c("#CC151112"); userB = c("#CC151112"); userStroke = c("#D4AF37"); userText = Color.WHITE;
            userStrokeDp = 1f;
            sysBg = c("#CC000000"); sysStroke = c("#FF6B6B"); sysText = c("#FF8A8A");
            meta = c("#D9C48A");
            dialogBg = c("#F01C1C20"); dialogText = Color.WHITE; dialogAccent = c("#D4AF37");
            logo = new int[]{c("#FFF8EC"), c("#FAEBC8"), c("#D4AF37"), c("#9A741E")};
            chartPanel = c("#CC151112"); chartAxis = c("#D9C48A"); chartText = Color.WHITE;
            chartSeries = new int[]{c("#D4AF37"), c("#FFFFFF"), c("#F3D27A"), c("#B8902E"), c("#F5C6AA"), c("#F0A8C8")};
            captionText = c("#F4E4C1"); heardText = c("#F3D27A"); noticeText = c("#FF9F8F"); captionShadow = c("#CC000000");
            pageText = c("#F3E2B3"); pageSub = c("#D9C48A"); cardBg = c("#99000000"); cardStroke = c("#D4AF37"); cardDivider = c("#22FFFFFF");
            accent = c("#D4AF37"); accentText = c("#1A1204"); navBg = c("#E6161618"); navSel = c("#33D4AF37"); chipBg = c("#CC151112"); dangerText = c("#FF8A80");
        }
    }

    private static int c(String h) { return Color.parseColor(h); }

    private static Theme light, dark;
    public static Theme get(boolean night) {
        if (night) { if (dark == null) dark = new Theme(true); return dark; }
        if (light == null) light = new Theme(false);
        return light;
    }
}
