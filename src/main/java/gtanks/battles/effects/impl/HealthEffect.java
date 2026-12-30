/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.battles.effects.impl;

import gtanks.battles.BattlefieldModel;
import gtanks.battles.BattlefieldPlayerController;
import gtanks.battles.effects.Effect;
import gtanks.battles.effects.EffectType;
import gtanks.battles.tanks.math.Vector3;
import gtanks.battles.tanks.weapons.frezee.effects.FrezeeEffectModel;
import gtanks.commands.Type;
import gtanks.system.timers.SystemTimerScheduler;
import java.util.concurrent.ScheduledFuture;

public class HealthEffect
implements Effect {
    private int resource;
    private int accumulatedResource;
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
            this.accumulatedResource = 0;
            this.resource = fromInventory ? (int)player.tank.getHull().hp : (int)player.tank.getHull().hp / 2;
            player.tank.activeEffects.add(this);
            this.removeFrezeeEffectIfPresent();
            this.task = SystemTimerScheduler.scheduleTaskAtFixedRate(this::healTick, 0L, 500L);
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

    private void removeFrezeeEffectIfPresent() {
        FrezeeEffectModel frezeeEffect = this.player.tank.frezeeEffect;
        if (frezeeEffect != null) {
            frezeeEffect.removeFrezeeEffect();
            this.player.tank.frezeeEffect = null;
        }
    }

    private void healTick() {
        BattlefieldPlayerController current = this.player;
        if (current == null || current.battle == null) {
            return;
        }
        BattlefieldModel battle = current.battle;
        synchronized (battle.getStateLock()) {
            if (this.deactivated || battle.isDestroyed() || current.tank == null) {
                return;
            }
            int remaining = this.resource - this.accumulatedResource;
            if (remaining <= 0) {
                this.deactivate();
                return;
            }
            int heal = Math.min(15, remaining);
            this.healTank(heal);
            this.accumulatedResource += heal;
            if (this.accumulatedResource >= this.resource) {
                this.deactivate();
            }
        }
    }

    private void healTank(int hp) {
        if (this.player == null || this.player.battle == null || this.player.battle.tanksKillModel == null) {
            return;
        }
        this.player.battle.tanksKillModel.healPlayer(null, this.player, hp);
    }

    @Override
    public EffectType getEffectType() {
        return EffectType.HEALTH;
    }

    @Override
    public int getID() {
        return 1;
    }

    @Override
    public int getDurationTime() {
        return 5000;
    }
}
