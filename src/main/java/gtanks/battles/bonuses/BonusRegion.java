/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.battles.bonuses;

import gtanks.battles.tanks.math.Vector3;

public class BonusRegion {
    public Vector3 max;
    public Vector3 min;
    public String[] types;

    public BonusRegion(Vector3 max, Vector3 min, String[] types) {
        this.max = max;
        this.min = min;
        this.types = types;
    }

    public boolean intersects(BonusRegion other) {
        if (other == null || this.min == null || this.max == null || other.min == null || other.max == null) {
            return false;
        }
        return this.min.x < other.max.x && this.max.x > other.min.x
                && this.min.y < other.max.y && this.max.y > other.min.y
                && this.min.z < other.max.z && this.max.z > other.min.z;
    }
}

