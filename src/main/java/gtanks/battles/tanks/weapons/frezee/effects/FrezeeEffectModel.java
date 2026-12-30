/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.battles.tanks.weapons.frezee.effects;

import gtanks.battles.BattlefieldModel;
import gtanks.battles.tanks.Tank;
import gtanks.battles.tanks.weapons.frezee.effects.TemperatureCalc;
import gtanks.commands.Type;
import gtanks.json.JSONUtils;
import gtanks.system.timers.SystemTimerScheduler;

public class FrezeeEffectModel {
    public float speed;
    public float turnSpeed;
    public float turretRotationSpeed;
    private float power;
    private Tank tank;
    private BattlefieldModel bfModel;
    private int resetGeneration = 0;

    public FrezeeEffectModel(float power, Tank tank, BattlefieldModel bfModel) {
        this.power = power;
        this.tank = tank;
        this.bfModel = bfModel;
    }

    public void setStartSpecFromTank() {
        this.speed = this.tank.speed;
        this.turnSpeed = this.tank.turnSpeed;
        this.turretRotationSpeed = this.tank.turretRotationSpeed;
    }

    public void update() {
        this.tank.speed -= this.power * this.speed / 100.0f * this.power;
        this.tank.turnSpeed -= this.power * this.turnSpeed / 100.0f * this.power;
        this.tank.turretRotationSpeed -= this.power * this.turretRotationSpeed / 100.0f * this.power;
        if (this.tank.speed < 0.4f) {
            this.tank.speed = 0.4f;
        }
        if (this.tank.turnSpeed < 0.4f) {
            this.tank.turnSpeed = 0.4f;
        }
        if (this.tank.turretRotationSpeed < 0.4f) {
            this.tank.turretRotationSpeed = 0.4f;
        }
        final int generation = ++this.resetGeneration;
        SystemTimerScheduler.scheduleTask(() -> {
            if (this.resetGeneration == generation && this.bfModel != null && !this.bfModel.isDestroyed() && this.tank != null) {
                this.tank.speed = this.speed;
                this.tank.turnSpeed = this.turnSpeed;
                this.tank.turretRotationSpeed = this.turretRotationSpeed;
                this.sendSpecData();
                this.sendChangeTemperature(0.0);
            }
        }, 3000L);
        this.sendSpecData();
        this.sendChangeTemperature(TemperatureCalc.getTemperature(this.tank, this.speed, this.turnSpeed, this.turretRotationSpeed));
    }

    private void sendSpecData() {
        if (this.bfModel == null || this.bfModel.isDestroyed()) {
            return;
        }
        this.bfModel.sendToAllPlayers(Type.BATTLE, "change_spec_tank", this.tank.id, JSONUtils.parseTankSpec(this.tank, false));
    }

    private void sendChangeTemperature(double value) {
        if (this.bfModel == null || this.bfModel.isDestroyed()) {
            return;
        }
        this.bfModel.sendToAllPlayers(Type.BATTLE, "change_temperature_tank", this.tank.id, String.valueOf(value));
    }

    public void removeFrezeeEffect() {
        ++this.resetGeneration;
        this.tank.speed = this.speed;
        this.tank.turnSpeed = this.turnSpeed;
        this.tank.turretRotationSpeed = this.turretRotationSpeed;
        this.sendSpecData();
        this.sendChangeTemperature(0.0);
    }
}
