/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.battles.mines.activator;

import gtanks.battles.BattlefieldModel;
import gtanks.battles.mines.ServerMine;
import gtanks.commands.Type;
import gtanks.json.JSONUtils;

public class MineActivator {
    private final BattlefieldModel bfModel;
    private final ServerMine mine;

    public MineActivator(BattlefieldModel bfModel, ServerMine mine) {
        this.bfModel = bfModel;
        this.mine = mine;
    }

    public void putMine() {
        if (this.bfModel == null || this.mine == null || this.mine.getOwner() == null || this.mine.getOwner().tank == null) {
            return;
        }
        synchronized (this.bfModel.getStateLock()) {
            if (this.bfModel.isDestroyed() || this.bfModel.battleInfo == null) {
                return;
            }
            this.bfModel.sendToAllPlayers(Type.BATTLE, "put_mine", JSONUtils.parsePutMineComand(this.mine));
        }
    }

    public void activateMine() {
        if (this.bfModel == null || this.mine == null) {
            return;
        }
        synchronized (this.bfModel.getStateLock()) {
            if (this.bfModel.isDestroyed() || this.bfModel.battleInfo == null) {
                return;
            }
            this.bfModel.sendToAllPlayers(Type.BATTLE, "activate_mine", this.mine.getId());
        }
    }
}
