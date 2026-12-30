package gtanks.battles.timer.bonuses;

import gtanks.battles.BattlefieldModel;
import gtanks.commands.Type;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

public class BonusesScheduler {
    private static final Object LOCK = new Object();
    private static final ScheduledThreadPoolExecutor SCHEDULER;
    private static final Map<BattlefieldModel, Map<String, RemoveBonusTask>> tasks = new HashMap<BattlefieldModel, Map<String, RemoveBonusTask>>();

    static {
        ThreadFactory factory = r -> {
            Thread t = new Thread(r, "BonusesScheduler");
            t.setDaemon(true);
            return t;
        };
        SCHEDULER = new ScheduledThreadPoolExecutor(2, factory);
        SCHEDULER.setRemoveOnCancelPolicy(true);
    }

    public static void runRemoveTask(BattlefieldModel bfModel, String bonusId, long disappearingTime) {
        if (bfModel == null || bonusId == null || bfModel.isDestroyed()) {
            return;
        }
        RemoveBonusTask rbt = new RemoveBonusTask();
        rbt.bfModel = bfModel;
        rbt.bonusId = bonusId;
        synchronized (LOCK) {
            Map<String, RemoveBonusTask> battleTasks = tasks.computeIfAbsent(bfModel, k -> new HashMap<String, RemoveBonusTask>());
            RemoveBonusTask old = battleTasks.remove(bonusId);
            if (old != null) {
                old.cancel();
            }
            battleTasks.put(bonusId, rbt);
            rbt.future = SCHEDULER.schedule(rbt, disappearingTime * 1140L - 1000L, TimeUnit.MILLISECONDS);
        }
    }

    public static void cancelAllTasks(BattlefieldModel bfModel) {
        if (bfModel == null) {
            return;
        }
        synchronized (LOCK) {
            Map<String, RemoveBonusTask> battleTasks = tasks.remove(bfModel);
            if (battleTasks == null) {
                return;
            }
            for (RemoveBonusTask task : battleTasks.values()) {
                task.cancel();
            }
            battleTasks.clear();
        }
    }

    private static void removeTask(BattlefieldModel bfModel, String bonusId, RemoveBonusTask task) {
        synchronized (LOCK) {
            Map<String, RemoveBonusTask> battleTasks = tasks.get(bfModel);
            if (battleTasks == null) {
                return;
            }
            if (battleTasks.get(bonusId) == task) {
                battleTasks.remove(bonusId);
            }
            if (battleTasks.isEmpty()) {
                tasks.remove(bfModel);
            }
        }
    }

    static class RemoveBonusTask implements Runnable {
        public String bonusId;
        public BattlefieldModel bfModel;
        public volatile ScheduledFuture<?> future;
        private volatile boolean cancelled;

        RemoveBonusTask() {
        }

        public void cancel() {
            this.cancelled = true;
            ScheduledFuture<?> f = this.future;
            if (f != null) {
                f.cancel(false);
            }
        }

        @Override
        public void run() {
            if (this.cancelled || this.bfModel == null) {
                return;
            }
            try {
                synchronized (this.bfModel.getStateLock()) {
                    if (this.bfModel.isDestroyed() || this.bfModel.battleInfo == null || this.bfModel.activeBonuses == null) {
                        return;
                    }
                    this.bfModel.activeBonuses.remove(this.bonusId);
                    this.bfModel.sendToAllPlayers(Type.BATTLE, "remove_bonus", this.bonusId);
                }
            } finally {
                removeTask(this.bfModel, this.bonusId, this);
            }
        }
    }
}
