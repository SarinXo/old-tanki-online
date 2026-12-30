/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.system;

import gtanks.battles.BattlefieldModel;
import gtanks.battles.BattlefieldPlayerController;
import gtanks.battles.bonuses.BonusType;
import gtanks.battles.tanks.loaders.HullsFactory;
import gtanks.battles.tanks.loaders.WeaponsFactory;
import gtanks.lobby.LobbyManager;
import gtanks.lobby.battles.BattleInfo;
import gtanks.lobby.battles.BattlesList;
import gtanks.services.LobbysServices;
import gtanks.services.PromocodeService;
import gtanks.services.TanksServices;
import gtanks.utils.ResourceUtils;
import gtanks.logger.Logger;
import gtanks.logger.Type;
import gtanks.main.params.OnlineStats;
import gtanks.services.annotations.ServicesInject;
import gtanks.system.restart.ServerRestartService;
import java.util.Scanner;

public class SystemConsoleHandler
extends Thread {
    private static final SystemConsoleHandler instance = new SystemConsoleHandler();
    @ServicesInject(target=ServerRestartService.class)
    private static ServerRestartService serverRestartService = ServerRestartService.inject();
    @ServicesInject(target= PromocodeService.class)
    private final PromocodeService promocodeService = PromocodeService.instance();

    public static SystemConsoleHandler getInstance() {
        return instance;
    }

    private SystemConsoleHandler() {
        this.setName("SystemConsoleHandler thread");
    }

    private void onCommand(String input) {
        String trimmed = input.trim().replace("/", "").trim();
        if (trimmed.isEmpty()) {
            return;
        }
        String[] spaceSplit = trimmed.split("\\s+");
        switch (spaceSplit[0]) {
            case "rf": {
                Logger.log(Type.WARNING, "Attention! The factories of weapons and hulls is reloaded!");
                WeaponsFactory.init(ResourceUtils.data("config/equipment/weapons"));
                HullsFactory.init(ResourceUtils.data("config/equipment/hulls"));
                this.promocodeService.loadPromoCodes();
                break;
            }
            case "help": {
                System.out.println(this.getHelpString());
                break;
            }
            case "online": {
                System.out.println(this.getOnlineInfoString());
                break;
            }
            case "restart": {
                serverRestartService.restart();
                break;
            }
            case "setcry": {
                if (spaceSplit.length != 3) {
                    System.out.println("Usage: setcry <nickname> <value>");
                    break;
                }
                try {
                    int value = Integer.parseInt(spaceSplit[2]);
                    System.out.println(TanksServices.getInstance().setCrystall(spaceSplit[1], value));
                } catch (NumberFormatException ex) {
                    System.out.println("Usage: setcry <nickname> <value> (value must be an integer)");
                }
                break;
            }
            case "spawngold": {
                this.handleSpawnBonus(spaceSplit, BonusType.GOLD, "gold");
                break;
            }
            case "spawncry": {
                this.handleSpawnBonus(spaceSplit, BonusType.CRYSTALL, "crystal");
                break;
            }
        }
    }

    private void handleSpawnBonus(String[] args, BonusType type, String name) {
        String usage = "Usage: " + args[0] + " [count] | " + args[0] + " <nickname> [count] (count 1..100)";
        String nickname = null;
        int count = 1;
        if (args.length == 2) {
            Integer parsed = tryParseInt(args[1]);
            if (parsed != null) {
                count = parsed;
            } else {
                nickname = args[1];
            }
        } else if (args.length == 3) {
            nickname = args[1];
            Integer parsed = tryParseInt(args[2]);
            if (parsed == null) {
                System.out.println(usage);
                return;
            }
            count = parsed;
        } else if (args.length > 3) {
            System.out.println(usage);
            return;
        }
        if (count < 1 || count > 100) {
            System.out.println(usage);
            return;
        }
        if (nickname != null) {
            LobbyManager lobby = LobbysServices.getInstance().getLobbyByNick(nickname);
            if (lobby == null) {
                System.out.println("Player not found: " + nickname);
                return;
            }
            BattlefieldPlayerController controller = lobby.battle;
            if (controller == null || controller.battle == null || controller.battle.isDestroyed()) {
                System.out.println("Player is not in battle: " + nickname);
                return;
            }
            int spawned = this.spawnBonusInBattle(controller.battle, type, count);
            System.out.println("Spawned " + spawned + "/" + count + " " + name + " in battle of " + nickname + ".");
            return;
        }
        int battlesWithPlayers = 0;
        int spawnedBattles = 0;
        int spawnedTotal = 0;
        for (BattleInfo battleInfo : BattlesList.getList()) {
            BattlefieldModel model = battleInfo.model;
            if (model == null || model.isDestroyed() || model.players == null || model.players.size() == 0) {
                continue;
            }
            ++battlesWithPlayers;
            int spawned = this.spawnBonusInBattle(model, type, count);
            if (spawned > 0) {
                ++spawnedBattles;
                spawnedTotal += spawned;
            }
        }
        if (battlesWithPlayers == 0) {
            System.out.println("No active battles with players.");
        } else {
            System.out.println("Spawned " + spawnedTotal + " " + name + " in " + spawnedBattles + "/" + battlesWithPlayers + " active battle(s).");
        }
    }

    private int spawnBonusInBattle(BattlefieldModel model, BonusType type, int count) {
        if (model == null || model.isDestroyed() || model.bonusesSpawnService == null) {
            return 0;
        }
        if (type == BonusType.GOLD) {
            return model.bonusesSpawnService.spawnGoldBoxes(count);
        }
        int spawned = 0;
        for (int i = 0; i < count; ++i) {
            if (model.isDestroyed() || !model.bonusesSpawnService.spawnBonus(type)) {
                break;
            }
            ++spawned;
        }
        return spawned;
    }

    private static Integer tryParseInt(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String getOnlineInfoString() {
        return "\n Total online: " + OnlineStats.getOnline() + "\n Max online: " + OnlineStats.getMaxOnline() + "\n";
    }

    private String getHelpString() {
        return "rf - reload item's factories.\n"
                + "online - print current online.\n"
                + "restart - restart the server.\n"
                + "setcry <nickname> <value> - set player's crystals.\n"
                + "spawngold [count] | spawngold <nickname> [count] - spawn gold box(es) in battles with players or in player's battle.\n"
                + "spawncry [count] | spawncry <nickname> [count] - spawn crystal box(es) in battles with players or in player's battle.";
    }

    @Override
    public void run() {
        Throwable t = null;
        try {
            Scanner scn = new Scanner(System.in);
            try {
                String input = "";
                while (true) {
                    input = scn.nextLine();
                    this.onCommand(input);
                }
            } catch (Throwable throwable) {
                if (scn != null) {
                    scn.close();
                }
                throw throwable;
            }
        } catch (Throwable throwable) {
            if (t == null) {
                Throwable t2;
                t = t2 = null;
            } else {
                Throwable t2 = null;
                if (t != t2) {
                    t.addSuppressed(t2);
                }
            }
            throw throwable;
        }
    }
}

