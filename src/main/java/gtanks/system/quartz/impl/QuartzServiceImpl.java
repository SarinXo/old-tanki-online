/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.system.quartz.impl;

import gtanks.system.quartz.QuartzJob;
import gtanks.system.quartz.QuartzService;
import gtanks.system.quartz.TimeType;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Замена Quartz 1.8.6 на лёгкий ScheduledThreadPoolExecutor.
 * Контракт прежний: one-shot addJob, периодический addJobInterval (repeatCount = -1 — бесконечно),
 * deleteJob отменяет задачу по имени+группе.
 */
public class QuartzServiceImpl
implements QuartzService {
    private static QuartzServiceImpl instance = new QuartzServiceImpl();
    private final ScheduledThreadPoolExecutor scheduler;
    private final Map<String, ScheduledFuture<?>> jobs = new ConcurrentHashMap<String, ScheduledFuture<?>>();

    private QuartzServiceImpl() {
        this.scheduler = new ScheduledThreadPoolExecutor(2, r -> {
            Thread t = new Thread(r, "gtanks-scheduler");
            t.setDaemon(true);
            return t;
        });
    }

    @Override
    public void addJobInterval(String name, String group, QuartzJob job, TimeType type, long interval) {
        this.addJobInterval(name, group, job, type, interval, -1);
    }

    @Override
    public void addJobInterval(String name, String group, QuartzJob job, TimeType type, long interval, int repeatCount) {
        this.deleteJob(name, group);
        long delayMs = type.time(interval);
        boolean infinite = repeatCount < 0;
        java.util.concurrent.atomic.AtomicInteger left = new java.util.concurrent.atomic.AtomicInteger(repeatCount);
        String key = this.key(name, group);
        ScheduledFuture<?> future = this.scheduler.scheduleWithFixedDelay(() -> {
            if (!infinite) {
                int leftNow = left.getAndDecrement();
                if (leftNow <= 0) {
                    this.cancelJob(key);
                    return;
                }
                try {
                    job.run();
                } finally {
                    if (leftNow == 1) {
                        this.cancelJob(key);
                    }
                }
                return;
            }
            try {
                job.run();
            } catch (Throwable ex) {
                ex.printStackTrace();
            }
        }, delayMs, delayMs, TimeUnit.MILLISECONDS);
        this.jobs.put(key, future);
    }

    private void cancelJob(String key) {
        ScheduledFuture<?> own = this.jobs.remove(key);
        if (own != null) {
            own.cancel(false);
        }
    }

    @Override
    public void addJob(String name, String group, QuartzJob job, TimeType type, long delay) {
        this.deleteJob(name, group);
        String key = this.key(name, group);
        this.jobs.put(key, this.scheduler.schedule(job::run, type.time(delay), TimeUnit.MILLISECONDS));
    }

    @Override
    public void deleteJob(String name, String group) {
        ScheduledFuture<?> future = this.jobs.remove(this.key(name, group));
        if (future != null) {
            future.cancel(false);
        }
    }

    private String key(String name, String group) {
        return group + "/" + name;
    }

    public static QuartzService inject() {
        return instance;
    }
}
