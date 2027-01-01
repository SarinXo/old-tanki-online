package gtanks.battles.tanks.loaders;

import gtanks.battles.tanks.hulls.Hull;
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

public class HullsFactory {
    private static final String[] HULL_FILES = {"hulls.json", "specialHulls.json"};
    private static final HashMap<String, Hull> hulls = new HashMap();

    public static void init(String path2json) {
        hulls.clear();
        Logger.log("Hulls Factory inited. Loading hulls...");
        try {
            for (String fileName : HULL_FILES) {
                File file = new File(path2json, fileName);
                Logger.log("Loading " + fileName + "...");
                JSONObject root = (JSONObject)new JSONParser().parse(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8));
                for (Object itemObj : (JSONArray)root.get("items")) {
                    JSONObject item = (JSONObject)itemObj;
                    String family = (String)item.get("id");
                    JSONArray mods = (JSONArray)item.get("mods");
                    for (int m = 0; m < mods.size(); ++m) {
                        JSONObject mod = (JSONObject)mods.get(m);
                        Hull hull = new Hull(HullsFactory.flt(mod, "mass"), HullsFactory.flt(mod, "power"), HullsFactory.flt(mod, "speed"), HullsFactory.flt(mod, "turn_speed"), HullsFactory.flt(mod, "hp"));
                        hulls.put(family + "_m" + m, hull);
                    }
                }
            }
        }
        catch (Exception error) {
            error.printStackTrace();
            Logger.log(Type.ERROR, "Loading hulls failed. " + error.getMessage());
        }
    }

    public static Hull getHull(String id) {
        Hull hull = hulls.get(id);
        if (hull == null) {
            new ServerException("Hull with id " + id + " is null!");
            return null;
        }
        return hull;
    }

    private static double dbl(Object value) {
        if (value instanceof Number) {
            return ((Number)value).doubleValue();
        }
        throw new IllegalArgumentException("Expected a number, got: " + value);
    }

    private static float flt(JSONObject source, String key) {
        return (float)HullsFactory.dbl(source.get(key));
    }
}
