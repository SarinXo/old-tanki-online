/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.utils;

import java.util.concurrent.ThreadLocalRandom;

public class RandomUtils {
    public static float getRandom(float min, float max) {
        return min == max ? min : (float)((double)min + ThreadLocalRandom.current().nextDouble() * (double)(max - min + 1.0f));
    }
}
