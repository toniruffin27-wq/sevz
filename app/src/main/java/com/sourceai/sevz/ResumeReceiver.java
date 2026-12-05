package com.sourceai.sevz;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** After a restart or an update: if "Keep listening" is on, ask her to tap to resume (the mic can't start from here). */
public class ResumeReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        S.init(c);
        S.t("resume receiver: " + i.getAction() + " keepListening=" + ListenService.wanted());
        if (ListenService.wanted() && !ListenService.running())
            ListenService.postResume(c, Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()) ? "Your tablet restarted." : "Sevz was updated.");
        else SevzWidget.refresh(c);
    }
}
