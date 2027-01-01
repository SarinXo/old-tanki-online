package gtanks.users.garage;

import gtanks.users.garage.enums.PropertyType;
import gtanks.users.garage.items.PropertyItem;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.json.simple.JSONObject;

public final class WeaponPropsBuilder {
    private static final Map<String, String[]> PROP_TYPES = new HashMap<String, String[]>();
    static {
        PROP_TYPES.put("bfg", new String[]{"damage", "shot_frequency", "turret_turn_speed"});
        PROP_TYPES.put("flamethrower", new String[]{"damage_per_second", "turret_turn_speed", "cone_angle", "shot_range"});
        PROP_TYPES.put("flamethrowerhw", new String[]{"damage_per_second", "turret_turn_speed", "cone_angle", "shot_range"});
        PROP_TYPES.put("frezee", new String[]{"damage_per_second", "turret_turn_speed", "cone_angle", "shot_range"});
        PROP_TYPES.put("frezeeny", new String[]{"damage_per_second", "turret_turn_speed", "cone_angle", "shot_range"});
        PROP_TYPES.put("hwthunder", new String[]{"damage", "critical_damage", "shot_frequency", "turret_turn_speed"});
        PROP_TYPES.put("isida", new String[]{"heal_rate", "vampire_rate", "turret_turn_speed", "healing_radius"});
        PROP_TYPES.put("isidahw", new String[]{"heal_rate", "vampire_rate", "turret_turn_speed", "healing_radius"});
        PROP_TYPES.put("pumpkingun", new String[]{"damage", "shot_frequency", "turret_turn_speed", "shot_range"});
        PROP_TYPES.put("railgun", new String[]{"damage", "shot_frequency", "turret_turn_speed"});
        PROP_TYPES.put("railgunxt", new String[]{"damage", "shot_frequency", "turret_turn_speed"});
        PROP_TYPES.put("ricochet", new String[]{"damage", "shot_frequency", "turret_turn_speed", "shot_range"});
        PROP_TYPES.put("shaft", new String[]{"damage", "shot_frequency", "shaft_damage", "shaft_shot_frequency", "turret_turn_speed"});
        PROP_TYPES.put("smoky", new String[]{"damage", "shot_frequency", "turret_turn_speed"});
        PROP_TYPES.put("smokyxt", new String[]{"damage", "shot_frequency", "turret_turn_speed"});
        PROP_TYPES.put("snowman", new String[]{"damage", "shot_frequency", "turret_turn_speed", "shot_range"});
        PROP_TYPES.put("thunder", new String[]{"damage", "shot_frequency", "turret_turn_speed"});
        PROP_TYPES.put("twins", new String[]{"damage", "shot_frequency", "turret_turn_speed", "shot_range"});
        PROP_TYPES.put("twinsxt", new String[]{"damage", "shot_frequency", "turret_turn_speed", "shot_range"});
    }

    private WeaponPropsBuilder() {
    }

    public static PropertyItem[] build(String family, JSONObject mod, JSONObject display) {
        String[] types = PROP_TYPES.get(family);
        if (types == null) {
            throw new RuntimeException("No garage prop table for weapon family: " + family);
        }
        JSONObject se = mod.containsKey("special_entity") ? (JSONObject)mod.get("special_entity") : new JSONObject();
        PropertyItem[] props = new PropertyItem[types.length];
        for (int i = 0; i < types.length; ++i) {
            props[i] = new PropertyItem(propertyType(types[i]), valueOf(types[i], family, mod, se, display));
        }
        return props;
    }

    public static PropertyItem[] typesOnly(PropertyItem[] source) {
        PropertyItem[] props = new PropertyItem[source.length];
        for (int i = 0; i < source.length; ++i) {
            props[i] = new PropertyItem(source[i].property, null);
        }
        return props;
    }

    private static String valueOf(String type, String family, JSONObject mod, JSONObject se, JSONObject display) {
        if (display != null && display.containsKey(type)) {
            return (String)display.get(type);
        }
        switch (type) {
            case "cone_angle":
                return String.valueOf(Math.round(Math.toDegrees(firstOf(se, "cone_angle", "damageAreaConeAngle"))));
            case "damage":
                return intStr(dbl(mod.get("min_damage"))) + " - " + intStr(dbl(mod.get("max_damage")));
            case "damage_per_second":
                return intStr(dbl(mod.get("max_damage")));
            case "heal_rate":
                return intStr(dbl(mod.get("max_damage")));
            case "healing_radius":
                return intStr(dbl(se.get("radius")));
            case "shaft_damage":
                return intStr(dbl(mod.get("min_damage")) + 2.0) + " - " + intStr(dbl(mod.get("fov_max_damage")));
            case "shaft_shot_frequency":
                return fmt1(60.0 / (1000.0 / dbl(se.get("charge_rate")) + 1000.0 / dbl(se.get("discharge_rate"))));
            case "shot_frequency":
                return fmt1(60000.0 / (dbl(mod.get("reload")) + ("shaft".equals(family) ? dbl(mod.get("charingTime")) : 0.0)));
            case "shot_range":
                return intStr(firstOf(se, "shot_range", "range", "shotDistance", "damageAreaRange"));
            case "turret_turn_speed":
                return fmt1(dbl(mod.get("turretRotationSpeed")) * 57.29578);
            case "vampire_rate":
                return intStr(dbl(mod.get("max_damage")));
            default: {
                throw new RuntimeException("Unknown weapon property type: " + type);
            }
        }
    }

    private static PropertyType propertyType(String name) {
        for (PropertyType type : PropertyType.values()) {
            if (type.toString().equals(name)) {
                return type;
            }
        }
        throw new RuntimeException("Unknown property type: " + name);
    }

    private static double dbl(Object value) {
        if (value instanceof Number) {
            return ((Number)value).doubleValue();
        }
        throw new IllegalArgumentException("Expected a number, got: " + value);
    }

    private static String intStr(double value) {
        return String.valueOf((long)value);
    }

    private static String fmt1(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static double firstOf(JSONObject se, String... keys) {
        for (String key : keys) {
            if (se.containsKey(key)) {
                return dbl(se.get(key));
            }
        }
        throw new RuntimeException("No shot range key found in " + se);
    }
}
