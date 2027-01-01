/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.battles;

import gtanks.battles.BattlefieldPlayerController;
import gtanks.battles.BotDamageHandler;
import gtanks.battles.TankKillModel;
import gtanks.battles.anticheats.AnticheatModel;
import gtanks.battles.bonuses.Bonus;
import gtanks.battles.bonuses.BonusesSpawnService;
import gtanks.battles.bonuses.model.BonusTakeModel;
import gtanks.battles.chat.BattlefieldChatModel;
import gtanks.battles.ctf.CTFModel;
import gtanks.battles.ctf.flags.FlagState;
import gtanks.battles.dom.DominationModel;
import gtanks.battles.dom.DominationPoint;
import gtanks.battles.effects.model.EffectsVisualizationModel;
import gtanks.battles.managers.SpawnManager;
import gtanks.battles.maps.MapChecksumModel;
import gtanks.battles.mines.model.BattleMinesModel;
import gtanks.battles.spectator.SpectatorController;
import gtanks.battles.spectator.SpectatorModel;
import gtanks.battles.tanks.Tank;
import gtanks.battles.tanks.math.Vector3;
import gtanks.battles.tanks.statistic.PlayersStatisticModel;
import gtanks.battles.timer.bonuses.BonusesScheduler;
import gtanks.battles.timer.runtime.TankRespawnScheduler;
import gtanks.collections.FastHashMap;
import gtanks.commands.Type;
import gtanks.json.JSONUtils;
import gtanks.lobby.battles.BattleInfo;
import gtanks.lobby.battles.BattlesList;
import gtanks.logger.Logger;
import gtanks.services.AutoEntryServices;
import gtanks.services.TanksServices;
import gtanks.services.annotations.ServicesInject;
import gtanks.system.BattlesGC;
import gtanks.system.quartz.QuartzService;
import gtanks.system.quartz.TimeType;
import gtanks.system.quartz.impl.QuartzServiceImpl;
import gtanks.utils.ResourceUtils;
import gtanks.utils.StringUtils;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.concurrent.ConcurrentHashMap;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;

public class BattlefieldModel {
    public static final String QUARTZ_GROUP = BattlefieldModel.class.getName();
    private static final long AUTO_ACTIVATION_DELAY_MS = 4000L;
    public final String QUARTZ_NAME;
    public final String QUARTZ_RESTART_NAME;
    @ServicesInject(target=QuartzService.class)
    private final QuartzService quartzService = QuartzServiceImpl.inject();
    @ServicesInject(target=AutoEntryServices.class)
    private final AutoEntryServices autoEntryServices = AutoEntryServices.instance();
    @ServicesInject(target=TanksServices.class)
    private TanksServices tanksServices = TanksServices.getInstance();
    public FastHashMap<String, BattlefieldPlayerController> players;
    public ConcurrentHashMap<String, Bonus> activeBonuses;
    public BattleInfo battleInfo;
    public int incration = 0;
    public boolean battleFinish = false;
    private long endBattleTime = 0L;
    private final JSONParser jsonParser = new JSONParser();
    public PlayersStatisticModel statistics;
    public TankKillModel tanksKillModel;
    public BotDamageHandler botkill;
    public CTFModel ctfModel;
    public DominationModel domModel;
    public BattlefieldChatModel chatModel;
    public BonusesSpawnService bonusesSpawnService;
    public SpectatorModel spectatorModel;
    public EffectsVisualizationModel effectsModel;
    public BonusTakeModel bonusTakeModel;
    public BattleMinesModel battleMinesModel;
    public MapChecksumModel mapChecksumModel;
    // Все изменения состояния танков и боевые рассылки должны идти под этим lock,
    // иначе init_tank может быть отправлен с устаревшим state после activate_tank/spawn.
    private final Object stateLock = new Object();
    private volatile boolean destroyed = false;

    public Object getStateLock() {
        return this.stateLock;
    }

    public boolean isDestroyed() {
        return this.destroyed;
    }

    public BattlefieldModel(BattleInfo battleInfo) {
        this.battleInfo = battleInfo;
        this.statistics = new PlayersStatisticModel(this);
        this.tanksKillModel = new TankKillModel(this);
        this.botkill = new BotDamageHandler(this, 1000);
        this.chatModel = new BattlefieldChatModel(this);
        this.spectatorModel = new SpectatorModel(this);
        this.effectsModel = new EffectsVisualizationModel(this);
        this.bonusTakeModel = new BonusTakeModel(this);
        this.battleMinesModel = new BattleMinesModel(this);
        this.mapChecksumModel = new MapChecksumModel(this);
        this.QUARTZ_NAME = "TimeBattle " + this.hashCode() + " battle=" + battleInfo.battleId;
        this.QUARTZ_RESTART_NAME = "RestartBattle  battle=" + battleInfo.battleId;
        if (battleInfo.time > 0) {
            this.startTimeBattle();
        }
        if (battleInfo.battleType.equals("CTF")) {
            this.ctfModel = new CTFModel(this);
        }
        if (battleInfo.battleType.equals("DOM")) {
            this.domModel = new DominationModel(this);
        }
        this.players = new FastHashMap();
        this.activeBonuses = new ConcurrentHashMap<String, Bonus>();
        this.bonusesSpawnService = new BonusesSpawnService(this);
        this.bonusesSpawnService.start();
        BattlesGC.addBattleForRemove(this);
    }

    private void startTimeBattle() {
        this.endBattleTime = System.currentTimeMillis() + (long)(this.battleInfo.time * 1000);
        this.quartzService.addJob(this.QUARTZ_NAME, QUARTZ_GROUP, () -> this.tanksKillModel.restartBattle(true), TimeType.SEC, this.battleInfo.time);
    }

    public void sendTableMessageToPlayers(String msg) {
        this.sendToAllPlayers(Type.BATTLE, "show_warning_table", msg);
    }

    public void battleRestart() {
        synchronized (this.stateLock) {
            if (this.destroyed || this.battleInfo == null || this.players == null) {
                return;
            }
            if (this.battleInfo.team) {
                this.sendToAllPlayers(Type.BATTLE, "change_team_scores", "RED", String.valueOf(this.battleInfo.scoreRed));
                this.sendToAllPlayers(Type.BATTLE, "change_team_scores", "BLUE", String.valueOf(this.battleInfo.scoreBlue));
            }
            this.battleFinish = false;
            for (BattlefieldPlayerController player : this.players.values()) {
                if (player == null) continue;
                player.statistic.clear();
                player.clearEffects();
                this.respawnPlayer(player, false);
            }
            long currentTimeMillis = System.currentTimeMillis();
            int prepareTimeLeft = (int)((currentTimeMillis + (long)(this.battleInfo.time * 1000) - currentTimeMillis) / 1000L);
            this.sendToAllPlayers(Type.BATTLE, "battle_restart", String.valueOf(prepareTimeLeft));
            this.autoEntryServices.battleRestarted(this);
            if (this.battleInfo.time > 0) {
                this.startTimeBattle();
            }
        }
    }

    public void battleFinish() {
        synchronized (this.stateLock) {
            if (this.players == null || this.battleInfo == null || this.destroyed) {
                return;
            }
            this.battleFinish = true;
            if (this.activeBonuses != null) {
                this.activeBonuses.clear();
            }
            if (this.battleInfo.battleType.equals("CTF")) {
                if (this.ctfModel.getBlueFlag().state == FlagState.TAKEN_BY && this.ctfModel.getBlueFlag().owner != null) {
                    this.ctfModel.getBlueFlag().owner.flag = null;
                    this.ctfModel.getBlueFlag().owner = null;
                }
                if (this.ctfModel.getRedFlag().state == FlagState.TAKEN_BY && this.ctfModel.getRedFlag().owner != null) {
                    this.ctfModel.getRedFlag().owner.flag = null;
                    this.ctfModel.getRedFlag().owner = null;
                }
            }
            this.bonusesSpawnService.battleFinished();
            this.tanksKillModel.setBattleFund(0);
            this.battleInfo.scoreBlue = 0;
            this.battleInfo.scoreRed = 0;
            for (BattlefieldPlayerController player : this.players.values()) {
                if (player == null) continue;
                TankRespawnScheduler.cancelRespawn(player);
                TankRespawnScheduler.cancelActivation(player);
                player.tankSpawned = false;
            }
            this.autoEntryServices.battleRestarted(this);
        }
    }

    public int getTimeLeft() {
        return (int)((this.endBattleTime - System.currentTimeMillis()) / 1000L);
    }

    public void fire(BattlefieldPlayerController tank, String json) {
        this.sendToAllPlayers(tank, Type.BATTLE, "fire", tank.tank.id, json);
    }

    public void quickFire(BattlefieldPlayerController tank, String json) {
        this.sendToAllPlayers(tank, Type.BATTLE, "shaft_quick_shot", tank.tank.id, json);
    }

    public void startFire(BattlefieldPlayerController tank) {
        this.sendToAllPlayers(tank, Type.BATTLE, "start_fire", tank.tank.id);
    }

    public void stopFire(BattlefieldPlayerController tank) {
        this.sendToAllPlayers(tank, Type.BATTLE, "stop_fire", tank.tank.id);
    }

    public void onTakeBonus(BattlefieldPlayerController controller, String json) {
        synchronized (this.stateLock) {
            if (this.activeBonuses == null || this.battleInfo == null || this.destroyed) {
                return;
            }
            try {
                JSONObject obj = (JSONObject)this.jsonParser.parse(json);
                JSONObject posObj = (JSONObject)obj.get("real_tank_position");
                String bonusId = (String)obj.get("bonus_id");
                Vector3 realPosTank = new Vector3((float)((Double)posObj.get("x")).doubleValue(), (float)((Double)posObj.get("y")).doubleValue(), (float)((Double)posObj.get("z")).doubleValue());
                Bonus bonus = this.activeBonuses.get(bonusId);
                if (bonus == null) {
                    return;
                }
                if (this.bonusTakeModel.onTakeBonus(bonus, controller)) {
                    this.sendToAllPlayers(Type.BATTLE, "take_bonus_by", bonusId);
                    this.activeBonuses.remove(bonusId);
                }
            } catch (Exception ex) {
                ex.printStackTrace();
            }
        }
    }

    public boolean spawnBonus(Bonus bonus, int inc, int disappearingTime) {
        synchronized (this.stateLock) {
            if (bonus == null || this.activeBonuses == null || this.battleInfo == null || this.destroyed) {
                return false;
            }
            if (bonus.position == null || bonus.position.x == 0.0f && bonus.position.y == 0.0f && bonus.position.z == 0.0f) {
                return false;
            }
            if (bonus.region != null) {
                for (Bonus active : this.activeBonuses.values()) {
                    if (active != null && active.region != null
                            && (active.region == bonus.region || active.region.intersects(bonus.region))) {
                        return false;
                    }
                }
            }
            String id = StringUtils.concatStrings(bonus.type.toString(), "_", String.valueOf(inc));
            this.activeBonuses.put(id, bonus);
            BonusesScheduler.runRemoveTask(this, id, disappearingTime);
            this.sendToAllPlayers(Type.BATTLE, "spawn_bonus", JSONUtils.parseBonusInfo(bonus, inc, disappearingTime));
            return true;
        }
    }

    public void suicide(BattlefieldPlayerController controller) {
        synchronized (this.stateLock) {
            if (controller == null || controller.tank == null || controller.battle != this
                    || this.players == null || this.battleInfo == null || this.destroyed) {
                return;
            }
            if ("active".equals(controller.tank.state)) {
                this.respawnPlayer(controller, true);
            }
        }
    }

    public void respawnPlayer(BattlefieldPlayerController controller, boolean kill) {
        synchronized (this.stateLock) {
            if (this.battleFinish || this.players == null || this.battleInfo == null || this.destroyed
                    || controller == null || controller.tank == null) {
                return;
            }
            TankRespawnScheduler.cancelActivation(controller);
            controller.tankSpawned = false;
            ++controller.spawnGeneration;
            controller.send(Type.BATTLE, "local_user_killed");
            this.battleMinesModel.playerDied(controller);
            if (kill) {
                controller.clearEffects();
                this.sendToAllPlayers(Type.BATTLE, "kill_tank", controller.tank.id, "suicide");
                controller.statistic.addDeaths();
                controller.getUser().setDeaths(controller.getUser().getDeaths() + 1);
                this.tanksServices.updateRatingData(controller.parentLobby);
                this.statistics.changeStatistic(controller);
                if (this.ctfModel != null && controller.flag != null) {
                    this.ctfModel.dropFlag(controller, controller.tank.position);
                }
            }
            controller.tank.state = "suicide";
            TankRespawnScheduler.startRespawn(controller, false);
        }
    }

    public void moveTank(BattlefieldPlayerController controller) {
        synchronized (this.stateLock) {
            String json = JSONUtils.parseMoveCommand(controller);
            this.sendToAllPlayers(controller, Type.BATTLE, "move", json);
        }
    }

    public void spawnPlayer(BattlefieldPlayerController controller) {
        synchronized (this.stateLock) {
            if (this.battleFinish) {
                return;
            }
            TankRespawnScheduler.startRespawn(controller, true);
        }
    }

    public void setupTank(BattlefieldPlayerController controller) {
        controller.tank.id = controller.parentLobby.getLocalUser().getNickname();
    }

    public void addPlayer(BattlefieldPlayerController controller) {
        synchronized (this.stateLock) {
            if (this.destroyed || this.players == null || this.battleInfo == null || controller == null || controller.tank == null) {
                return;
            }
            this.setupTank(controller);
            this.players.put(controller.tank.id, controller);
            ++this.incration;
            BattlesGC.cancelRemoving(this);
        }
    }

    public void removeUser(BattlefieldPlayerController controller, boolean cache) {
        synchronized (this.stateLock) {
            if (this.players == null || this.battleInfo == null || controller == null || controller.tank == null) {
                return;
            }
            TankRespawnScheduler.cancelRespawn(controller);
            TankRespawnScheduler.cancelActivation(controller);
            controller.tankSpawned = false;
            ++controller.spawnGeneration;
            controller.clearEffects();
            this.battleMinesModel.playerDied(controller);
            this.players.remove(controller.parentLobby.getLocalUser().getNickname(), controller);
            if (!cache) {
                BattleInfo battleInfo = BattlesList.getBattleInfoById(this.battleInfo.battleId);
                if (battleInfo != null) {
                    if (!this.battleInfo.team) {
                        --battleInfo.countPeople;
                    } else if (controller.playerTeamType.equals("RED")) {
                        --battleInfo.redPeople;
                    } else {
                        --battleInfo.bluePeople;
                    }
                }
            }
            if (this.ctfModel != null && controller.flag != null) {
                this.ctfModel.dropFlag(controller, controller.tank.position);
            }
            if (this.domModel != null) {
                String pointId = null;
                for (DominationPoint point : this.domModel.getPoints()) {
                    if (!point.getUserIds().contains(controller.getUser().getNickname())) continue;
                    pointId = point.getId();
                    break;
                }
                if (pointId != null) {
                    this.domModel.tankLeaveCapturingPoint(controller, pointId);
                }
            }
            this.sendToAllPlayers(Type.BATTLE, "remove_user", controller.tank.id);
            if (this.players.size() == 0) {
                BattlesGC.addBattleForRemove(this);
            }
        }
    }

    public void initLocalTank(BattlefieldPlayerController controller) {
        synchronized (this.stateLock) {
            if (controller.userInited || this.players == null || this.battleInfo == null) {
                Logger.debug(controller.parentLobby.getLocalUser().getNickname() + " ANTICHEAT: user already exists in battle");
                return;
            }
            // Пока lock удерживается, никакие spawn/activate/kill из других потоков
            // не могут вклиниться между init_tank и начальной рассылкой состояния.
            controller.userInited = true;
            TankRespawnScheduler.cancelActivation(controller);
            controller.tankSpawned = false;
            ++controller.spawnGeneration;
            Vector3 pos = SpawnManager.getSpawnState(this.battleInfo.map, controller.playerTeamType);
            controller.tank.position = pos;
            controller.tank.state = "newcome";
            if (this.battleInfo.battleType.equals("CTF")) {
                controller.send(Type.BATTLE, "init_ctf_model", JSONUtils.parseCTFModelData(this));
            }
            if (this.battleInfo.battleType.equals("DOM")) {
                this.domModel.sendInitData(controller);
            }
            controller.send(Type.BATTLE, "init_gui_model", JSONUtils.parseBattleData(this));
            controller.inventory.init();
            this.battleMinesModel.initModel(controller);
            this.battleMinesModel.sendMines(controller);
            this.initWeaponsLightning(controller);
            this.sendAllTanks(controller);
            this.sendToAllPlayers(Type.BATTLE, "init_tank", JSONUtils.parseTankData(this, controller, controller.parentLobby.getLocalUser().getGarage(), pos, false, this.incration, controller.tank.id, controller.parentLobby.getLocalUser().getNickname(), controller.parentLobby.getLocalUser().getRang()));
            this.statistics.changeStatistic(controller);
            this.effectsModel.sendInitData(controller);
            TankRespawnScheduler.startRespawn(controller, true);
        }
    }

    public void sendUserLogMessage(String idUser, String message) {
        this.sendToAllPlayers(Type.BATTLE, "user_log", idUser, message);
    }

    public void initWeaponsLightning(BattlefieldPlayerController controller) {
        try {
            String jsonConfig = new String(Files.readAllBytes(Paths.get(ResourceUtils.data("json/turretsLightingData.json"), new String[0])));
            controller.send(Type.BATTLE, "init_turret_sfx_lighting", jsonConfig);
        } catch (Exception e) {
            System.out.println(e.getMessage());
        }
    }

    public void sendAllTanks(BattlefieldPlayerController controller) {
        synchronized (this.stateLock) {
            if (this.players == null || this.battleInfo == null) {
                return;
            }
            for (BattlefieldPlayerController player : this.players.values()) {
                if (player == controller || !player.userInited) continue;
                controller.send(Type.BATTLE, "init_tank", JSONUtils.parseTankData(this, player, player.parentLobby.getLocalUser().getGarage(), player.tank.position, false, this.incration, player.tank.id, player.parentLobby.getLocalUser().getNickname(), player.parentLobby.getLocalUser().getRang()));
                this.statistics.changeStatistic(player);
            }
        }
    }

    public void sendAllTanks(SpectatorController controller) {
        synchronized (this.stateLock) {
            if (this.players == null || this.battleInfo == null) {
                return;
            }
            for (BattlefieldPlayerController player : this.players.values()) {
                if (!player.userInited) continue;
                controller.sendCommand(Type.BATTLE, "init_tank", JSONUtils.parseTankData(this, player, player.parentLobby.getLocalUser().getGarage(), player.tank.position, false, this.incration, player.tank.id, player.parentLobby.getLocalUser().getNickname(), player.parentLobby.getLocalUser().getRang()));
                this.statistics.changeStatistic(player);
            }
        }
    }

    public void activateTank(BattlefieldPlayerController player) {
        synchronized (this.stateLock) {
            if (this.destroyed || this.players == null || this.battleInfo == null
                    || player == null || player.tank == null || player.battle != this
                    || this.players.get(player.tank.id) != player) {
                return;
            }
            if ("active".equals(player.tank.state)) {
                // Идемпотентность: если клиент не увидел рассылку activate_tank,
                // повторяем команду только ему, не меняя состояние остальных.
                player.send(Type.BATTLE, "activate_tank", player.tank.id);
                return;
            }
            if (!"newcome".equals(player.tank.state) || !player.tankSpawned) {
                return;
            }
            player.tank.state = "active";
            TankRespawnScheduler.cancelActivation(player);
            this.sendToAllPlayers(Type.BATTLE, "activate_tank", player.tank.id);
        }
    }

    // Вызывается из TankRespawnScheduler под stateLock боя как страховка,
    // если клиентский activate_tank не дошёл до сервера.
    public void autoActivateTank(BattlefieldPlayerController player, Tank expectedTank, long generation) {
        synchronized (this.stateLock) {
            if (this.destroyed || this.battleFinish || this.players == null || this.battleInfo == null
                    || player == null || player.tank == null || player.battle != this
                    || player.tank != expectedTank || player.spawnGeneration != generation
                    || !player.tankSpawned || !"newcome".equals(player.tank.state)
                    || this.players.get(player.tank.id) != player) {
                return;
            }
            player.tank.state = "active";
            this.sendToAllPlayers(Type.BATTLE, "activate_tank", player.tank.id);
        }
    }

    // Вызывается из TankRespawnScheduler под stateLock боя.
    public Vector3 prepareRespawn(BattlefieldPlayerController player, boolean onlySpawn) {
        synchronized (this.stateLock) {
            if (player == null || player.tank == null || player.battle != this
                    || this.players == null || this.battleInfo == null
                    || this.players.get(player.tank.id) != player) {
                return null;
            }
            Vector3 preparedPosition = onlySpawn && player.tank.position != null
                    ? player.tank.position
                    : SpawnManager.getSpawnState(this.battleInfo.map, player.playerTeamType);
            if (!onlySpawn) {
                player.tank.position = preparedPosition;
            }
            player.send(Type.BATTLE, "prepare_to_spawn", StringUtils.concatStrings(player.tank.id, ";", String.valueOf(preparedPosition.x), "@", String.valueOf(preparedPosition.y), "@", String.valueOf(preparedPosition.z), "@", String.valueOf(preparedPosition.rot)));
            return preparedPosition;
        }
    }

    // Вызывается из TankRespawnScheduler под stateLock боя.
    public void spawnTank(BattlefieldPlayerController player, Vector3 preparedPosition) {
        synchronized (this.stateLock) {
            if (player == null || player.tank == null || player.battle != this
                    || this.players == null || this.battleInfo == null
                    || this.tanksKillModel == null
                    || this.players.get(player.tank.id) != player) {
                return;
            }
            // Сначала фиксируем состояние, только потом рассылаем spawn:
            // иначе activate_tank может обогнать рассылку и быть перезаписан в newcome.
            player.tank.state = "newcome";
            player.tankSpawned = true;
            long generation = ++player.spawnGeneration;
            this.tanksKillModel.changeHealth(player.tank, 10000);
            this.sendToAllPlayers(Type.BATTLE, "spawn", JSONUtils.parseSpawnCommand(player, preparedPosition));
            TankRespawnScheduler.startActivation(player, this, player.tank, generation, AUTO_ACTIVATION_DELAY_MS);
        }
    }

    public BattlefieldPlayerController getPlayer(String id) {
        FastHashMap<String, BattlefieldPlayerController> current = this.players;
        return current == null ? null : current.get(id);
    }

    public void sendToAllPlayers(Type type, String ... args) {
        synchronized (this.stateLock) {
            if (this.players == null || this.battleInfo == null) {
                return;
            }
            if (this.players.size() != 0) {
                for (BattlefieldPlayerController player : this.players.values()) {
                    if (!player.userInited) continue;
                    player.send(type, args);
                }
            }
            SpectatorModel spectators = this.spectatorModel;
            if (spectators != null) {
                spectators.sendCommandToSpectators(type, args);
            }
        }
    }

    public void sendToRedTeamPlayers(Type type, String ... args) {
        synchronized (this.stateLock) {
            if (this.players == null || this.battleInfo == null) {
                return;
            }
            if (this.players.size() != 0) {
                for (BattlefieldPlayerController player : this.players.values()) {
                    if (!player.playerTeamType.equals("RED") || !player.userInited) continue;
                    player.send(type, args);
                }
            }
            SpectatorModel spectators = this.spectatorModel;
            if (spectators != null) {
                spectators.sendCommandToSpectators(type, args);
            }
        }
    }

    public void sendToBlueTeamPlayers(Type type, String ... args) {
        synchronized (this.stateLock) {
            if (this.players == null || this.battleInfo == null) {
                return;
            }
            if (this.players.size() != 0) {
                for (BattlefieldPlayerController player : this.players.values()) {
                    if (!player.playerTeamType.equals("BLUE") || !player.userInited) continue;
                    player.send(type, args);
                }
            }
            SpectatorModel spectators = this.spectatorModel;
            if (spectators != null) {
                spectators.sendCommandToSpectators(type, args);
            }
        }
    }

    public void sendToAllPlayers(BattlefieldPlayerController other, Type type, String ... args) {
        synchronized (this.stateLock) {
            if (this.players == null || this.battleInfo == null) {
                return;
            }
            if (this.players.size() != 0) {
                for (BattlefieldPlayerController player : this.players.values()) {
                    if (!player.userInited || player == other) continue;
                    player.send(type, args);
                }
            }
            SpectatorModel spectators = this.spectatorModel;
            if (spectators != null) {
                spectators.sendCommandToSpectators(type, args);
            }
        }
    }

    public void cheatDetected(BattlefieldPlayerController player, Class<?> anticheat) {
        AnticheatModel[] model = (AnticheatModel[])anticheat.getAnnotationsByType(AnticheatModel.class);
        if (model != null && model.length >= 1) {
            Logger.log("Detected cheater![" + model[0].name() + "] " + player.getUser().getNickname() + " " + player.parentLobby.networker.getIP());
        }
        this.kickPlayer(player);
    }

    public void kickPlayer(BattlefieldPlayerController player) {
        player.send(Type.BATTLE, "kick_for_cheats");
        player.parentLobby.networker.closeConnection();
    }

    public void setTank(BattlefieldPlayerController player, Tank newTank) {
        synchronized (this.stateLock) {
            if (this.players == null || player == null || player.parentLobby == null) {
                return;
            }
            BattlefieldPlayerController current = this.players.get(player.parentLobby.getLocalUser().getNickname());
            if (current != null) {
                TankRespawnScheduler.cancelActivation(current);
                current.tank = newTank;
                current.tankSpawned = false;
                ++current.spawnGeneration;
            }
        }
    }

    public void destroy() {
        synchronized (this.stateLock) {
            if (this.destroyed) {
                return;
            }
            this.destroyed = true;
            BonusesScheduler.cancelAllTasks(this);
            if (this.bonusesSpawnService != null) {
                this.bonusesSpawnService.stop();
            }
            if (this.botkill != null) {
                this.botkill.shutdown();
            }
            if (this.players != null) {
                for (BattlefieldPlayerController player : this.players.values()) {
                    if (player == null) continue;
                    TankRespawnScheduler.cancelRespawn(player);
                    TankRespawnScheduler.cancelActivation(player);
                    player.tankSpawned = false;
                    ++player.spawnGeneration;
                }
                this.players.clear();
            }
            if (this.activeBonuses != null) {
                this.activeBonuses.clear();
            }
            this.quartzService.deleteJob(this.QUARTZ_NAME, QUARTZ_GROUP);
            if (this.tanksKillModel != null) {
                this.tanksKillModel.destroy();
            }
            this.tanksKillModel = null;
            this.players = null;
            this.activeBonuses = null;
            this.battleInfo = null;
            SpectatorModel spectators = this.spectatorModel;
            this.spectatorModel = null;
            if (spectators != null) {
                spectators.clear();
            }
            if (this.domModel != null) {
                this.domModel.destroy();
                this.domModel = null;
            }
            if (this.ctfModel != null) {
                this.ctfModel.destroy();
                this.ctfModel = null;
            }
            this.autoEntryServices.battleDisposed(this);
        }
    }
}

