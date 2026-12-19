package com.sourceai.sevz;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * 0.1.30 Priority 4: Receives real-time cross-app events from SourceBots and Great Source AI.
 * Sender identity + pinned SHA-256 certificate are verified inside {@link EcosystemBus#onIncoming}.
 */
public class EcosystemEventReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (c == null || i == null) return;
        if (!EcosystemEvents.ACTION_EVENT.equals(i.getAction())) return;
        String sender = EcosystemBus.sentFrom(this);
        if (sender == null || sender.isEmpty()) sender = i.getStringExtra(EcosystemEvents.EXTRA_FROM);
        EcosystemBus.get(c).onIncoming(i.getStringExtra(EcosystemEvents.EXTRA_EVENT), sender);
    }
}
