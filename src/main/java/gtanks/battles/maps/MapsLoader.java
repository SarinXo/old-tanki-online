/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.battles.maps;

import gtanks.battles.maps.IMapConfigItem;
import gtanks.battles.maps.Map;
import gtanks.battles.maps.parser.Parser;
import gtanks.battles.maps.parser.map.bonus.BonusRegion;
import gtanks.battles.maps.parser.map.bonus.BonusType;
import gtanks.battles.maps.parser.map.spawn.SpawnPosition;
import gtanks.battles.maps.parser.map.spawn.SpawnPositionType;
import gtanks.battles.maps.themes.MapThemeFactory;
import gtanks.battles.tanks.math.Vector3;
import gtanks.logger.Logger;
import gtanks.utils.ResourceUtils;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.xml.bind.JAXBException;
import org.apache.commons.codec.digest.DigestUtils;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.json.simple.parser.ParseException;

public class MapsLoader {
    public static HashMap<String, Map> maps = new HashMap();
    private static ArrayList<IMapConfigItem> configItems = new ArrayList();
    private static Parser parser;
    // Ленивый парсинг: на старте читаем только метаданные (178 XML / 210 МБ не парсим),
    // тяжёлый JAXB-парсинг карты выполняется один раз при первом создании боя на ней.
    private static final Set<String> parsedMaps = ConcurrentHashMap.newKeySet();

    public static void initFactoryMaps() {
        Logger.log("Maps Loader Factory inited. Loading maps metadata...");
        try {
            parser = new Parser();
        } catch (JAXBException var1) {
            var1.printStackTrace();
        }
        MapsLoader.loadConfig();
    }

    private static void loadConfig() {
        try {
            JSONParser mapsParser = new JSONParser();
            Object items = mapsParser.parse(new InputStreamReader(new FileInputStream(ResourceUtils.data("json/mapsConfig.json")), StandardCharsets.UTF_8));
            JSONObject obj = (JSONObject)items;
            JSONArray jarray = (JSONArray)obj.get("maps");
            for (Object objItem : jarray) {
                IMapConfigItem __item;
                JSONObject item = (JSONObject)objItem;
                String id = (String)item.get("id");
                String name = (String)item.get("name");
                String skyboxId = (String)item.get("skybox_id");
                Object ambientSoundId = item.get("ambient_sound_id");
                Object gameModeId = item.get("gamemode_id");
                int minRank = Integer.parseInt((String)item.get("min_rank"));
                int maxRank = Integer.parseInt((String)item.get("max_rank"));
                int maxPlayers = Integer.parseInt((String)item.get("max_players"));
                boolean tdm = (Boolean)item.get("tdm");
                boolean ctf = (Boolean)item.get("ctf");
                Object themeId = item.get("theme_id");
                IMapConfigItem iMapConfigItem = __item = ambientSoundId != null && gameModeId != null ? new IMapConfigItem(id, name, skyboxId, minRank, maxRank, maxPlayers, tdm, ctf, (String)ambientSoundId, (String)gameModeId) : new IMapConfigItem(id, name, skyboxId, minRank, maxRank, maxPlayers, tdm, ctf);
                if (themeId != null) {
                    __item.themeName = (String)themeId;
                }
                configItems.add(__item);
            }
            MapsLoader.createMapsWithMetadata();
        } catch (IOException | ParseException var19) {
            var19.printStackTrace();
        }
    }

    // Метаданные + md5 — дёшево. Тяжёлый JAXB-парсинг отложен до первого боя на карте.
    private static void createMapsWithMetadata() {
        File mapsDir = new File(ResourceUtils.data("maps"));
        for (IMapConfigItem temp : configItems) {
            File file = new File(mapsDir, temp.id + ".xml");
            if (!file.exists()) continue;
            Map map = new Map();
            map.name = temp.name;
            map.id = temp.id;
            map.skyboxId = temp.skyboxId;
            map.minRank = temp.minRank;
            map.maxRank = temp.maxRank;
            map.maxPlayers = temp.maxPlayers;
            map.tdm = temp.tdm;
            map.ctf = temp.ctf;
            map.mapTheme = temp.ambientSoundId != null && temp.gameMode != null ? MapThemeFactory.getMapTheme(temp.ambientSoundId, temp.gameMode) : MapThemeFactory.getDefaultMapTheme();
            map.themeId = temp.themeName;
            try {
                map.md5Hash = DigestUtils.md5Hex(new FileInputStream(file));
            } catch (IOException e) {
                e.printStackTrace();
            }
            maps.put(map.id, map);
        }
        Logger.log("Loaded maps metadata: " + maps.size() + " maps (XML parsed lazily on first use)");
    }

    // Точка входа: вместо MapsLoader.maps.get(id) — MapsLoader.getMap(id)
    public static Map getMap(String id) {
        Map map = maps.get(id);
        if (map == null) {
            return null;
        }
        MapsLoader.ensureParsed(map);
        return map;
    }

    private static void ensureParsed(Map map) {
        if (parsedMaps.contains(map.id)) {
            return;
        }
        // Парсим каждую карту отдельно: тяжёлый JAXB-парсинг одной карты
        // не должен блокировать создание боёв на других картах.
        synchronized (map) {
            if (parsedMaps.contains(map.id)) {
                return;
            }
            File file = new File(new File(ResourceUtils.data("maps")), map.id + ".xml");
            if (!file.exists()) {
                Logger.log("Map XML not found for " + map.id);
                parsedMaps.add(map.id);
                return;
            }
            try {
                MapsLoader.parseInto(map, file);
            } finally {
                // Помечаем карту разобранной даже при ошибке, чтобы не повторять
                // тяжёлый парсинг сломанного XML на каждый бой.
                parsedMaps.add(map.id);
            }
        }
    }

    private static void parseInto(Map map, File file) {
        Logger.log("Parsing map " + file.getName() + "...");
        gtanks.battles.maps.parser.map.Map parsedMap = null;
        try {
            parsedMap = parser.parseMap(file);
        } catch (JAXBException e) {
            e.printStackTrace();
            return;
        }
        for (SpawnPosition sp : parsedMap.getSpawnPositions()) {
            if (sp.getSpawnPositionType() == SpawnPositionType.NONE) {
                map.spawnPositonsDM.add(sp.getVector3());
            }
            if (sp.getSpawnPositionType() == SpawnPositionType.RED) {
                map.spawnPositonsRed.add(sp.getVector3());
            }
            if (sp.getSpawnPositionType() != SpawnPositionType.BLUE) continue;
            map.spawnPositonsBlue.add(sp.getVector3());
        }
        if (parsedMap.getBonusesRegion() != null) {
            for (BonusRegion br : parsedMap.getBonusesRegion()) {
                // Один серверный объект региона на все типы: регион с несколькими
                // bonus-type должен считаться одной точкой спавна.
                gtanks.battles.bonuses.BonusRegion serverRegion = br.toServerBonusRegion();
                for (BonusType type : br.getType()) {
                    if (type == BonusType.CRYSTALL) {
                        map.crystallsRegions.add(serverRegion);
                        continue;
                    }
                    if (type == BonusType.CRYSTALL_100) {
                        map.goldsRegions.add(serverRegion);
                        continue;
                    }
                    if (type == BonusType.ARMOR) {
                        map.armorsRegions.add(serverRegion);
                        continue;
                    }
                    if (type == BonusType.DAMAGE) {
                        map.damagesRegions.add(serverRegion);
                        continue;
                    }
                    if (type == BonusType.HEAL) {
                        map.healthsRegions.add(serverRegion);
                        continue;
                    }
                    if (type == BonusType.NITRO) {
                        map.nitrosRegions.add(serverRegion);
                    }
                }
            }
        }
        map.flagBluePosition = parsedMap.getPositionBlueFlag() != null ? parsedMap.getPositionBlueFlag().toVector3() : null;
        Vector3 vector3 = map.flagRedPosition = parsedMap.getPositionRedFlag() != null ? parsedMap.getPositionRedFlag().toVector3() : null;
        if (map.flagBluePosition != null) {
            Vector3 var10000 = map.flagBluePosition;
            var10000.z += 50.0f;
            var10000 = map.flagRedPosition;
            var10000.z += 50.0f;
        }
        if (parsedMap.getPoints() != null) {
            map.domKeypoints = parsedMap.getDOMKeypoints();
        }
    }

    private static IMapConfigItem getMapItem(String id) {
        for (IMapConfigItem item : configItems) {
            if (!item.id.equals(id)) continue;
            return item;
        }
        return null;
    }
}
