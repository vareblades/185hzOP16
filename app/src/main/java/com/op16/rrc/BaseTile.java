package com.op16.rrc;

import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

abstract class BaseTile extends TileService {
    abstract String mode();
    abstract String label();
    private static volatile boolean busy;

    @Override public void onStartListening() { refresh(); }

    private void refresh() {
        Tile t = getQsTile();
        if (t == null) return;
        t.setLabel(label());
        t.setState(Ctl.mode(this).equals(mode()) ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setSubtitle(mode().equals(Cfg.APP200) ? Ctl.apps(this).size() + " прил." : null);
        t.updateTile();
    }

    @Override public void onClick() {
        if (busy) return;
        final String cur = Ctl.mode(this);
        final String target = (mode().equals(Cfg.STOCK) || !cur.equals(mode())) ? mode() : Cfg.STOCK;
        busy = true;
        final Handler h = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            Ctl.Res r = Ctl.apply(getApplicationContext(), target, Ctl.apps(this));
            h.post(() -> {
                busy = false;
                refresh();
                if (!r.ok) Toast.makeText(getApplicationContext(), r.msg, Toast.LENGTH_LONG).show();
            });
        }).start();
    }
}

