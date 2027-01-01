/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.battles.spectator;

import gtanks.battles.BattlefieldModel;
import gtanks.battles.spectator.SpectatorModel;
import gtanks.battles.tanks.loaders.WeaponsFactory;
import gtanks.commands.Command;
import gtanks.commands.Type;
import gtanks.json.JSONUtils;
import gtanks.lobby.LobbyManager;
import gtanks.logger.Logger;
import gtanks.network.listeners.IDisconnectListener;
import gtanks.users.User;
import gtanks.utils.ResourceUtils;
import java.nio.file.Files;
import java.nio.file.Paths;

public class SpectatorController
implements IDisconnectListener {
    private static final String NULL_JSON_STRING = "{}";
    private LobbyManager lobby;
    private BattlefieldModel bfModel;
    private SpectatorModel specModel;
    private boolean inited;

    public SpectatorController(LobbyManager lobby, BattlefieldModel bfModel, SpectatorModel specModel) {
        this.lobby = lobby;
        this.bfModel = bfModel;
        this.specModel = specModel;
    }

    public void executeCommand(Command cmd) {
        switch (cmd.type) {
            case BATTLE: {
                if (cmd.args[0].equals("spectator_user_init")) {
                    this.initUser();
                }
                if (cmd.args[0].equals("i_exit_from_battle")) {
                    this.lobby.onExitFromBattle();
                }
                if (!cmd.args[0].equals("chat")) break;
                this.specModel.getChatModel().onMessage(cmd.args[1], this);
                break;
            }
            default: {
                Logger.log("[executeCommand(Command)::SpectatorController] : non-battle command " + String.valueOf(cmd));
            }
        }
    }

    private void initUser() {
        try {
            this.inited = true;
            this.sendShotsData();
            if (this.bfModel.battleInfo.battleType.equals("CTF")) {
                this.sendCommand(Type.BATTLE, "init_ctf_model", JSONUtils.parseCTFModelData(this.bfModel));
            }
            if (this.bfModel.battleInfo.battleType.equals("DOM")) {
                this.bfModel.domModel.sendInitData(this);
            }
            this.sendCommand(Type.BATTLE, "init_gui_model", JSONUtils.parseBattleData(this.bfModel));
            this.sendCommand(Type.BATTLE, "init_inventory", NULL_JSON_STRING);
            String jsonConfig = new String(Files.readAllBytes(Paths.get(ResourceUtils.data("json/turretsLightingData.json"), new String[0])));
            this.sendCommand(Type.BATTLE, "init_turret_sfx_lighting", jsonConfig);
            this.bfModel.battleMinesModel.initModel(this);
            this.bfModel.battleMinesModel.sendMines(this);
            this.bfModel.sendAllTanks(this);
            this.bfModel.effectsModel.sendInitData(this);
        } catch (Exception ex) {
            this.lobby.kick();
        }
    }

    public String getId() {
        return this.lobby.getLocalUser().getNickname();
    }

    public User getUser() {
        return this.lobby.getLocalUser();
    }

    public void sendCommand(Type type, String ... args) {
        if (this.inited) {
            this.lobby.send(type, args);
        }
    }

    private void sendShotsData() {
        this.sendCommand(Type.BATTLE, "init_shots_data;" + WeaponsFactory.getJSONList());
    }

    @Override
    public void onDisconnect() {
        if (this.bfModel != null && this.bfModel.spectatorModel != null) {
            this.bfModel.spectatorModel.removeSpectator(this);
        }
    }
}

