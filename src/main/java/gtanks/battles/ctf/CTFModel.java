/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.battles.ctf;

import gtanks.battles.BattlefieldModel;
import gtanks.battles.BattlefieldPlayerController;
import gtanks.battles.ctf.FlagReturnTimer;
import gtanks.battles.ctf.anticheats.CaptureTheFlagAnticheatModel;
import gtanks.battles.ctf.flags.FlagServer;
import gtanks.battles.ctf.flags.FlagState;
import gtanks.battles.tanks.math.Vector3;
import gtanks.commands.Type;
import gtanks.json.JSONUtils;
import gtanks.services.TanksServices;
import gtanks.services.annotations.ServicesInject;
import java.util.ArrayList;

public class CTFModel
extends CaptureTheFlagAnticheatModel {
    private final BattlefieldModel bfModel;
    private final FlagServer blueFlag = new FlagServer();
    private final FlagServer redFlag = new FlagServer();
    @ServicesInject(target=TanksServices.class)
    private TanksServices tanksServices = TanksServices.getInstance();

    public CTFModel(BattlefieldModel bfModel) {
        super(bfModel);
        this.bfModel = bfModel;
        this.blueFlag.flagTeamType = "BLUE";
        this.redFlag.flagTeamType = "RED";
        this.blueFlag.state = FlagState.BASE;
        this.redFlag.state = FlagState.BASE;
        this.blueFlag.basePosition = this.blueFlag.position = bfModel.battleInfo.map.flagBluePosition;
        this.redFlag.basePosition = this.redFlag.position = bfModel.battleInfo.map.flagRedPosition;
    }

    public void attemptToTakeFlag(BattlefieldPlayerController taker, String flagTeamType) {
        if (taker == null || taker.tank == null || taker.playerTeamType == null || flagTeamType == null) {
            return;
        }
        synchronized (this.bfModel.getStateLock()) {
            if (!this.isAvailable(taker)) {
                return;
            }
            FlagServer flag = this.getTeamFlag(flagTeamType);
            if (flag == null || flag.owner != null) {
                return;
            }
            if (taker.playerTeamType.equals(flagTeamType)) {
                FlagServer enemyFlag = this.getEnemyTeamFlag(flagTeamType);
                if (enemyFlag == null) {
                    return;
                }
                if (flag.state == FlagState.DROPED) {
                    this.returnFlag(taker, flag);
                    return;
                }
                if (enemyFlag.owner == taker) {
                    if (this.onDeliveredFlag(taker)) {
                        return;
                    }
                    this.bfModel.sendToAllPlayers(Type.BATTLE, "deliver_flag", taker.playerTeamType, taker.tank.id);
                    enemyFlag.state = FlagState.BASE;
                    enemyFlag.owner = null;
                    taker.flag = null;
                    this.cancelReturnTimer(enemyFlag);
                    int score = (taker.playerTeamType.equals("BLUE") ? this.bfModel.battleInfo.redPeople : this.bfModel.battleInfo.bluePeople) * 10;
                    this.tanksServices.addScore(taker.parentLobby, score);
                    taker.statistic.addScore(score);
                    this.bfModel.statistics.changeStatistic(taker);
                    double fund = 0.0;
                    ArrayList<BattlefieldPlayerController> otherTeam = new ArrayList<BattlefieldPlayerController>();
                    for (BattlefieldPlayerController player : this.bfModel.players) {
                        if (player == null || player.playerTeamType == null || player.playerTeamType.equals(taker.playerTeamType) || player.playerTeamType.equals("NONE")) continue;
                        otherTeam.add(player);
                    }
                    for (BattlefieldPlayerController otherPlayer : otherTeam) {
                        fund += Math.sqrt((double)otherPlayer.getUser().getRang() * 0.125);
                    }
                    this.bfModel.tanksKillModel.addFund(fund);
                    if (taker.playerTeamType.equals("BLUE")) {
                        ++this.bfModel.battleInfo.scoreBlue;
                        this.bfModel.sendToAllPlayers(Type.BATTLE, "change_team_scores", "BLUE", String.valueOf(this.bfModel.battleInfo.scoreBlue));
                        if (this.bfModel.battleInfo.numFlags == this.bfModel.battleInfo.scoreBlue) {
                            this.bfModel.tanksKillModel.restartBattle(false);
                        }
                    } else {
                        ++this.bfModel.battleInfo.scoreRed;
                        this.bfModel.sendToAllPlayers(Type.BATTLE, "change_team_scores", "RED", String.valueOf(this.bfModel.battleInfo.scoreRed));
                        if (this.bfModel.battleInfo.numFlags == this.bfModel.battleInfo.scoreRed) {
                            this.bfModel.tanksKillModel.restartBattle(false);
                        }
                    }
                }
            } else {
                if (this.onTakeFlag(taker, flag)) {
                    return;
                }
                this.bfModel.sendToAllPlayers(Type.BATTLE, "flagTaken", taker.tank.id, flagTeamType);
                flag.state = FlagState.TAKEN_BY;
                flag.owner = taker;
                taker.flag = flag;
                this.cancelReturnTimer(flag);
            }
        }
    }

    public void dropFlag(BattlefieldPlayerController following, Vector3 posDrop) {
        if (following == null || following.tank == null || following.playerTeamType == null || posDrop == null) {
            return;
        }
        synchronized (this.bfModel.getStateLock()) {
            if (this.bfModel.isDestroyed() || this.bfModel.players == null || this.bfModel.battleInfo == null
                    || following.battle != this.bfModel || following.tank == null) {
                return;
            }
            FlagServer flag = this.getEnemyTeamFlag(following.playerTeamType);
            if (flag == null) {
                return;
            }
            this.cancelReturnTimer(flag);
            flag.state = FlagState.DROPED;
            flag.position = posDrop;
            flag.owner = null;
            following.flag = null;
            flag.returnTimer = new FlagReturnTimer(this, flag);
            flag.returnTimer.start();
            this.bfModel.sendToAllPlayers(Type.BATTLE, "flag_drop", JSONUtils.parseDropFlagCommand(flag));
        }
    }

    public void returnFlag(BattlefieldPlayerController following, FlagServer flag) {
        if (flag == null) {
            return;
        }
        synchronized (this.bfModel.getStateLock()) {
            if (this.bfModel.isDestroyed() || this.bfModel.battleInfo == null || this.bfModel.players == null) {
                return;
            }
            // Таймер возврата мог сработать уже после подбора/возврата флага.
            if (following == null && flag.state != FlagState.DROPED) {
                return;
            }
            if (following != null && !this.isAvailable(following)) {
                return;
            }
            flag.state = FlagState.BASE;
            if (flag.owner != null) {
                if (flag.owner.flag == flag) {
                    flag.owner.flag = null;
                }
                flag.owner = null;
            }
            flag.position = flag.basePosition;
            this.cancelReturnTimer(flag);
            String id = following == null ? null : following.tank.id;
            this.bfModel.sendToAllPlayers(Type.BATTLE, "return_flag", flag.flagTeamType, id);
            int score = 5;
            if (following != null) {
                this.tanksServices.addScore(following.parentLobby, score);
                following.statistic.addScore(score);
                this.bfModel.statistics.changeStatistic(following);
            }
        }
    }

    private boolean isAvailable(BattlefieldPlayerController player) {
        return !this.bfModel.isDestroyed()
                && this.bfModel.players != null
                && this.bfModel.battleInfo != null
                && player.battle == this.bfModel
                && player.tank != null
                && this.bfModel.players.get(player.tank.id) == player;
    }

    private void cancelReturnTimer(FlagServer flag) {
        FlagReturnTimer timer = flag.returnTimer;
        flag.returnTimer = null;
        if (timer != null) {
            timer.cancel();
        }
    }

    public void destroy() {
        synchronized (this.bfModel.getStateLock()) {
            this.cancelReturnTimer(this.blueFlag);
            this.cancelReturnTimer(this.redFlag);
            for (FlagServer flag : new FlagServer[]{this.blueFlag, this.redFlag}) {
                if (flag.owner != null) {
                    if (flag.owner.flag == flag) {
                        flag.owner.flag = null;
                    }
                    flag.owner = null;
                }
            }
        }
    }

    private FlagServer getTeamFlag(String teamType) {
        if (teamType.equals("BLUE")) {
            return this.blueFlag;
        }
        if (teamType.equals("RED")) {
            return this.redFlag;
        }
        return null;
    }

    private FlagServer getEnemyTeamFlag(String teamType) {
        if (teamType.equals("BLUE")) {
            return this.redFlag;
        }
        if (teamType.equals("RED")) {
            return this.blueFlag;
        }
        return null;
    }

    public FlagServer getRedFlag() {
        return this.redFlag;
    }

    public FlagServer getBlueFlag() {
        return this.blueFlag;
    }
}
