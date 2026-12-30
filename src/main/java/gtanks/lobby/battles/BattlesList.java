/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.lobby.battles;

import gtanks.battles.BattlefieldModel;
import gtanks.battles.BattlefieldPlayerController;
import gtanks.commands.Type;
import gtanks.json.JSONUtils;
import gtanks.lobby.battles.BattleInfo;
import gtanks.services.LobbysServices;
import gtanks.services.annotations.ServicesInject;
import gtanks.users.locations.UserLocation;
import gtanks.utils.StringUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

public class BattlesList {
    private static final List<BattleInfo> battles = new CopyOnWriteArrayList<BattleInfo>();
    private static final AtomicInteger countBattles = new AtomicInteger();
    @ServicesInject(target=LobbysServices.class)
    private static LobbysServices lobbysServices = LobbysServices.getInstance();
    private static volatile BattlefieldModel model;

    public static boolean tryCreateBatle(BattleInfo btl) {
        BattlefieldModel createdModel;
        synchronized (BattlesList.class) {
            btl.battleId = BattlesList.generateId(btl.name, btl.map.id);
            if (BattlesList.getBattleInfoById(btl.battleId) != null) {
                return false;
            }
            // Создаём модель до публикации в списке: клиенты не должны увидеть бой
            // с ещё не назначенной battleInfo.model.
            createdModel = new BattlefieldModel(btl);
            btl.model = createdModel;
            battles.add(btl);
        }
        lobbysServices.sendCommandToAllUsers(Type.LOBBY, UserLocation.BATTLESELECT, "create_battle", JSONUtils.parseBattleInfo(btl));
        return true;
    }

    public static void removeBattle(BattleInfo battle) {
        if (battle == null) {
            return;
        }
        BattlefieldModel modelToDestroy;
        synchronized (BattlesList.class) {
            if (!battles.remove(battle)) {
                return;
            }
            modelToDestroy = battle.model;
            battle.model = null;
        }
        lobbysServices.sendCommandToAllUsers(Type.LOBBY, UserLocation.BATTLESELECT, StringUtils.concatStrings("remove_battle", ";", battle.battleId));
        if (modelToDestroy != null) {
            List<BattlefieldPlayerController> snapshot = new ArrayList<BattlefieldPlayerController>();
            synchronized (modelToDestroy.getStateLock()) {
                if (modelToDestroy.players != null) {
                    snapshot.addAll(modelToDestroy.players.values());
                }
                modelToDestroy.destroy();
            }
            // Игроков выкидываем после destroy: новые подключения уже невозможны,
            // а lobby.battle будет корректно очищен без гонок с removeUser/destroy.
            for (BattlefieldPlayerController player : snapshot) {
                if (player == null || player.parentLobby == null) {
                    continue;
                }
                player.parentLobby.kick();
            }
        }
    }

    public static ArrayList<BattleInfo> getList() {
        return new ArrayList<BattleInfo>(battles);
    }

    private static String generateId(String gameName, String mapId) {
        String id = new Random().nextInt(50000) + "@" + gameName + "@#" + countBattles.getAndIncrement();
        return id;
    }

    public static BattleInfo getBattleInfoById(String id) {
        if (id == null) {
            return null;
        }
        for (BattleInfo battle : battles) {
            if (!id.equals(battle.battleId)) continue;
            return battle;
        }
        return null;
    }

    public static BattlefieldModel getModel() {
        return model;
    }

    public static BattlefieldModel setModel(BattlefieldModel model) {
        BattlesList.model = model;
        return model;
    }
}
