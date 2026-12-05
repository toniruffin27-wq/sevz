package com.sourceai.sevz;

import android.content.Intent;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * Quick Settings tile "Keep listening". Turning it ON opens Sevz (Android only lets the microphone service start
 * while Sevz is on screen); Sevz starts listening and you can go back. Turning it OFF stops listening right away.
 */
public class SevzTile extends TileService {
    @Override public void onStartListening() { S.init(this); draw(); }
    void draw() {
        Tile t = getQsTile(); if (t == null) return;
        boolean on = ListenService.running();
        t.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setLabel("Sevz");
        if (android.os.Build.VERSION.SDK_INT >= 29) t.setSubtitle(on ? (ListenService.muted ? "Muted" : "Listening") : ListenService.wanted() ? "Paused — tap to resume" : "Off");
        t.updateTile();
    }
    @Override public void onClick() {
        S.init(this);
        if (ListenService.running()) {   // ON -> OFF
            S.p().edit().putBoolean("keepListening", false).apply();
            ListenService.stop(this);
            S.t("tile: listening OFF");
        } else {
            S.t("tile: opening Sevz to start listening");
            startActivityAndCollapse(new Intent(this, MainActivity.class).setAction(SevzWidget.TALK).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
        draw();
        SevzWidget.refresh(this);
    }
}
