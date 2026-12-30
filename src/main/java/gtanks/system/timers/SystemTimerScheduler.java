/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.system.timers;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

public final class SystemTimerScheduler {
    private static final ScheduledThreadPoolExecutor SCHEDULER;

    static {
        ThreadFactory factory = r -> {
            Thread t = new Thread(r, "SystemTimerScheduler");
            t.setDaemon(true);
            return t;
        };
        SCHEDULER = new ScheduledThreadPoolExecutor(8, factory);
        SCHEDULER.setRemoveOnCancelPolicy(true);
    }

    private SystemTimerScheduler() {
    }

    public static ScheduledFuture<?> scheduleTask(Runnable task, long delay) {
        return SCHEDULER.schedule(() -> runSafely(task), delay, TimeUnit.MILLISECONDS);
    }


    public static ScheduledFuture<?> scheduleTaskAtFixedRate(Runnable task, long initialDelay, long period) {
        return SCHEDULER.scheduleAtFixedRate(() -> runSafely(task), initialDelay, period, TimeUnit.MILLISECONDS);
    }

    public static ScheduledFuture<?> scheduleTaskWithFixedDelay(Runnable task, long initialDelay, long delay) {
        return SCHEDULER.scheduleWithFixedDelay(() -> runSafely(task), initialDelay, delay, TimeUnit.MILLISECONDS);
    }

    private static void runSafely(Runnable task) {
        try {
            task.run();
        } catch (Throwable ex) {
            ex.printStackTrace();
        }
    }
}
