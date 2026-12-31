package com.agy.tile;

import android.content.Intent;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import com.agy.ui.MainActivity;
import com.agy.ui.QuickActionActivity;

/**
 * Quick Settings tile to launch a voice-dictated Antigravity run from anywhere.
 */
public final class VoiceRunTileService extends TileService {

    @Override
    public void onStartListening() {
        super.onStartListening();
        Tile tile = getQsTile();
        if (tile != null) {
            tile.setState(Tile.STATE_INACTIVE);
            tile.updateTile();
        }
    }

    @Override
    public void onClick() {
        super.onClick();
        final Intent intent = new Intent(this, QuickActionActivity.class);
        intent.putExtra(MainActivity.EXTRA_QUICK_ACTION, "voice_run");
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        unlockAndRun(new Runnable() {
            @Override
            public void run() {
                startActivityAndCollapse(intent);
            }
        });
    }
}
