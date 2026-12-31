/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.battles.timer.runtime;

import gtanks.battles.BattlefieldModel;
import gtanks.battles.BattlefieldPlayerController;
import gtanks.battles.tanks.math.Vector3;
import gtanks.logger.remote.RemoteDatabaseLogger;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

public class TankRespawnScheduler {
    private static final ScheduledThreadPoolExecutor SCHEDULER;
    private static final Map<BattlefieldPlayerController, PrepareToSpawnTask> tasks = new ConcurrentHashMap<>();
    private static volatile boolean disposed;

    static {
        ThreadFactory factory = r -> {
            Thread t = new Thread(r, "TankRespawnScheduler");
            t.setDaemon(true);
            return t;
        };
        SCHEDULER = new ScheduledThreadPoolExecutor(8, factory);
        SCHEDULER.setRemoveOnCancelPolicy(true);
    }

    public static void startRespawn(BattlefieldPlayerController player, boolean onlySpawn) {
        if (disposed) {
            return;
        }
        try {
            if (player == null || player.battle == null) {
                return;
            }
            PrepareToSpawnTask task = new PrepareToSpawnTask();
            task.player = player;
            task.onlySpawn = onlySpawn;
            synchronized (TankRespawnScheduler.class) {
                PrepareToSpawnTask oldTask = tasks.put(player, task);
                if (oldTask != null) {
                    oldTask.cancel();
                }
                task.prepareFuture = SCHEDULER.schedule(task::prepare, onlySpawn ? 1L : 3000L, TimeUnit.MILLISECONDS);
            }
        } catch (Exception ex) {
            ex.printStackTrace();
            RemoteDatabaseLogger.error(ex);
        }
    }

    public static void dispose() {
        disposed = true;
        synchronized (TankRespawnScheduler.class) {
            for (PrepareToSpawnTask task : tasks.values()) {
                task.cancel();
            }
            tasks.clear();
        }
    }

    public static void cancelRespawn(BattlefieldPlayerController player) {
        if (player == null) {
            return;
        }
        try {
            synchronized (TankRespawnScheduler.class) {
                PrepareToSpawnTask task = tasks.remove(player);
                if (task == null) {
                    return;
                }
                task.cancel();
            }
        } catch (Exception ex) {
            ex.printStackTrace();
            RemoteDatabaseLogger.error(ex);
        }
    }

    static class PrepareToSpawnTask {
        public volatile ScheduledFuture<?> prepareFuture;
        public volatile ScheduledFuture<?> spawnTask;
        public volatile boolean cancelled;
        public BattlefieldPlayerController player;
        public Vector3 preparedPosition;
        public boolean onlySpawn;

        void cancel() {
            this.cancelled = true;
            ScheduledFuture<?> future = this.spawnTask != null ? this.spawnTask : this.prepareFuture;
            if (future != null) {
                future.cancel(false);
            }
            ScheduledFuture<?> prepare = this.prepareFuture;
            if (prepare != null) {
                prepare.cancel(false);
            }
            ScheduledFuture<?> spawn = this.spawnTask;
            if (spawn != null) {
                spawn.cancel(false);
            }
        }

        public void prepare() {
            try {
                BattlefieldPlayerController player = this.player;
                if (this.cancelled || player == null || player.tank == null || player.battle == null) {
                    this.removeIfCurrent();
                    return;
                }
                synchronized (TankRespawnScheduler.class) {
                    if (this.cancelled || tasks.get(player) != this) {
                        return;
                    }
                }
                BattlefieldModel battle = player.battle;
                if (battle.isDestroyed()) {
                    this.removeIfCurrent();
                    return;
                }
                Vector3 position = battle.prepareRespawn(player, this.onlySpawn);
                if (position == null) {
                    this.removeIfCurrent();
                    return;
                }
                this.preparedPosition = position;
                if (this.onlySpawn) {
                    this.spawn();
                    return;
                }
                synchronized (TankRespawnScheduler.class) {
                    if (this.cancelled || tasks.get(player) != this) {
                        return;
                    }
                    this.spawnTask = SCHEDULER.schedule(this::spawn, 5000L, TimeUnit.MILLISECONDS);
                }
            } catch (Throwable ex) {
                ex.printStackTrace();
                RemoteDatabaseLogger.error(ex instanceof Exception ? (Exception)ex : new RuntimeException(ex));
            }
        }

        public void spawn() {
            try {
                BattlefieldPlayerController player = this.player;
                if (this.cancelled || player == null || player.tank == null || player.battle == null) {
                    this.removeIfCurrent();
                    return;
                }
                synchronized (TankRespawnScheduler.class) {
                    if (this.cancelled || tasks.get(player) != this) {
                        return;
                    }
                }
                BattlefieldModel battle = player.battle;
                if (!battle.isDestroyed()) {
                    battle.spawnTank(player, this.preparedPosition);
                }
            } catch (Throwable ex) {
                ex.printStackTrace();
                RemoteDatabaseLogger.error(ex instanceof Exception ? (Exception)ex : new RuntimeException(ex));
            } finally {
                this.removeIfCurrent();
            }
        }

        private void removeIfCurrent() {
            BattlefieldPlayerController player = this.player;
            if (player == null) {
                return;
            }
            synchronized (TankRespawnScheduler.class) {
                tasks.remove(player, this);
            }
        }
    }
}
