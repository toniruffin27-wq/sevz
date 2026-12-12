package com.sourceai.sevz;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;

/**
 * 0.1.29 Part 8: Android side of {@link HydrationManager}. Runs once per process after the 0110 unlock:
 * starts the auth broker, registers Sevz on the local control plane (broker + shared memory store), and
 * unpacks + SHA-256-verifies the bundled offline speech model, speaking short progress lines.
 */
final class HydrationRunner {
    private HydrationRunner() {}
    interface Listener { void update(HydrationManager.State s, String detail); }
    private static final HydrationManager hm = new HydrationManager();
    private static volatile boolean started;
    private static TextToSpeech tts;
    static HydrationManager.State state() { return hm.state(); }
    static String lastError() { return hm.lastError; }

    /** Background run after unlock; listener (optional) gets UI-thread updates. */
    static void start(Context c, Listener l) {
        if (started && hm.state() != HydrationManager.State.FAILED) return;
        started = true;
        final Context app = c.getApplicationContext(); final Handler ui = new Handler(Looper.getMainLooper());
        final java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(1);
        if (tts == null) tts = new TextToSpeech(app, st -> ready.countDown()); else ready.countDown();   // created on the UI thread; speech waits for init
        new Thread(() -> { try { ready.await(4, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) {} runWith(app, true, (s, d) -> { if (l != null) ui.post(() -> l.update(s, d)); }); }, "sevz-hydrate").start();
    }
    /** Synchronous (already off the UI thread), no speech. */
    static synchronized void runBlocking(Context app) { runWith(app, false, null); }

    private static synchronized void runWith(Context app, boolean speak, Listener l) {
        if (hm.state() == HydrationManager.State.READY) return;
        hm.run(new HydrationManager.Env() {
            public InputStream openAsset(String path) throws IOException { return app.getAssets().open(path); }
            public File filesDir() { return app.getFilesDir(); }
            public boolean initBroker() { return EcosystemAuthBroker.shared() != null; }
            public boolean registerControlPlane() {
                try {
                    UniversalMemoryStore m = UniversalMemoryStore.get(app);
                    m.ftsVersion();
                    S.p().edit().putLong("controlPlaneRegisteredAt", System.currentTimeMillis()).putString("controlPlaneFts", m.ftsVersion()).apply();
                    return true;
                } catch (Throwable t) { return false; }
            }
            public void say(String s) { if (speak && tts != null) tts.speak(s, TextToSpeech.QUEUE_ADD, null, "sevz-hydrate"); }
            public void progress(HydrationManager.State s, String detail) { if (l != null) l.update(s, detail); }
        });
    }
}
