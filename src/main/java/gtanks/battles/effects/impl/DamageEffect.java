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

public class DamageEffect
implements Effect {
    private final EffectActivatorService effectActivatorService = EffectActivatorService.getInstance();
    private BattlefieldPlayerController player;
    private ScheduledFuture<?> task;
    private boolean deactivated;

    @Override
    public void activate(BattlefieldPlayerController player, boolean fromInventory, Vector3 tankPos) {
        if (player == null || player.tank == null || player.battle == null) {
            return;
        }
        this.player = player;
        BattlefieldModel battle = player.battle;
        synchronized (battle.getStateLock()) {
            if (battle.isDestroyed() || player.tank == null) {
                return;
            }
            this.deactivated = false;
            player.tank.activeEffects.add(this);
            this.task = this.effectActivatorService.activateEffect(this::timeout, fromInventory ? 60000L : 40000L);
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
        return EffectType.DAMAGE;
    }

    @Override
    public int getID() {
        return 3;
    }

    @Override
    public int getDurationTime() {
        return 60000;
    }
}
