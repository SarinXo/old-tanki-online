/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.battles.effects.activator;

import gtanks.system.timers.SystemTimerScheduler;
import java.util.concurrent.ScheduledFuture;

public class EffectActivatorService {
    private static EffectActivatorService instance = new EffectActivatorService();

    public static EffectActivatorService getInstance() {
        return instance;
    }

    public ScheduledFuture<?> activateEffect(Runnable effectTask, long delay) {
        return SystemTimerScheduler.scheduleTask(effectTask, delay);
    }
}
