/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.battles.timer.runtime;

import gtanks.battles.BattlefieldModel;
import gtanks.battles.BattlefieldPlayerController;
import gtanks.battles.tanks.Tank;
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
    private static final Map<BattlefieldPlayerController, ActivateTankTask> activationTasks = new ConcurrentHashMap<>();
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

    // Страховочная серверная активация: если клиентский activate_tank не дошёл,
    // танк всё равно перестанет быть неуязвимым и получит управление.
    public static void startActivation(BattlefieldPlayerController player, BattlefieldModel battle, Tank tank, long generation, long delayMs) {
        if (disposed || player == null || battle == null) {
            return;
        }
        try {
            ActivateTankTask task = new ActivateTankTask();
            task.player = player;
            task.battle = battle;
            task.tank = tank;
            task.generation = generation;
            synchronized (TankRespawnScheduler.class) {
                if (disposed) {
                    return;
                }
                ActivateTankTask oldTask = activationTasks.put(player, task);
                if (oldTask != null) {
                    oldTask.cancel();
                }
                task.future = SCHEDULER.schedule(task::run, delayMs, TimeUnit.MILLISECONDS);
            }
        } catch (Exception ex) {
            ex.printStackTrace();
            RemoteDatabaseLogger.error(ex);
        }
    }

    public static void cancelActivation(BattlefieldPlayerController player) {
        if (player == null) {
            return;
        }
        try {
            synchronized (TankRespawnScheduler.class) {
                ActivateTankTask task = activationTasks.remove(player);
                if (task != null) {
                    task.cancel();
                }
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
            for (ActivateTankTask task : activationTasks.values()) {
                task.cancel();
            }
            activationTasks.clear();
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

    static class ActivateTankTask {
        public volatile ScheduledFuture<?> future;
        public volatile boolean cancelled;
        public BattlefieldPlayerController player;
        public BattlefieldModel battle;
        public Tank tank;
        public long generation;

        void cancel() {
            this.cancelled = true;
            ScheduledFuture<?> f = this.future;
            if (f != null) {
                f.cancel(false);
            }
        }

        public void run() {
            try {
                BattlefieldPlayerController p = this.player;
                if (this.cancelled || p == null) {
                    return;
                }
                synchronized (TankRespawnScheduler.class) {
                    if (this.cancelled || activationTasks.get(p) != this) {
                        return;
                    }
                    activationTasks.remove(p, this);
                }
                BattlefieldModel b = this.battle;
                if (b != null && !b.isDestroyed()) {
                    b.autoActivateTank(p, this.tank, this.generation);
                }
            } catch (Throwable ex) {
                ex.printStackTrace();
                RemoteDatabaseLogger.error(ex instanceof Exception ? (Exception)ex : new RuntimeException(ex));
            }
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
                    // Камера уже переведена на точку респавна: даём 1 секунду и спавним танк.
                    this.spawnTask = SCHEDULER.schedule(this::spawn, 1000L, TimeUnit.MILLISECONDS);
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
