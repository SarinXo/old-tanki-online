/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.battles.ctf;

import gtanks.battles.ctf.flags.FlagServer;
import gtanks.system.timers.SystemTimerScheduler;
import java.util.concurrent.ScheduledFuture;

public class FlagReturnTimer {
    private final CTFModel ctfModel;
    private final FlagServer flag;
    private volatile boolean stopped;
    private ScheduledFuture<?> future;

    public FlagReturnTimer(CTFModel ctfModel, FlagServer flag) {
        this.ctfModel = ctfModel;
        this.flag = flag;
    }

    public void start() {
        if (this.stopped) {
            return;
        }
        this.future = SystemTimerScheduler.scheduleTask(() -> {
            if (!this.stopped) {
                this.ctfModel.returnFlag(null, this.flag);
            }
        }, 20000L);
    }

    public void cancel() {
        this.stopped = true;
        ScheduledFuture<?> current = this.future;
        this.future = null;
        if (current != null) {
            current.cancel(false);
        }
    }
}
