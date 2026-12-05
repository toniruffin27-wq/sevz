package com.sourceai.sevz;

import java.io.File;
import java.io.FileOutputStream;

/** Test-build only: writes outgoing request bodies to files/test-bodies.log so tests can grep them. */
final class TestLog {
    private TestLog() {}
    static synchronized void body(String s) {
        if (!BuildConfig.TEST_HOOKS || S.app == null) return;
        try (FileOutputStream fo = new FileOutputStream(new File(S.app.getFilesDir(), "test-bodies.log"), true)) {
            fo.write((s + "\n----\n").getBytes("UTF-8"));
        } catch (Exception ignored) {}
    }
}
