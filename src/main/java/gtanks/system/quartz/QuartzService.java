/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.system.quartz;

public interface QuartzService {
    public void addJobInterval(String var1, String var2, QuartzJob var3, TimeType var4, long var5);

    public void addJobInterval(String var1, String var2, QuartzJob var3, TimeType var4, long var5, int var7);

    public void addJob(String var1, String var2, QuartzJob var3, TimeType var4, long var5);

    public void deleteJob(String var1, String var2);
}
