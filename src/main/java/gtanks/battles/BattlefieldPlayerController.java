/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.battles;

import gtanks.battles.BattlefieldModel;
import gtanks.battles.ctf.flags.FlagServer;
import gtanks.battles.effects.Effect;
import gtanks.battles.inventory.InventoryController;
import gtanks.battles.tanks.Tank;
import gtanks.battles.tanks.colormaps.ColormapsFactory;
import gtanks.battles.tanks.loaders.HullsFactory;
import gtanks.battles.tanks.loaders.WeaponsFactory;
import gtanks.battles.tanks.math.Vector3;
import gtanks.battles.tanks.statistic.PlayerStatistic;
import gtanks.commands.Command;
import gtanks.json.JSONUtils;
import gtanks.lobby.LobbyManager;
import gtanks.lobby.battles.BattleInfo;
import gtanks.logger.Logger;
import gtanks.logger.Type;
import gtanks.main.params.OnlineStats;
import gtanks.network.listeners.IDisconnectListener;
import gtanks.services.AutoEntryServices;
import gtanks.services.LobbysServices;
import gtanks.services.annotations.ServicesInject;
import gtanks.users.User;
import gtanks.users.garage.Garage;
import gtanks.users.locations.UserLocation;
import gtanks.utils.StringUtils;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.json.simple.parser.ParseException;

import java.util.regex.Pattern;

public class BattlefieldPlayerController
implements IDisconnectListener,
Comparable<BattlefieldPlayerController> {
    // move-пакеты приходят десятки раз в секунду на игрока — сплит предкомпилирован
    private static final Pattern MOVE_ARGS_SPLIT = Pattern.compile("@", Pattern.LITERAL);
    public LobbyManager parentLobby;
    public BattlefieldModel battle;
    public Tank tank;
    public PlayerStatistic statistic;
    public String playerTeamType;
    public FlagServer flag;
    public InventoryController inventory;
    public long timer;
    public boolean userInited = false;
    // Поколение спавна используется, чтобы отложенная активация не сработала
    // уже для следующего спавна/респавна того же танка.
    public long spawnGeneration = 0L;
    public boolean tankSpawned = false;
    @ServicesInject(target=LobbysServices.class)
    private final LobbysServices lobbysServices = LobbysServices.getInstance();
    @ServicesInject(target=AutoEntryServices.class)
    private final AutoEntryServices autoEntryServices = AutoEntryServices.instance();

    public BattlefieldPlayerController(LobbyManager parent, BattlefieldModel battle, String playerTeamType) {
        this.parentLobby = parent;
        this.battle = battle;
        this.playerTeamType = playerTeamType;
        this.tank = new Tank(null);
        this.tank.setHull(HullsFactory.getHull(this.getGarage().mountHull.getId()));
        this.tank.setWeapon(WeaponsFactory.getWeapon(this.getGarage().mountTurret.getId(), this, battle));
        this.tank.setColormap(ColormapsFactory.getColormap(this.getGarage().mountColormap.getId()));
        this.statistic = new PlayerStatistic(0, 0, 0);
        this.inventory = new InventoryController(this);
        battle.addPlayer(this);
        this.sendShotsData();
        OnlineStats.addInBattleOnline();
    }

    public User getUser() {
        return this.parentLobby.getLocalUser();
    }

    public Garage getGarage() {
        return this.parentLobby.getLocalUser().getGarage();
    }

    public void executeCommand(Command cmd) {
        try {
            switch (cmd.type) {
                case BATTLE: {
                    if (cmd.args[0].equals("get_init_data_local_tank")) {
                        this.battle.initLocalTank(this);
                        break;
                    }
                    if (cmd.args[0].equals("idle_kick")) {
                        this.parentLobby.kick();
                        break;
                    }
                    if (cmd.args[0].equals("activate_tank")) {
                        this.battle.activateTank(this);
                        break;
                    }
                    if (cmd.args[0].equals("suicide")) {
                        this.battle.suicide(this);
                        break;
                    }
                    if (cmd.args[0].equals("move")) {
                        this.parseAndMove(cmd.args);
                        break;
                    }
                    if (cmd.args[0].equals("chat")) {
                        this.battle.chatModel.onMessage(this, cmd.args[1], Boolean.valueOf(cmd.args[2]));
                        break;
                    }
                    if (cmd.args[0].equals("attempt_to_take_bonus")) {
                        this.battle.onTakeBonus(this, cmd.args[1]);
                        break;
                    }
                    if (cmd.args[0].equals("start_fire")) {
                        if (this.tank.state.equals("active")) {
                            this.tank.getWeapon().startFire(cmd.args.length >= 2 ? cmd.args[1] : "");
                        }
                        break;
                    }
                    if (cmd.args[0].equals("fire")) {
                        if (this.tank.state.equals("active")) {
                            this.tank.getWeapon().fire(cmd.args[1]);
                        }
                        break;
                    }
                    if (cmd.args[0].equals("quick_shot_shaft")) {
                        if (this.tank.state.equals("active")) {
                            this.tank.getWeapon().quickFire(cmd.args[1]);
                        }
                        break;
                    }
                    if (cmd.args[0].equals("i_exit_from_battle")) {
                        this.parentLobby.onExitFromBattle();
                        break;
                    }
                    if (cmd.args[0].equals("stop_fire")) {
                        this.tank.getWeapon().stopFire();
                        break;
                    }
                    if (cmd.args[0].equals("exit_from_statistic")) {
                        this.parentLobby.onExitFromStatistic();
                        break;
                    }
                    if (cmd.args[0].equals("attempt_to_take_flag")) {
                        this.battle.ctfModel.attemptToTakeFlag(this, cmd.args[1]);
                        break;
                    }
                    if (cmd.args[0].equals("tank_capturing_point")) {
                        Vector3 tankPos;
                        try {
                            tankPos = new Vector3(Float.parseFloat(cmd.args[2]), Float.parseFloat(cmd.args[3]), Float.parseFloat(cmd.args[4]));
                        } catch (Exception var4) {
                            tankPos = new Vector3(0.0f, 0.0f, 0.0f);
                        }
                        this.battle.domModel.tankCapturingPoint(this, cmd.args[1], tankPos);
                    }
                    if (cmd.args[0].equals("tank_leave_capturing_point")) {
                        this.battle.domModel.tankLeaveCapturingPoint(this, cmd.args[1]);
                    }
                    if (cmd.args[0].equals("flag_drop")) {
                        this.parseAndDropFlag(cmd.args[1]);
                        break;
                    }
                    if (cmd.args[0].equals("speedhack_detected")) {
                        this.battle.cheatDetected(this, this.getClass());
                        break;
                    }
                    if (cmd.args[0].equals("activate_item")) {
                        Vector3 _tankPos;
                        try {
                            _tankPos = new Vector3(Float.parseFloat(cmd.args[2]), Float.parseFloat(cmd.args[3]), Float.parseFloat(cmd.args[4]));
                        } catch (Exception ex) {
                            _tankPos = new Vector3(0.0f, 0.0f, 0.0f);
                        }
                        this.inventory.activateItem(cmd.args[1], _tankPos);
                        break;
                    }
                    if (cmd.args[0].equals("mine_hit")) {
                        this.battle.battleMinesModel.hitMine(this, cmd.args[1]);
                        break;
                    }
                    if (cmd.args[0].equals("check_md5_map")) {
                        this.battle.mapChecksumModel.check(this, cmd.args[1]);
                    }
                    break;
                }
                default: {
                    Logger.log(Type.ERROR, "User " + this.parentLobby.getLocalUser().getNickname() + "[" + this.parentLobby.networker.toString() + "] send unknowed request!");
                    break;
                }
            }
        } catch (Exception ex) {
            ex.printStackTrace();
        }
    }

    private void parseAndDropFlag(String json) {
        try {
            JSONObject _json = (JSONObject)new JSONParser().parse(json);
            this.battle.ctfModel.dropFlag(this, new Vector3((float)((Double)_json.get("x")).doubleValue(), (float)((Double)_json.get("y")).doubleValue(), (float)((Double)_json.get("z")).doubleValue()));
        } catch (ParseException e) {
            e.printStackTrace();
        }
    }

    public void sendShotsData() {
        this.send(gtanks.commands.Type.BATTLE, "init_shots_data;" + WeaponsFactory.getJSONList());
    }

    public void parseAndMove(String[] args) {
        try {
            Vector3 pos = new Vector3(0.0f, 0.0f, 0.0f);
            Vector3 orient = new Vector3(0.0f, 0.0f, 0.0f);
            Vector3 line = new Vector3(0.0f, 0.0f, 0.0f);
            Vector3 ange = new Vector3(0.0f, 0.0f, 0.0f);
            float turretDir = 0.0f;
            int bits = 0;
            String[] temp = MOVE_ARGS_SPLIT.split(args[1]);
            pos.x = Float.parseFloat(temp[0]);
            pos.y = Float.parseFloat(temp[1]);
            pos.z = Float.parseFloat(temp[2]);
            orient.x = Float.parseFloat(temp[3]);
            orient.y = Float.parseFloat(temp[4]);
            orient.z = Float.parseFloat(temp[5]);
            line.x = Float.parseFloat(temp[6]);
            line.y = Float.parseFloat(temp[7]);
            line.z = Float.parseFloat(temp[8]);
            ange.x = Float.parseFloat(temp[9]);
            ange.y = Float.parseFloat(temp[10]);
            ange.z = Float.parseFloat(temp[11]);
            turretDir = Float.parseFloat(args[2]);
            bits = Integer.parseInt(args[3]);
            if (this.tank.position == null) {
                this.tank.position = new Vector3(0.0f, 0.0f, 0.0f);
            }
            if (args[1].startsWith("000") || args[1].startsWith("00") || args[1].startsWith("-00") || args[1].startsWith("-000")) {
                System.out.println("invisible detected OR megakill");
                this.battle.cheatDetected(this, this.getClass());
                return;
            }
            this.tank.position = pos;
            this.tank.orientation = orient;
            this.tank.linVel = line;
            this.tank.angVel = ange;
            this.tank.turretDir = turretDir;
            this.tank.controllBits = bits;
            this.battle.moveTank(this);
        } catch (Exception ex) {
            ex.printStackTrace();
        }
    }

    public void clearEffects() {
        if (this.tank == null || this.tank.activeEffects == null) {
            return;
        }
        while (!this.tank.activeEffects.isEmpty()) {
            Effect effect = this.tank.activeEffects.remove(0);
            if (effect != null) {
                effect.deactivate();
            }
        }
    }

    public void destroy(boolean cache) {
        BattlefieldModel currentBattle = this.battle;
        if (currentBattle == null) {
            this.parentLobby = null;
            this.tank = null;
            return;
        }
        String nickname = this.parentLobby != null && this.parentLobby.getLocalUser() != null
                ? this.parentLobby.getLocalUser().getNickname()
                : null;
        synchronized (currentBattle.getStateLock()) {
            currentBattle.removeUser(this, cache);
            if (!cache) {
                BattleInfo battleInfo = currentBattle.battleInfo;
                if (battleInfo != null && nickname != null) {
                    String battleId = battleInfo.battleId;
                    this.lobbysServices.sendCommandToAllUsers(gtanks.commands.Type.LOBBY, UserLocation.BATTLESELECT, "remove_player_from_battle", JSONUtils.parseRemovePlayerComand(nickname, battleId));
                    if (!battleInfo.team) {
                        int size = currentBattle.players != null ? currentBattle.players.size() : 0;
                        this.lobbysServices.sendCommandToAllUsers(gtanks.commands.Type.LOBBY, UserLocation.BATTLESELECT, StringUtils.concatStrings("update_count_users_in_dm_battle", ";", battleId, ";", String.valueOf(size)));
                    } else {
                        this.lobbysServices.sendCommandToAllUsers(gtanks.commands.Type.LOBBY, UserLocation.BATTLESELECT, "update_count_users_in_team_battle", JSONUtils.parseUpdateCoundPeoplesCommand(battleInfo));
                    }
                }
            }
            this.parentLobby = null;
            this.battle = null;
            this.tank = null;
        }
    }

    public void send(gtanks.commands.Type type, String ... args) {
        if (this.parentLobby != null) {
            this.parentLobby.send(type, args);
        }
    }

    @Override
    public void onDisconnect() {
        this.autoEntryServices.userExit(this);
        this.destroy(true);
        OnlineStats.removeInBattleOnline();
    }

    @Override
    public int compareTo(BattlefieldPlayerController o) {
        return (int)(o.statistic.getScore() - this.statistic.getScore());
    }
}

