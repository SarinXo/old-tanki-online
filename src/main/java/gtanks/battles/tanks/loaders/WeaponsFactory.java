package gtanks.battles.tanks.loaders;

import gtanks.battles.BattlefieldModel;
import gtanks.battles.BattlefieldPlayerController;
import gtanks.battles.tanks.weapons.IEntity;
import gtanks.battles.tanks.weapons.IWeapon;
import gtanks.battles.tanks.weapons.ShotData;
import gtanks.battles.tanks.weapons.WeaponWeakeningData;
import gtanks.battles.tanks.weapons.flamethrower.FlamethrowerEntity;
import gtanks.battles.tanks.weapons.flamethrower.FlamethrowerModel;
import gtanks.battles.tanks.weapons.frezee.FrezeeEntity;
import gtanks.battles.tanks.weapons.frezee.FrezeeModel;
import gtanks.battles.tanks.weapons.isida.IsidaEntity;
import gtanks.battles.tanks.weapons.isida.IsidaModel;
import gtanks.battles.tanks.weapons.isida.IsidaTESTModel;
import gtanks.battles.tanks.weapons.railgun.RailgunEntity;
import gtanks.battles.tanks.weapons.railgun.RailgunModel;
import gtanks.battles.tanks.weapons.ricochet.RicochetEntity;
import gtanks.battles.tanks.weapons.ricochet.RicochetModel;
import gtanks.battles.tanks.weapons.shaft.ShaftEntity;
import gtanks.battles.tanks.weapons.shaft.ShaftModel;
import gtanks.battles.tanks.weapons.smoky.SmokyEntity;
import gtanks.battles.tanks.weapons.smoky.SmokyModel;
import gtanks.battles.tanks.weapons.snowman.SnowmanEntity;
import gtanks.battles.tanks.weapons.snowman.SnowmanModel;
import gtanks.battles.tanks.weapons.thunder.ThunderEntity;
import gtanks.battles.tanks.weapons.thunder.ThunderHalloweenModel;
import gtanks.battles.tanks.weapons.thunder.ThunderModel;
import gtanks.battles.tanks.weapons.twins.TwinsEntity;
import gtanks.battles.tanks.weapons.twins.TwinsModel;
import gtanks.logger.Logger;
import gtanks.logger.Type;
import gtanks.main.ServerException;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;

public class WeaponsFactory {
    private static final String[] WEAPON_FILES = {"turrets.json", "specialTurrets.json"};
    private static final String[] WIRE_KEYS = {"reload", "auto_aiming_down", "auto_aiming_up", "num_rays_down", "num_rays_up", "max_damage_radius", "min_damage_radius", "min_damage_percent", "has_wwd", "special_entity"};
    private static final HashMap<String, IEntity> weapons = new HashMap();
    private static final HashMap<String, WeaponWeakeningData> wwd = new HashMap();
    private static String jsonListWeapons = "{\"weapons\":[]}";

    public static IWeapon getWeapon(String turretId, BattlefieldPlayerController tank, BattlefieldModel battle) {
        String turret;
        return switch (turret = turretId.split("_m")[0]) {
            case "smoky", "smokyxt" ->
                new SmokyModel((SmokyEntity)WeaponsFactory.getEntity(turretId), WeaponsFactory.getWwd(turretId), battle, tank);
            case "twins", "twinsxt" ->
                new TwinsModel((TwinsEntity)WeaponsFactory.getEntity(turretId), WeaponsFactory.getWwd(turretId), tank, battle);
            case "railgun", "railgunxt" ->
                new RailgunModel((RailgunEntity)WeaponsFactory.getEntity(turretId), tank, battle);
            case "ricochet", "pumpkingun" ->
                new RicochetModel((RicochetEntity)WeaponsFactory.getEntity(turretId), battle, tank);
            case "thunder", "bfg" ->
                new ThunderModel((ThunderEntity)WeaponsFactory.getEntity(turretId), battle, tank);
            case "hwthunder" ->
                new ThunderHalloweenModel((ThunderEntity)WeaponsFactory.getEntity(turretId), battle, tank);
            case "flamethrower", "flamethrowerhw" ->
                new FlamethrowerModel((FlamethrowerEntity)WeaponsFactory.getEntity(turretId), battle, tank);
            case "frezee", "frezeeny" ->
                new FrezeeModel((FrezeeEntity)WeaponsFactory.getEntity(turretId), battle, tank);
            case "isida" ->
                new IsidaModel((IsidaEntity)WeaponsFactory.getEntity(turretId), tank, battle);
            case "isidahw" ->
                new IsidaTESTModel((IsidaEntity)WeaponsFactory.getEntity(turretId), tank, battle);
            case "snowman" ->
                new SnowmanModel((SnowmanEntity)WeaponsFactory.getEntity(turretId), WeaponsFactory.getWwd(turretId), tank, battle);
            case "shaft" ->
                new ShaftModel((ShaftEntity)WeaponsFactory.getEntity(turretId), WeaponsFactory.getWwd(turretId), battle, tank);
            default -> new RailgunModel((RailgunEntity)WeaponsFactory.getEntity("railgun_m0"), tank, battle);
        };
    }

    public static void init(String path2json) {
        weapons.clear();
        wwd.clear();
        Logger.log("Weapons Factory inited. Loading weapons...");
        try {
            JSONArray wire = new JSONArray();
            for (String fileName : WEAPON_FILES) {
                File file = new File(path2json, fileName);
                Logger.log("Loading " + fileName + "...");
                JSONObject root = (JSONObject)new JSONParser().parse(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8));
                for (Object itemObj : (JSONArray)root.get("items")) {
                    JSONObject item = (JSONObject)itemObj;
                    String family = (String)item.get("id");
                    JSONArray mods = (JSONArray)item.get("mods");
                    for (int m = 0; m < mods.size(); ++m) {
                        JSONObject mod = (JSONObject)mods.get(m);
                        wire.add(toWire(family + "_m" + m, mod));
                        if (!mod.containsKey("min_damage")) {
                            continue;
                        }
                        String id = family + "_m" + m;
                        weapons.put(id, buildEntity(family, id, mod));
                        WeaponWeakeningData weakening = buildWwd(family, mod);
                        if (weakening != null) {
                            wwd.put(id, weakening);
                        }
                    }
                }
            }
            JSONObject json = new JSONObject();
            json.put("weapons", wire);
            jsonListWeapons = json.toJSONString();
        } catch (Exception error) {
            error.printStackTrace();
            Logger.log(Type.ERROR, "Loading weapons failed. " + error.getMessage());
        }
    }

    private static JSONObject toWire(String id, JSONObject mod) {
        JSONObject wire = new JSONObject();
        wire.put("id", id);
        for (String key : WIRE_KEYS) {
            if (mod.containsKey(key)) {
                wire.put(key, mod.get(key));
            }
        }
        return wire;
    }

    private static IEntity buildEntity(String family, String id, JSONObject mod) throws ServerException {
        JSONObject se = mod.containsKey("special_entity") ? (JSONObject)mod.get("special_entity") : new JSONObject();
        ShotData shotData = new ShotData(id,
                dbl(mod.get("auto_aiming_down")),
                dbl(mod.get("auto_aiming_up")),
                (int)dbl(mod.get("num_rays_down")),
                (int)dbl(mod.get("num_rays_up")),
                (int)dbl(mod.get("reload")),
                flt(mod, "impactCoeff"),
                flt(mod, "kickback"),
                flt(mod, "turretRotationAccel"),
                flt(mod, "turretRotationSpeed"));
        switch (family) {
            case "smoky":
            case "smokyxt":
                return new SmokyEntity(shotData, flt(mod, "min_damage"), flt(mod, "max_damage"));
            case "flamethrower":
            case "flamethrowerhw":
                return new FlamethrowerEntity((int)dbl(se.get("target_detection_interval")), flt(se, "range"), flt(se, "cone_angle"), (int)dbl(se.get("heating_speed")), (int)dbl(se.get("cooling_speed")), (int)dbl(se.get("heat_limit")), shotData, flt(mod, "max_damage"), flt(mod, "min_damage"));
            case "twins":
            case "twinsxt":
                return new TwinsEntity(flt(se, "shot_range"), flt(se, "shot_speed"), flt(se, "shot_radius"), flt(mod, "min_damage"), flt(mod, "max_damage"), shotData);
            case "railgun":
            case "railgunxt":
                return new RailgunEntity(shotData, (int)dbl(mod.get("charingTime")), (int)dbl(mod.get("weakeningCoeff")), flt(mod, "min_damage"), flt(mod, "max_damage"));
            case "ricochet":
            case "pumpkingun":
                return new RicochetEntity(flt(se, "shotRadius"), flt(se, "shotSpeed"), (int)dbl(se.get("energyCapacity")), (int)dbl(se.get("energyPerShot")), flt(se, "energyRechargeSpeed"), flt(se, "shotDistance"), flt(mod, "min_damage"), flt(mod, "max_damage"), shotData);
            case "thunder":
            case "hwthunder":
            case "bfg":
                return new ThunderEntity(flt(se, "maxSplashDamageRadius"), flt(se, "minSplashDamageRadius"), flt(se, "minSplashDamagePercent"), flt(se, "impactForce"), shotData, flt(mod, "min_damage"), flt(mod, "max_damage"), buildWwd(family, mod));
            case "frezee":
            case "frezeeny":
                return new FrezeeEntity(flt(se, "damageAreaConeAngle"), flt(se, "damageAreaRange"), (int)dbl(se.get("energyCapacity")), (int)dbl(se.get("energyDischargeSpeed")), (int)dbl(se.get("energyRechargeSpeed")), (int)dbl(se.get("weaponTickMsec")), flt(mod, "coolingSpeed"), flt(mod, "min_damage"), flt(mod, "max_damage"), shotData);
            case "isida":
            case "isidahw":
                return new IsidaEntity((int)dbl(se.get("capacity")), (int)dbl(se.get("chargeRate")), (int)dbl(se.get("dischargeRate")), (int)dbl(se.get("tickPeriod")), flt(se, "coneAngle"), flt(mod, "lockAngleCos"), flt(se, "angle"), flt(mod, "maxAngleCos"), flt(se, "radius"), shotData, flt(mod, "min_damage"), flt(mod, "max_damage"));
            case "snowman":
                return new SnowmanEntity(flt(se, "shot_range"), flt(se, "shot_speed"), flt(se, "shot_radius"), flt(mod, "min_damage"), flt(mod, "max_damage"), flt(mod, "frezee_speed"), shotData);
            case "shaft":
                return new ShaftEntity(flt(mod, "min_damage"), flt(mod, "max_damage"), flt(mod, "fov_max_damage"), flt(se, "max_energy"), flt(se, "charge_rate"), flt(se, "discharge_rate"), flt(se, "elevation_angle_up"), flt(se, "elevation_angle_down"), flt(se, "vertical_targeting_speed"), flt(se, "horizontal_targeting_speed"), flt(se, "inital_fov"), flt(se, "minimum_fov"), flt(se, "shrubs_hiding_radius_min"), flt(se, "shrubs_hiding_radius_max"), flt(se, "impact_quick_shot"), shotData);
            default: {
                throw new ServerException("Unknown weapon family: " + family);
            }
        }
    }

    private static WeaponWeakeningData buildWwd(String family, JSONObject mod) {
        JSONObject se = mod.containsKey("special_entity") ? (JSONObject)mod.get("special_entity") : new JSONObject();
        switch (family) {
            case "thunder":
            case "hwthunder":
            case "bfg":
                // preserved from the old cfg parser: splash-key arg order (max, minRadius, minPercent)
                return new WeaponWeakeningData(dbl(se.get("maxSplashDamageRadius")), dbl(se.get("minSplashDamageRadius")), dbl(se.get("minSplashDamagePercent")));
            case "smoky":
            case "smokyxt":
            case "twins":
            case "twinsxt":
            case "ricochet":
            case "pumpkingun":
            case "snowman":
            case "shaft":
                return new WeaponWeakeningData(dbl(mod.get("max_damage_radius")), dbl(mod.get("min_damage_percent")), dbl(mod.get("min_damage_radius")));
            default:
                return null;
        }
    }

    public static WeaponWeakeningData getWwd(String id) {
        return wwd.get(id);
    }

    public static IEntity getEntity(String id) {
        return weapons.get(id);
    }

    public static String getJSONList() {
        return jsonListWeapons;
    }

    private static double dbl(Object value) {
        if (value instanceof Number) {
            return ((Number)value).doubleValue();
        }
        throw new IllegalArgumentException("Expected a number, got: " + value);
    }

    private static float flt(JSONObject source, String key) {
        return (float)dbl(source.get(key));
    }
}
