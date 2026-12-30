package gtanks.battles.tanks.weapons.flamethrower.effects;

import gtanks.battles.BattlefieldModel;
import gtanks.battles.BattlefieldPlayerController;
import gtanks.battles.tanks.Tank;
import gtanks.battles.tanks.weapons.flamethrower.effects.TemperatureCalc;
import gtanks.commands.Type;
import gtanks.system.timers.SystemTimerScheduler;
import java.util.concurrent.ScheduledFuture;

public class FlamethrowerEffectModel {
    private Tank tank;
    private BattlefieldModel bfModel;
    private int temperatureResetGeneration = 0;
    private Double tankTemperature = 0.0;
    public static BattlefieldPlayerController player;
    public static BattlefieldPlayerController victim;
    private int fireTicks = 0;
    private BattlefieldPlayerController killer = null;
    private ScheduledFuture<?> fireEffectTimer = null;

    public FlamethrowerEffectModel(float power, Tank tank, BattlefieldModel bfModel) {
        this.tank = tank;
        this.bfModel = bfModel;
    }

    public void update() {
        this.tankTemperature = this.tankTemperature + 0.1;
        final int generation = ++this.temperatureResetGeneration;
        SystemTimerScheduler.scheduleTask(() -> {
            if (this.temperatureResetGeneration == generation && this.bfModel != null && !this.bfModel.isDestroyed()) {
                this.sendChangeTemperature(0.0);
            }
        }, 3000L);
        this.startFireTicks(player, 6);
        this.sendChangeTemperature(TemperatureCalc.getTemperature(this.tankTemperature));
    }

    private void sendChangeTemperature(double value) {
        if (this.bfModel == null || this.bfModel.isDestroyed()) {
            return;
        }
        this.bfModel.sendToAllPlayers(Type.BATTLE, "change_temperature_tank", this.tank.id, String.valueOf(value));
    }

    public void startFireTicks(BattlefieldPlayerController killer, int ticks) {
        this.fireTicks += ticks;
        this.killer = killer;
        int maxTicks = 6;
        if (this.fireTicks > maxTicks) {
            this.fireTicks = maxTicks;
        }
        if (this.fireEffectTimer == null) {
            this.fireTick();
            this.fireEffectTimer = SystemTimerScheduler.scheduleTaskAtFixedRate(this::fireTick, 1000L, 1000L);
        }
    }

    public void stopFireTick() {
        if (this.fireEffectTimer != null) {
            this.fireEffectTimer.cancel(false);
            this.fireEffectTimer = null;
        }
    }

    private void fireTick() {
        if (this.fireTicks <= 0 || victim == null || this.bfModel == null || this.bfModel.isDestroyed() || this.bfModel.tanksKillModel == null) {
            this.stopFireTick();
            return;
        }
        int damage = 7;
        if (FlamethrowerEffectModel.victim.tank != null) {
            this.bfModel.tanksKillModel.damageTank(victim, player, damage, true);
        }
        --this.fireTicks;
    }
}
