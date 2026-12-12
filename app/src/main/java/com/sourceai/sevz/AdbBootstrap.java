package com.sourceai.sevz;

import java.util.*;

/**
 * 0.1.27 Part 7 / Part 8: one-time ADB bootstrap for WRITE_SECURE_SETTINGS (a development-level
 * permission Android only grants over ADB or root, never through a dialog). Sevz shows these exact
 * lines, checks the permission at startup and in Settings, and reads the live system values back
 * after every toggle instead of assuming a write worked.
 */
final class AdbBootstrap {
    private AdbBootstrap() {}
    static final String PKG = "com.sourceai.sevz";
    static final String PERMISSION = "android.permission.WRITE_SECURE_SETTINGS";
    static final String HANDS = PKG + "/" + PKG + ".HandsService";

    /** Run once from a computer (USB debugging) or from Termux with wireless debugging paired to the tablet. */
    static List<String> commands() {
        return Arrays.asList(
                "adb shell pm grant " + PKG + " " + PERMISSION,
                "adb shell dumpsys deviceidle whitelist +" + PKG,
                "adb shell cmd appops set " + PKG + " RUN_ANY_IN_BACKGROUND allow",
                "adb shell dumpsys package " + PKG + " | grep WRITE_SECURE_SETTINGS");
    }
    /** All lines as one copy-paste block. */
    static String block() { StringBuilder b = new StringBuilder(); for (String c : commands()) b.append(c).append('\n'); return b.toString().trim(); }

    /** enabled_accessibility_services value after adding (or removing) Sevz hands, keeping every other service. */
    static String withHands(String current, boolean on) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        if (current != null) for (String s : current.split(":")) if (!s.trim().isEmpty()) set.add(s.trim());
        if (on) set.add(HANDS); else set.remove(HANDS);
        return String.join(":", set);
    }
    static boolean handsOn(String current) { if (current == null) return false; for (String s : current.split(":")) if (s.trim().equals(HANDS)) return true; return false; }

    /** Plain readback line for the screen and for speech. */
    static String readback(boolean granted, String accessibility, boolean doze, String stayOn) {
        return (granted ? "Secure settings access: granted." : "Secure settings access: not granted yet - run the one-time ADB lines.")
                + " Sevz hands: " + (handsOn(accessibility) ? "on" : "off") + "."
                + " Battery optimisation: " + (doze ? "Sevz is exempt" : "Sevz is optimised (may be paused)") + "."
                + " Stay awake while charging: " + ("0".equals(stayOn) || stayOn == null || stayOn.isEmpty() ? "off" : "on") + ".";
    }
}
