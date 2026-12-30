/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.services;

import gtanks.collections.FastHashMap;
import gtanks.commands.Type;
import gtanks.lobby.LobbyManager;
import gtanks.users.User;
import gtanks.users.locations.UserLocation;

public class LobbysServices {
    private static final LobbysServices instance = new LobbysServices();
    private static final long DIRTY_FLUSH_INTERVAL_MS = 30000L;
    public FastHashMap<String, LobbyManager> lobbys = new FastHashMap();
    private volatile boolean dirtyFlusherStarted;

    public static LobbysServices getInstance() {
        return instance;
    }

    private LobbysServices() {
    }

    public void addLobby(LobbyManager lobby) {
        this.lobbys.put(lobby.getLocalUser().getNickname(), lobby);
        this.startDirtyFlusher();
    }

    // Ленивый flush: раз в 30 сек сбрасываем в БД изменения онлайновых игроков
    private synchronized void startDirtyFlusher() {
        if (this.dirtyFlusherStarted) {
            return;
        }
        this.dirtyFlusherStarted = true;
        Thread flusher = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(DIRTY_FLUSH_INTERVAL_MS);
                } catch (InterruptedException e) {
                    return;
                }
                for (LobbyManager lobby : this.lobbys.values()) {
                    try {
                        lobby.flushIfDirty();
                    } catch (Exception ignored) {
                    }
                }
            }
        }, "Lobby DB flusher");
        flusher.setDaemon(true);
        flusher.start();
    }

    public void flushAll() {
        for (LobbyManager lobby : this.lobbys.values()) {
            try {
                lobby.flushOnDisconnect();
            } catch (Exception ignored) {
            }
        }
    }

    public void removeLobby(LobbyManager lobby) {
        if (lobby == null || lobby.getLocalUser() == null) {
            return;
        }
        this.lobbys.remove(lobby.getLocalUser().getNickname(), lobby);
    }

    public LobbyManager getLobbyByUser(User user) {
        return this.lobbys.get(user.getNickname());
    }

    public LobbyManager getLobbyByNick(String nick) {
        return this.lobbys.get(nick);
    }

    public void sendCommandToAllUsers(Type type, UserLocation onlyFor, String ... args) {
        try {
            for (LobbyManager lobby : this.lobbys.values()) {
                if (lobby == null || onlyFor != UserLocation.ALL && lobby.getLocalUser().getUserLocation() != onlyFor) continue;
                lobby.send(type, args);
            }
        } catch (Exception ex) {
            ex.printStackTrace();
        }
    }

    public void sendCommandToAllUsersBesides(Type type, UserLocation besides, String ... args) {
        try {
            for (LobbyManager lobby : this.lobbys.values()) {
                if (lobby == null || lobby.getLocalUser().getUserLocation() == besides) continue;
                lobby.send(type, args);
            }
        } catch (Exception ex) {
            ex.printStackTrace();
        }
    }
}

