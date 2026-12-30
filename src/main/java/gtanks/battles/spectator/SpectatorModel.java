/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.battles.spectator;

import gtanks.battles.BattlefieldModel;
import gtanks.battles.spectator.SpectatorController;
import gtanks.battles.spectator.chat.SpectatorChatModel;
import gtanks.commands.Type;
import gtanks.system.BattlesGC;
import java.util.concurrent.ConcurrentHashMap;

public class SpectatorModel {
    private final ConcurrentHashMap<String, SpectatorController> spectators = new ConcurrentHashMap<String, SpectatorController>();
    private BattlefieldModel bfModel;
    private SpectatorChatModel chatModel;

    public SpectatorModel(BattlefieldModel bfModel) {
        this.bfModel = bfModel;
        this.chatModel = new SpectatorChatModel(this);
    }

    public void addSpectator(SpectatorController spec) {
        if (spec == null || this.bfModel == null) {
            return;
        }
        synchronized (this.bfModel.getStateLock()) {
            if (this.bfModel.isDestroyed() || this.bfModel.spectatorModel != this) {
                return;
            }
            this.spectators.put(spec.getId(), spec);
            BattlesGC.cancelRemoving(this.bfModel);
        }
    }

    public String getSpectators() {
        StringBuilder result = new StringBuilder("Active spectators: ");
        for (String nickname : this.spectators.keySet()) {
            result.append(nickname).append(" ");
        }
        return result.toString().trim();
    }

    public void removeSpectator(SpectatorController spec) {
        if (spec == null) {
            return;
        }
        if (this.bfModel == null) {
            this.spectators.remove(spec.getId());
            return;
        }
        synchronized (this.bfModel.getStateLock()) {
            this.spectators.remove(spec.getId());
            if (this.bfModel.isDestroyed() || this.bfModel.players == null) {
                return;
            }
            if (this.bfModel.players.values().isEmpty() && this.spectators.isEmpty()) {
                BattlesGC.addBattleForRemove(this.bfModel);
            }
        }
    }

    public boolean isEmpty() {
        return this.spectators.isEmpty();
    }

    public void clear() {
        this.spectators.clear();
    }

    public SpectatorChatModel getChatModel() {
        return this.chatModel;
    }

    public BattlefieldModel getBattleModel() {
        return this.bfModel;
    }

    public void sendCommandToSpectators(Type type, String ... args) {
        for (SpectatorController sc : this.spectators.values()) {
            sc.sendCommand(type, args);
        }
    }
}
