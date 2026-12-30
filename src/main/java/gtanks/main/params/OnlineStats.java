/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.main.params;

import java.util.ArrayList;
import java.util.Collections;

public class OnlineStats {
    private static int online;
    private static int battlesOnline;
    private static final ArrayList<Integer> stat;

    public static synchronized int getOnline() {
        return online;
    }

    public static synchronized int getInBattlesOnline() {
        return battlesOnline;
    }

    public static synchronized void addOnline() {
        stat.add(++online);
    }

    public static synchronized void removeInBattleOnline() {
        --battlesOnline;
    }

    public static synchronized void addInBattleOnline() {
        ++battlesOnline;
    }

    public static synchronized void removeOnline() {
        --online;
    }

    public static synchronized int getMaxOnline() {
        return stat.size() == 0 ? 0 : Collections.max(stat);
    }

    static {
        stat = new ArrayList();
    }
}

