package gtanks.services;

import gtanks.battles.BattlefieldModel;
import gtanks.battles.BattlefieldPlayerController;
import gtanks.battles.tanks.statistic.PlayerStatistic;
import gtanks.collections.FastHashMap;
import gtanks.commands.Type;
import gtanks.json.JSONUtils;
import gtanks.lobby.LobbyManager;
import gtanks.lobby.battles.BattleInfo;
import gtanks.lobby.chat.ChatModel;
import gtanks.services.LobbysServices;
import gtanks.services.annotations.ServicesInject;
import gtanks.system.quartz.QuartzService;
import gtanks.system.quartz.TimeType;
import gtanks.system.quartz.impl.QuartzServiceImpl;
import gtanks.users.User;
import gtanks.users.locations.UserLocation;
import gtanks.utils.StringUtils;
import java.util.ArrayList;
import java.util.List;

public class AutoEntryServices {
    private static final AutoEntryServices instance = new AutoEntryServices();
    private static final String QUARTZ_NAME = "AutoEntryServices GC";
    private static final String QUARTZ_GROUP = "runner";
    @ServicesInject(target=QuartzService.class)
    private final QuartzService quartzService = QuartzServiceImpl.inject();
    @ServicesInject(target=ChatModel.class)
    private final ChatModel chatLobby = ChatModel.getInstance();
    @ServicesInject(target=LobbysServices.class)
    private final LobbysServices lobbysServices = LobbysServices.getInstance();
    public FastHashMap<String, Data> playersForAutoEntry = new FastHashMap();

    private AutoEntryServices() {
        this.quartzService.addJobInterval(QUARTZ_NAME, QUARTZ_GROUP, this::cleanupExpired, TimeType.SEC, 30L);
    }

    private void cleanupExpired() {
        long currentTime = System.currentTimeMillis();
        for (Data data : new ArrayList<Data>(this.playersForAutoEntry.values())) {
            if (data == null || data.userId == null || currentTime - data.createdTime < 120000L) {
                continue;
            }
            BattlefieldModel battle = data.battle;
            if (battle == null || battle.isDestroyed() || battle.battleInfo == null) {
                this.playersForAutoEntry.remove(data.userId, data);
                continue;
            }
            boolean team;
            synchronized (battle.getStateLock()) {
                if (battle.isDestroyed() || battle.battleInfo == null) {
                    this.playersForAutoEntry.remove(data.userId, data);
                    continue;
                }
                team = battle.battleInfo.team;
            }
            this.removePlayer(battle, data.userId, data.teamType, team);
        }
    }

    public void removePlayer(String userId) {
        if (userId != null) {
            this.playersForAutoEntry.remove(userId);
        }
    }

    public boolean removePlayer(BattlefieldModel data, String userId, String teamType, boolean team) {
        if (userId == null) {
            return false;
        }
        Data existing = this.playersForAutoEntry.get(userId);
        if (existing == null) {
            return false;
        }
        if (data == null) {
            this.playersForAutoEntry.remove(userId, existing);
            return true;
        }
        synchronized (data.getStateLock()) {
            if (this.playersForAutoEntry.get(userId) != existing) {
                return false;
            }
            if (existing.battle != data) {
                return false;
            }
            this.playersForAutoEntry.remove(userId, existing);
            if (data.isDestroyed() || data.battleInfo == null) {
                return true;
            }
            BattleInfo battleInfo = data.battleInfo;
            this.lobbysServices.sendCommandToAllUsers(Type.LOBBY, UserLocation.BATTLESELECT, "remove_player_from_battle", JSONUtils.parseRemovePlayerComand(userId, battleInfo.battleId));
            if (!battleInfo.team) {
                if (battleInfo.countPeople > 0) {
                    --battleInfo.countPeople;
                }
                this.lobbysServices.sendCommandToAllUsers(Type.LOBBY, UserLocation.BATTLESELECT, StringUtils.concatStrings("update_count_users_in_dm_battle", ";", battleInfo.battleId, ";", String.valueOf(battleInfo.countPeople)));
            } else {
                if ("RED".equals(teamType)) {
                    if (battleInfo.redPeople > 0) {
                        --battleInfo.redPeople;
                    }
                } else if (battleInfo.bluePeople > 0) {
                    --battleInfo.bluePeople;
                }
                this.lobbysServices.sendCommandToAllUsers(Type.LOBBY, UserLocation.BATTLESELECT, "update_count_users_in_team_battle", JSONUtils.parseUpdateCoundPeoplesCommand(battleInfo));
            }
            return true;
        }
    }

    public void prepareToEnter(LobbyManager lobby) {
        if (lobby == null || lobby.getLocalUser() == null) {
            return;
        }
        String nickname = lobby.getLocalUser().getNickname();
        Data data = this.playersForAutoEntry.get(nickname);
        if (data == null) {
            this.transmitToLobby(lobby);
            return;
        }
        BattlefieldModel bModel = data.battle;
        if (bModel == null) {
            this.playersForAutoEntry.remove(nickname, data);
            this.transmitToLobby(lobby);
            return;
        }
        boolean prepared = false;
        synchronized (bModel.getStateLock()) {
            if (this.playersForAutoEntry.get(nickname) == data
                    && !bModel.isDestroyed()
                    && bModel.players != null
                    && bModel.battleInfo != null) {
                this.playersForAutoEntry.remove(nickname, data);
                PlayerStatistic statistic = data.statistic;
                BattleInfo battleInfo = bModel.battleInfo;
                lobby.getLocalUser().setUserLocation(UserLocation.BATTLE);
                lobby.battle = new BattlefieldPlayerController(lobby, bModel, data.teamType);
                lobby.battle.statistic = statistic;
                lobby.disconnectListener.addListener(lobby.battle);
                lobby.send(Type.BATTLE, "init_battle_model", JSONUtils.parseBattleModelInfo(battleInfo, false));
                prepared = true;
            } else {
                this.playersForAutoEntry.remove(nickname, data);
            }
        }
        if (!prepared) {
            this.transmitToLobby(lobby);
        }
    }

    private void transmitToLobby(LobbyManager lobby) {
        lobby.send(Type.GARAGE, "init_garage_items", JSONUtils.parseGarageUser(lobby.getLocalUser()));
        lobby.send(Type.GARAGE, "init_market", JSONUtils.parseMarketItems(lobby.getLocalUser()));
        lobby.send(Type.LOBBY_CHAT, "init_chat");
        lobby.send(Type.LOBBY_CHAT, "init_messages", JSONUtils.parseChatLobbyMessages(this.chatLobby.getMessages()));
    }

    public boolean needEnterToBattle(User user) {
        return user != null && this.playersForAutoEntry.get(user.getNickname()) != null;
    }

    public void userExit(BattlefieldPlayerController player) {
        if (player == null || player.parentLobby == null || player.parentLobby.getLocalUser() == null
                || player.battle == null || player.statistic == null) {
            return;
        }
        BattlefieldModel battle = player.battle;
        String nickname = player.getUser().getNickname();
        synchronized (battle.getStateLock()) {
            if (battle.isDestroyed() || battle.battleInfo == null || player.tank == null) {
                return;
            }
            Data data = new Data(this, this);
            data.battle = battle;
            data.statistic = player.statistic;
            data.createdTime = System.currentTimeMillis();
            data.teamType = player.playerTeamType;
            data.userId = nickname;
            this.playersForAutoEntry.put(nickname, data);
        }
    }

    public List<Data> getPlayersByBattle(BattlefieldModel battle) {
        ArrayList<Data> players = new ArrayList<Data>();
        if (battle == null) {
            return players;
        }
        for (Data data : new ArrayList<Data>(this.playersForAutoEntry.values())) {
            if (data == null || data.battle == null || data.battle != battle) continue;
            players.add(data);
        }
        return players;
    }

    public void battleRestarted(BattlefieldModel battle) {
        if (battle == null) {
            return;
        }
        synchronized (battle.getStateLock()) {
            if (battle.isDestroyed()) {
                return;
            }
            for (Data data : new ArrayList<Data>(this.playersForAutoEntry.values())) {
                if (data == null || data.battle == null || data.battle != battle || data.statistic == null) continue;
                data.statistic.clear();
            }
        }
    }

    public void battleDisposed(BattlefieldModel battle) {
        if (battle == null) {
            return;
        }
        for (Data data : new ArrayList<Data>(this.playersForAutoEntry.values())) {
            if (data == null || data.userId == null || data.battle == null || data.battle != battle) continue;
            this.playersForAutoEntry.remove(data.userId, data);
            data.battle = null;
        }
    }

    public static AutoEntryServices instance() {
        return instance;
    }

    public class Data {
        public BattlefieldModel battle;
        public PlayerStatistic statistic;
        public String teamType;
        public long createdTime;
        public String userId;

        public Data(AutoEntryServices this$0, AutoEntryServices this$02) {
        }
    }
}
