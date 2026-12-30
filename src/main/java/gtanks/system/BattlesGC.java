/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.system;

import gtanks.battles.BattlefieldModel;
import gtanks.lobby.battles.BattleInfo;
import gtanks.lobby.battles.BattlesList;
import gtanks.logger.Logger;
import gtanks.services.AutoEntryServices;
import gtanks.services.annotations.ServicesInject;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

public class BattlesGC {
    private static final long TIME_FOR_REMOVING_EMPTY_BATTLE = 20000L;
    private static final Object LOCK = new Object();
    private static final ScheduledThreadPoolExecutor SCHEDULER;
    private static final Map<BattlefieldModel, ScheduledFuture<?>> battlesForRemove = new ConcurrentHashMap<BattlefieldModel, ScheduledFuture<?>>();
    @ServicesInject(target=AutoEntryServices.class)
    private static AutoEntryServices autoEntryServices = AutoEntryServices.instance();

    static {
        ThreadFactory factory = r -> {
            Thread t = new Thread(r, "BattlesGC");
            t.setDaemon(true);
            return t;
        };
        SCHEDULER = new ScheduledThreadPoolExecutor(1, factory);
        SCHEDULER.setRemoveOnCancelPolicy(true);
    }

    public static void addBattleForRemove(BattlefieldModel battle) {
        if (battle == null) {
            return;
        }
        BattleInfo info = battle.battleInfo;
        if (info == null || battle.isDestroyed() || info.unremoveable) {
            return;
        }
        synchronized (LOCK) {
            ScheduledFuture<?> existing = battlesForRemove.get(battle);
            if (existing != null && !existing.isDone() && !existing.isCancelled()) {
                return;
            }
            // Delay created as final holder so the task can remove itself if it is still current.
            final BattlefieldModel target = battle;
            final ScheduledFuture<?>[] futureRef = new ScheduledFuture<?>[1];
            futureRef[0] = SCHEDULER.schedule(() -> removeIfStillScheduled(target, futureRef[0]), TIME_FOR_REMOVING_EMPTY_BATTLE, TimeUnit.MILLISECONDS);
            battlesForRemove.put(battle, futureRef[0]);
        }
    }

    public static void cancelRemoving(BattlefieldModel model) {
        if (model == null) {
            return;
        }
        synchronized (LOCK) {
            ScheduledFuture<?> future = battlesForRemove.remove(model);
            if (future != null) {
                future.cancel(false);
            }
        }
    }

    private static void removeIfStillScheduled(BattlefieldModel battle, ScheduledFuture<?> future) {
        synchronized (LOCK) {
            if (future == null || battlesForRemove.get(battle) != future) {
                return;
            }
            battlesForRemove.remove(battle);
        }
        // Проверяем пустоту и удаляем под lock боя, чтобы игрок не мог зайти между проверкой и destroy.
        synchronized (battle.getStateLock()) {
            if (battle.isDestroyed()) {
                return;
            }
            BattleInfo info = battle.battleInfo;
            if (info == null || info.unremoveable || battle.players == null) {
                return;
            }
            if (!battle.players.values().isEmpty()) {
                return;
            }
            if (battle.spectatorModel != null && !battle.spectatorModel.isEmpty()) {
                return;
            }
            Logger.log("[BattlesGarbageCollector]: battle[" + String.valueOf(info) + "] has been deleted by inactivity.");
            BattlesList.removeBattle(info);
            autoEntryServices.battleDisposed(battle);
        }
    }
}
