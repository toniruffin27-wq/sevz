package com.sourceai.sevz;

import java.util.*;

/**
 * 0.1.27 Part 7 / Part 8 one-time ADB bootstrap; 0.1.29 consolidated one-shot block for ALL THREE suite apps
 * (Sevz, Great Source AI = com.unfiltered.chat, SourceBots = com.sourcebots.app). WRITE_SECURE_SETTINGS is a
 * development-level permission Android only grants over ADB or root, never through a dialog. Sevz checks it
 * live before EVERY secure/global settings write ({@link SecureSettingsGate}) and reads values back after.
 */
final class AdbBootstrap {
    private AdbBootstrap() {}
    static final String PKG = "com.sourceai.sevz", GSAI = "com.unfiltered.chat", SOURCEBOTS = "com.sourcebots.app";
    static final String[] SUITE = {PKG, GSAI, SOURCEBOTS};
    static final String PERMISSION = "android.permission.WRITE_SECURE_SETTINGS";
    static final String HANDS = PKG + "/" + PKG + ".HandsService";

    /** The one-shot block (8 lines). Run once from a computer (USB debugging) or Termux (Wireless debugging paired). */
    static List<String> commands() {
        List<String> c = new ArrayList<>();
        c.add("adb shell pm grant " + PKG + " " + PERMISSION);
        for (String p : SUITE) c.add("adb shell dumpsys deviceidle whitelist +" + p);
        for (String p : SUITE) c.add("adb shell cmd appops set " + p + " RUN_ANY_IN_BACKGROUND allow");
        c.add("adb shell dumpsys package " + PKG + " | grep WRITE_SECURE_SETTINGS");
        return Collections.unmodifiableList(c);
    }
    /** Short labels for the per-line Copy buttons. */
    static String label(String cmd) {
        if (cmd.contains("pm grant")) return "Grant Sevz secure settings";
        if (cmd.contains("deviceidle")) return "Never pause " + name(cmd);
        if (cmd.contains("appops")) return "Let " + name(cmd) + " run in background";
        return "Confirm the grant";
    }
    private static String name(String cmd) { return cmd.contains(GSAI) ? "Great Source AI" : cmd.contains(SOURCEBOTS) ? "SourceBots" : "Sevz"; }
    /** All lines as one copy-paste block. */
    static String block() { StringBuilder b = new StringBuilder(); for (String c : commands()) b.append(c).append('\n'); return b.toString().trim(); }
    /** Termux runs adb against the tablet itself, so the "adb shell " prefix stays; it needs pairing first. */
    static List<String> usbSteps() { return Arrays.asList(
            "On the tablet: Settings > About tablet > Software information > tap Build number 7 times (Developer options).",
            "Settings > Developer options > turn on USB debugging.",
            "Plug the Tab S11 into the PC or Mac with a USB-C data cable; tap Allow on the \"Allow USB debugging?\" prompt.",
            "On the computer (Android platform-tools installed), check it shows up: adb devices",
            "Paste the 8 lines below (Copy all 8 commands) into the computer's terminal.",
            "Come back here and tap Re-check status. You never need to do this again unless Sevz is uninstalled."); }
    static List<String> wirelessSteps() { return Arrays.asList(
            "Settings > Developer options > turn on Wireless debugging (same Wi-Fi network required).",
            "In Termux: pkg install android-tools",
            "Split screen Termux with Settings > Wireless debugging > Pair device with pairing code.",
            "In Termux: adb pair 127.0.0.1:<pairing port> <6-digit code>",
            "In Termux: adb connect 127.0.0.1:<port shown under Wireless debugging>",
            "Paste the 8 lines below into Termux, then tap Re-check status here. Wireless debugging switches itself off after a reboot; the grant does not."); }

    /** Samsung One UI / Android 14-16 settings that stay locked even WITH WRITE_SECURE_SETTINGS (shown in-app, never attempted). */
    static final List<String> ONE_UI_LOCKED = Collections.unmodifiableList(Arrays.asList(
            "Mobile data on/off (needs the system-only MODIFY_PHONE_STATE; the Tab S11 Wi-Fi model has no cellular radio anyway).",
            "Airplane mode radios: writing airplane_mode_on doesn't switch radios; the change broadcast is system-only.",
            "Wi-Fi on/off: apps targeting Android 10+ can't toggle it (WifiManager.setWifiEnabled is ignored); only the Settings panel can.",
            "Bluetooth on/off: BluetoothAdapter.enable()/disable() are blocked for apps targeting Android 13+; only the Settings panel can.",
            "Samsung Auto Blocker and Google Play Protect can't be switched off or bypassed by any app.",
            "Lock screen PIN, password, pattern and biometrics can't be changed or removed (Device Owner / system only).",
            "App installs and updates always show Android's own install confirmation (plus the one-time Install unknown apps switch) on a tablet that isn't Device-Owner managed.",
            "Runtime permissions (microphone, camera, contacts, notifications) still need your tap in Android's dialog; WRITE_SECURE_SETTINGS can't grant them.",
            "Default-app roles (assistant, launcher, SMS) and device admin activation need your confirmation in Android's own screen.",
            "Samsung Knox, Secure Folder and Samsung account settings are closed to third-party apps."));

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
    /** Wizard pills: green when ready, amber when not. */
    static final int PILL_GREEN_FILL = 0x3322C55E, PILL_GREEN_INK = 0xFFB8F5C8, PILL_AMBER_FILL = 0x33F5A524, PILL_AMBER_INK = 0xFFFFD58A;
    /** "2 of 3 ready" style summary of the three checks (secure settings, battery exemption, Sevz hands). */
    static String statusSummary(boolean granted, boolean dozeExempt, boolean hands) {
        int n = (granted ? 1 : 0) + (dozeExempt ? 1 : 0) + (hands ? 1 : 0);
        StringBuilder s = new StringBuilder(n == 3 ? "All 3 ready." : n + " of 3 ready.");
        if (!granted) s.append(" Secure settings: run the one-time ADB lines.");
        if (!dozeExempt) s.append(" Battery: Sevz can still be paused by Android.");
        if (!hands) s.append(" Sevz hands (accessibility) is off.");
        return s.toString();
    }
    /** Refusal shown and spoken when a write is attempted without the grant (never a crash). */
    static final String REFUSAL = "I can't change that yet: Android hasn't granted Sevz secure settings access. Plug the tablet into a computer once with USB debugging on and run the one-time ADB lines in Settings > Device control.";
}
