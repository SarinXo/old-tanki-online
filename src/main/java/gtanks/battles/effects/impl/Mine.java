/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.battles.effects.impl;

import gtanks.battles.BattlefieldModel;
import gtanks.battles.BattlefieldPlayerController;
import gtanks.battles.effects.Effect;
import gtanks.battles.effects.EffectType;
import gtanks.battles.effects.activator.EffectActivatorService;
import gtanks.battles.tanks.math.Vector3;
import gtanks.commands.Type;
import java.util.concurrent.ScheduledFuture;

public class Mine
implements Effect {
    private static final EffectActivatorService effectActivatorService = EffectActivatorService.getInstance();
    private BattlefieldPlayerController player;
    private Vector3 tankPos;
    private ScheduledFuture<?> task;
    private boolean deactivated;

    @Override
    public void activate(BattlefieldPlayerController player, boolean fromInventory, Vector3 tankPos) {
        if (!fromInventory) {
            throw new IllegalArgumentException("Effect 'Mine' was not caused from inventory!");
        }
        if (player == null || player.tank == null || player.battle == null) {
            return;
        }
        this.player = player;
        this.tankPos = tankPos;
        BattlefieldModel battle = player.battle;
        synchronized (battle.getStateLock()) {
            if (battle.isDestroyed() || player.tank == null) {
                return;
            }
            this.deactivated = false;
            player.tank.activeEffects.add(this);
            battle.battleMinesModel.tryPutMine(player, this.tankPos);
            this.task = effectActivatorService.activateEffect(this::timeout, this.getDurationTime());
        }
    }

    private void timeout() {
        BattlefieldPlayerController current = this.player;
        if (current == null || current.battle == null) {
            return;
        }
        synchronized (current.battle.getStateLock()) {
            if (!this.deactivated) {
                this.deactivate();
            }
        }
    }

    @Override
    public void deactivate() {
        BattlefieldPlayerController current = this.player;
        if (current == null || current.battle == null) {
            this.deactivated = true;
            this.cancelTask();
            if (current != null && current.tank != null) {
                current.tank.activeEffects.remove(this);
            }
            return;
        }
        BattlefieldModel battle = current.battle;
        synchronized (battle.getStateLock()) {
            if (this.deactivated) {
                return;
            }
            this.deactivated = true;
            this.cancelTask();
            if (current.tank != null) {
                current.tank.activeEffects.remove(this);
            }
            if (!battle.isDestroyed() && current.tank != null) {
                battle.sendToAllPlayers(Type.BATTLE, "disnable_effect", current.getUser().getNickname(), String.valueOf(this.getID()));
            }
        }
    }

    private void cancelTask() {
        ScheduledFuture<?> current = this.task;
        this.task = null;
        if (current != null) {
            current.cancel(false);
        }
    }

    @Override
    public EffectType getEffectType() {
        return EffectType.MINE;
    }

    @Override
    public int getID() {
        return 5;
    }

    @Override
    public int getDurationTime() {
        return 30000;
    }
}
