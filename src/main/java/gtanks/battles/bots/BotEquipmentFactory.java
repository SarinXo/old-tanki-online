package gtanks.battles.bots;

import gtanks.users.garage.Garage;
import gtanks.users.garage.GarageItemsLoader;
import gtanks.users.garage.enums.ItemType;
import gtanks.users.garage.items.Item;
import gtanks.users.garage.items.modification.ModificationInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Выбирает обычную технику и модификации, доступные боту по рангу.
 */
public final class BotEquipmentFactory {

    private static final Random RANDOM = new Random();

    private BotEquipmentFactory() {
    }

    public static Garage createGarage(String userId, int rank) {
        Garage garage = new Garage();
        garage.items.clear();
        garage.mountTurret = null;
        garage.mountHull = null;
        garage.mountColormap = null;
        garage.setUserId(userId);

        Item turret = pick(ItemType.WEAPON, rank);
        Item hull = pick(ItemType.ARMOR, rank);
        Item colormap = pick(ItemType.COLOR, rank);

        if (turret == null || hull == null || colormap == null) {
            // На случай некорректных/пустых конфигов. Берём дефолтный гараж.
            Garage fallback = new Garage();
            fallback.setUserId(userId);
            fallback.parseJSONData();
            return fallback;
        }

        garage.items.add(turret);
        garage.items.add(hull);
        garage.items.add(colormap);
        garage.mountItem(turret.id + "_m" + turret.modificationIndex);
        garage.mountItem(hull.id + "_m" + hull.modificationIndex);
        garage.mountItem(colormap.id + "_m" + colormap.modificationIndex);
        garage.parseJSONData();
        return garage;
    }

    private static Item pick(ItemType type, int rank) {
        List<Item> candidates = new ArrayList<>();
        for (Item item : GarageItemsLoader.items.values()) {
            if (item == null || item.itemType != type || item.specialItem) {
                continue;
            }
            if (item.rankId > rank) {
                continue;
            }
            if (type != ItemType.COLOR && allowedModifications(item, rank).isEmpty()) {
                continue;
            }
            candidates.add(item);
        }
        if (candidates.isEmpty()) {
            return null;
        }

        Item base = candidates.get(RANDOM.nextInt(candidates.size())).clone();
        int modificationIndex = type == ItemType.COLOR
                ? 0
                : allowedModifications(base, rank).get(RANDOM.nextInt(allowedModifications(base, rank).size()));
        base.modificationIndex = modificationIndex;

        ModificationInfo next = base.modifications[Math.min(modificationIndex + 1, 3)];
        base.nextRankId = next.rank;
        base.nextPrice = next.price;
        base.nextProperty = next.propertys;
        return base;
    }

    private static List<Integer> allowedModifications(Item item, int rank) {
        List<Integer> result = new ArrayList<>();
        if (item.modifications == null) {
            return result;
        }
        for (int i = 0; i < item.modifications.length; ++i) {
            ModificationInfo modification = item.modifications[i];
            if (modification != null && modification.rank <= rank) {
                result.add(i);
            }
        }
        return result;
    }
}
