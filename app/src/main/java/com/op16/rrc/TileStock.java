package com.op16.rrc;

public class TileStock extends BaseTile {
    @Override String mode() { return Cfg.STOCK; }
    @Override String label() { return "Stock"; }
}
