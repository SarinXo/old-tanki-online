/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.battles.mines.model;

import gtanks.battles.BattlefieldModel;
import gtanks.battles.BattlefieldPlayerController;
import gtanks.battles.mines.ServerMine;
import gtanks.battles.mines.activator.MinesActivatorService;
import gtanks.battles.spectator.SpectatorController;
import gtanks.battles.tanks.math.Vector3;
import gtanks.collections.FastHashMap;
import gtanks.commands.Type;
import gtanks.configurator.osgi.OSGi;
import gtanks.configurator.server.configuration.entitys.MineConfiguratorEntity;
import gtanks.json.JSONUtils;
import gtanks.services.annotations.ServicesInject;
import gtanks.utils.RandomUtils;
import java.util.ArrayList;
import java.util.List;

public class BattleMinesModel {
    private static final String REMOVE_MINES_COMMAND = "remove_mines";
    private static final String INIT_MINES_COMMAND = "init_mines";
    private static final String HIT_MINE_COMMAND = "hit_mine";
    private static final String INIT_MINE_MODEL_COMMAND = "init_mine_model";
    private final BattlefieldModel bfModel;
    private final FastHashMap<BattlefieldPlayerController, ArrayList<ServerMine>> mines;
    private static String _initObjectData;
    @ServicesInject(target=MinesActivatorService.class)
    private final MinesActivatorService minesActivatorService = MinesActivatorService.getInstance();
    private int _incrationId;
    private static final int minDamage;
    private static final int maxDamage;

    public BattleMinesModel(BattlefieldModel bfModel) {
        this.bfModel = bfModel;
        this.mines = new FastHashMap();
    }

    public void sendMines(BattlefieldPlayerController player) {
        if (player == null) {
            return;
        }
        synchronized (this.bfModel.getStateLock()) {
            if (this.bfModel.isDestroyed()) {
                return;
            }
            player.send(Type.BATTLE, INIT_MINES_COMMAND, JSONUtils.parseInitMinesComand(this.mines));
        }
    }

    public void sendMines(SpectatorController spectator) {
        if (spectator == null) {
            return;
        }
        synchronized (this.bfModel.getStateLock()) {
            if (this.bfModel.isDestroyed()) {
                return;
            }
            spectator.sendCommand(Type.BATTLE, INIT_MINES_COMMAND, JSONUtils.parseInitMinesComand(this.mines));
        }
    }

    public void initModel(BattlefieldPlayerController player) {
        if (_initObjectData == null) {
            _initObjectData = JSONUtils.parseConfiguratorEntity(OSGi.getModelByInterface(MineConfiguratorEntity.class), MineConfiguratorEntity.class);
        }
        player.send(Type.BATTLE, INIT_MINE_MODEL_COMMAND, _initObjectData);
    }

    public void initModel(SpectatorController spectator) {
        if (_initObjectData == null) {
            _initObjectData = JSONUtils.parseConfiguratorEntity(OSGi.getModelByInterface(MineConfiguratorEntity.class), MineConfiguratorEntity.class);
        }
        spectator.sendCommand(Type.BATTLE, INIT_MINE_MODEL_COMMAND, _initObjectData);
    }

    public void tryPutMine(BattlefieldPlayerController player, Vector3 pos) {
        if (player == null || player.tank == null || pos == null) {
            return;
        }
        synchronized (this.bfModel.getStateLock()) {
            if (this.bfModel.isDestroyed() || this.bfModel.battleInfo == null || player.battle != this.bfModel) {
                return;
            }
            ServerMine mine = new ServerMine();
            mine.setId(player.tank.id + "_" + this._incrationId);
            mine.setOwner(player);
            mine.setPosition(pos);
            ArrayList<ServerMine> userMines = this.mines.get(player);
            if (userMines == null) {
                userMines = new ArrayList(List.of((Object)mine));
                this.mines.put(player, userMines);
            } else {
                userMines.add(mine);
            }
            this.minesActivatorService.activate(this.bfModel, mine);
            ++this._incrationId;
        }
    }

    public void playerDied(BattlefieldPlayerController player) {
        if (player == null || player.tank == null) {
            return;
        }
        synchronized (this.bfModel.getStateLock()) {
            ArrayList<ServerMine> _mines = this.mines.get(player);
            if (_mines != null) {
                _mines.clear();
                if (!this.bfModel.isDestroyed() && this.bfModel.battleInfo != null) {
                    this.bfModel.sendToAllPlayers(Type.BATTLE, REMOVE_MINES_COMMAND, player.tank.id);
                }
            }
        }
    }

    public void hitMine(BattlefieldPlayerController whoHiter, String mineId) {
        if (whoHiter == null || whoHiter.tank == null || mineId == null) {
            return;
        }
        synchronized (this.bfModel.getStateLock()) {
            if (this.bfModel.isDestroyed() || this.bfModel.battleInfo == null || this.bfModel.tanksKillModel == null) {
                return;
            }
            BattlefieldPlayerController mineOwner = null;
            block0: for (ArrayList<ServerMine> serverMines : this.mines.values()) {
                for (int i = 0; i < serverMines.size(); ++i) {
                    ServerMine _mine = serverMines.get(i);
                    if (!_mine.getId().equals(mineId)) continue;
                    mineOwner = _mine.getOwner();
                    serverMines.remove(i);
                    continue block0;
                }
            }
            this.bfModel.sendToAllPlayers(Type.BATTLE, HIT_MINE_COMMAND, mineId, whoHiter.tank.id);
            if (mineOwner != null) {
                this.bfModel.tanksKillModel.damageTank(whoHiter, mineOwner, RandomUtils.getRandom(minDamage, maxDamage), false);
            }
        }
    }

    static {
        MineConfiguratorEntity configurator = (MineConfiguratorEntity)OSGi.getModelByInterface(MineConfiguratorEntity.class);
        minDamage = configurator.getMinDamage();
        maxDamage = configurator.getMaxDamage();
    }
}

