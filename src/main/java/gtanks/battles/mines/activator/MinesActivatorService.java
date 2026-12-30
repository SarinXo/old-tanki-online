/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.battles.mines.activator;

import gtanks.battles.BattlefieldModel;
import gtanks.battles.mines.ServerMine;
import gtanks.battles.mines.activator.MineActivator;
import gtanks.configurator.osgi.OSGi;
import gtanks.configurator.server.configuration.entitys.MineConfiguratorEntity;
import gtanks.system.timers.SystemTimerScheduler;

public class MinesActivatorService {
    private static final int ACTIVATION_TIME = ((MineConfiguratorEntity)OSGi.getModelByInterface(MineConfiguratorEntity.class)).getActivationTimeMsec();
    private static final MinesActivatorService instance = new MinesActivatorService();

    public static MinesActivatorService getInstance() {
        return instance;
    }

    public void activate(BattlefieldModel model, ServerMine mine) {
        if (model == null || mine == null || model.isDestroyed()) {
            return;
        }
        MineActivator activator = new MineActivator(model, mine);
        activator.putMine();
        SystemTimerScheduler.scheduleTask(activator::activateMine, ACTIVATION_TIME);
    }
}
