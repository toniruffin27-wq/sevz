package com.sourceai.sevz;

/**
 * Process-lifetime unlock session (0.1.26). The unlocked flag lives in a static field, so it lives
 * exactly as long as the app process. Activity callbacks (onPause/onStop/onResume, screen off,
 * Home, app switch, DeX / Multi-Window recreation) never touch it. Only three things lock:
 * a fresh cold process start (static state is gone), lockManual(), or an expiry Kate sets herself.
 */
public final class ProcessSession {
    private ProcessSession() {}
    private static volatile boolean unlocked = false;
    private static volatile long generation = 0;
    private static volatile long userExpiryAt = 0; // 0 = none (default: no idle timers)
    public interface Clock { long now(); }
    static Clock clock = System::currentTimeMillis;

    /** Unlocks with the code check supplied by the caller (Approvals.verify on device). */
    public static synchronized boolean unlock(boolean codeOk) {
        if (!codeOk) return false;
        unlocked = true; generation++; return true;
    }
    /** 0.1.27: the suite's cold-start lock code (0110). Only a fresh process asks for it. */
    public static final String LOCK_CODE = "0110";
    public static boolean unlockWithCode(String code) { return unlock(code != null && LOCK_CODE.equals(code.trim())); }
    public static boolean isUnlocked() {
        if (!unlocked) return false;
        if (userExpiryAt > 0 && clock.now() >= userExpiryAt) { lockManual(); return false; }
        return true;
    }
    public static boolean needsPin() { return !isUnlocked(); }
    public static synchronized void lockManual() { unlocked = false; generation++; userExpiryAt = 0; }
    /** Optional expiry only when Kate configures one; minutes <= 0 clears it. */
    public static void setUserExpiryMinutes(long minutes) { userExpiryAt = minutes > 0 ? clock.now() + minutes * 60000L : 0; }
    public static long generation() { return generation; }
    /** Lifecycle hooks are deliberate no-ops: transient backgrounding never re-locks. */
    public static void onActivityPaused() {}
    public static void onActivityStopped() {}
    public static void onActivityResumed() {}
    public static void onScreenOff() {}
    public static void onActivityRecreated() {}
    /** Test-only: simulates a process kill (static state reset). */
    static synchronized void simulateProcessDeath() { unlocked = false; generation = 0; userExpiryAt = 0; }
}
