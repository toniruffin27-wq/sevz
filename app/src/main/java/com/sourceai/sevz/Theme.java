package com.sourceai.sevz;

import android.graphics.Color;

/** Colour palettes. LIGHT (white-and-gold) is the default; NIGHT is the original dark starry black-and-gold. */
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
            // dark navy / blue-black tones so bars and fields read as part of the room.
            baseTop = c("#0A1220"); baseBottom = c("#030508");
            hazeA = Color.argb(40, 40, 70, 120); hazeB = Color.argb(30, 20, 40, 90);
            starA = Color.rgb(197, 198, 214); starB = Color.rgb(226, 194, 122);
            lineRgb = 0xD4AF37; geoAlpha = 0.07f; motifAlpha = 0.09f; lockAlpha = 0.25f;
            headerBg = c("#D9050810"); inputBarBg = c("#D9050810"); fieldBg = c("#E60A1220"); fieldStroke = c("#B8F0FF");
            fieldText = c("#F4E4C1"); hint = c("#B8A67E"); icon = c("#B8F0FF"); divider = 0xB8F0FF; statusBar = c("#040608");
            lightStatusIcons = false;
            asstA = c("#E6C46A"); asstB = c("#CFA845"); asstStroke = c("#B8F0FF"); asstText = c("#2A1A04");   // gold bubble kept, plasma stroke
            userA = c("#E60D1628"); userB = c("#E6091020"); userStroke = c("#B8F0FF"); userText = c("#F4E4C1");
            userStrokeDp = 1.5f;
            sysBg = c("#E61C0C12"); sysStroke = c("#C0503A"); sysText = c("#FF9F8F");
            meta = c("#D9C48A");
            dialogBg = c("#F00A1220"); dialogText = c("#F4E4C1"); dialogAccent = c("#D4AF37");
            logo = new int[]{c("#FFF8EC"), c("#FAEBC8"), c("#D4AF37"), c("#9A741E")};
            chartPanel = c("#CC0A1220"); chartAxis = c("#D9C48A"); chartText = c("#F4E4C1");
            chartSeries = new int[]{c("#D4AF37"), c("#F4E4C1"), c("#F3D27A"), c("#B8902E"), c("#9FB7FF"), c("#E8A0FF")};
            captionText = c("#16203A"); heardText = c("#6B4300"); noticeText = c("#8E1F12"); captionShadow = c("#CCFFFFFF");
            pageText = c("#16203A"); pageSub = c("#4E5870"); cardBg = c("#F2FFFDF8"); cardStroke = c("#E2C26A"); cardDivider = c("#22000000");
            accent = c("#8A5E00"); accentText = Color.WHITE; navBg = c("#E6FFFFFF"); navSel = c("#FFF3D9A0"); chipBg = c("#FFF6E7C1"); dangerText = c("#B3261E");
        } else {
            baseTop = c("#0B1A40"); baseBottom = c("#010208");   // v4.5: deep navy-to-black night sky
            hazeA = Color.argb(70, 90, 30, 140); hazeB = Color.argb(60, 20, 50, 140);
            starA = Color.WHITE; starB = Color.rgb(200, 215, 255);
            lineRgb = 0xD4AF37; geoAlpha = 0.07f; motifAlpha = 0.09f; lockAlpha = 0.25f;
            headerBg = Color.argb(170, 0, 0, 0); inputBarBg = Color.argb(190, 0, 0, 0); fieldBg = c("#CC0A0F24"); fieldStroke = c("#B8F0FF");
            fieldText = Color.WHITE; hint = c("#B0B0B0"); icon = c("#B8F0FF"); divider = 0xB8F0FF; statusBar = c("#040608");
            lightStatusIcons = true;
            asstA = c("#7A5A12"); asstB = c("#94701E"); asstStroke = c("#B8F0FF"); asstText = Color.WHITE;  // 6.4 / 4.6 : 1
            userA = c("#CC0A0F24"); userB = c("#CC0A0F24"); userStroke = c("#B8F0FF"); userText = Color.WHITE;
            userStrokeDp = 1f;
            sysBg = c("#CC000000"); sysStroke = c("#FF6B6B"); sysText = c("#FF8A8A");
            meta = c("#D9C48A");
            dialogBg = c("#F00B0B16"); dialogText = Color.WHITE; dialogAccent = c("#D4AF37");
            logo = new int[]{c("#FFF8EC"), c("#FAEBC8"), c("#D4AF37"), c("#9A741E")};
            chartPanel = c("#CC0A0F24"); chartAxis = c("#D9C48A"); chartText = Color.WHITE;
            chartSeries = new int[]{c("#D4AF37"), c("#FFFFFF"), c("#F3D27A"), c("#B8902E"), c("#9FB7FF"), c("#E8A0FF")};
            captionText = c("#F4E4C1"); heardText = c("#F3D27A"); noticeText = c("#FF9F8F"); captionShadow = c("#CC000000");
            pageText = c("#F4F1E8"); pageSub = c("#B7C0D8"); cardBg = c("#D90C1430"); cardStroke = c("#4A5C96"); cardDivider = c("#22FFFFFF");
            accent = c("#D4AF37"); accentText = c("#1A1204"); navBg = c("#CC0A1024"); navSel = c("#FF27345E"); chipBg = c("#FF1B2546"); dangerText = c("#FF8A80");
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
