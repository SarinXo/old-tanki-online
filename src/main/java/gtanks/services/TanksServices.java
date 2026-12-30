/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.services;

import gtanks.commands.Type;
import gtanks.lobby.LobbyManager;
import gtanks.logger.remote.RemoteDatabaseLogger;
import gtanks.main.database.DatabaseManager;
import gtanks.main.database.impl.DatabaseManagerImpl;
import gtanks.services.annotations.ServicesInject;
import gtanks.users.User;
import gtanks.utils.RankUtils;
import gtanks.commands.Type;
import gtanks.logger.Logger;
import java.util.Iterator;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class TanksServices {
    private static final TanksServices instance = new TanksServices();
    private static final ExecutorService RATING_UPDATER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "RatingDataUpdater");
        t.setDaemon(true);
        return t;
    });
    @ServicesInject(target=DatabaseManagerImpl.class)
    private final DatabaseManager database = DatabaseManagerImpl.instance();
    private final Set<LobbyManager> pendingRatingUpdates = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean ratingUpdateScheduled = new AtomicBoolean();

    public static TanksServices getInstance() {
        return instance;
    }

    public void addScore(LobbyManager lobby, int score) {
        if (lobby == null) {
            RemoteDatabaseLogger.error("TanksServices::addScore: lobby null!");
            return;
        }
        User user = lobby.getLocalUser();
        if (user == null) {
            RemoteDatabaseLogger.error("TanksServices::addScore: user null!");
            return;
        }
        // Опыт/очки растут в 10 раз быстрее
        score *= 10;
        user.addScore(score);
        boolean increase = user.getScore() >= user.getNextScore() && user.getRang() != 29;
        boolean fall = user.getScore() < RankUtils.getRankByIndex((int)user.getRang()).min;
        this.setBl(fall);
        if (increase || fall) {
            user.setRang(RankUtils.getNumberRank(RankUtils.getRankByScore(user.getScore())));
            user.setNextScore(user.getRang() == 26 ? RankUtils.getRankByIndex((int)user.getRang()).max : RankUtils.getRankByIndex((int)user.getRang()).max + 1);
            lobby.send(Type.LOBBY, "update_rang_progress", String.valueOf(10000));
            if (user.getRang() == 1) {
                lobby.sendAchievements();
                lobby.send(Type.BATTLE, "show_nube_new_rank");
                lobby.addCrystall(5);
            }
            lobby.send(Type.LOBBY, "update_rang", String.valueOf(user.getRang() + 1), String.valueOf(user.getNextScore()));
        }
        int update = RankUtils.getUpdateNumber(user.getScore());
        lobby.send(Type.LOBBY, "update_rang_progress", String.valueOf(update));
        lobby.send(Type.LOBBY, "add_score", String.valueOf(user.getScore()));
        lobby.markUserDirty();
    }

    public void addCrystall(LobbyManager lobby, int crystall) {
        if (lobby == null) {
            RemoteDatabaseLogger.error("TanksServices::addCrystall: lobby null!");
            return;
        }
        User user = lobby.getLocalUser();
        if (user == null) {
            RemoteDatabaseLogger.error("TanksServices::addCrystall: user null!");
            return;
        }
        user.addCrystall(crystall);
        lobby.send(Type.LOBBY, "add_crystall", String.valueOf(user.getCrystall()));
        lobby.markUserDirty();
    }

    public String setCrystall(String nickname, int value) {
        if (nickname == null || nickname.trim().isEmpty()) {
            return "Usage: setcry <nickname> <value>";
        }
        if (value < 0) {
            return "Crystal value must be >= 0.";
        }
        String nick = nickname.trim();
        LobbyManager online = LobbysServices.getInstance().getLobbyByNick(nick);
        if (online != null) {
            synchronized (online) {
                User user = online.getLocalUser();
                if (user != null) {
                    user.setCrystall(value);
                    if (online.battle != null) {
                        online.send(Type.BATTLE, "set_cry", String.valueOf(value));
                    } else {
                        online.send(Type.LOBBY, "add_crystall", String.valueOf(value));
                    }
                    this.database.update(user);
                    Logger.log("Admin set crystals for " + user.getNickname() + ": " + value);
                    return "Crystals set: " + user.getNickname() + " = " + value;
                }
            }
        }
        User user = this.database.getUserById(nick);
        if (user == null) {
            return "Player not found: " + nick;
        }
        user.setCrystall(value);
        this.database.update(user);
        Logger.log("Admin set crystals for offline player " + user.getNickname() + ": " + value);
        return "Crystals set: " + user.getNickname() + " = " + value;
    }

    public void dummyAddCrystall(LobbyManager lobby, int crystall) {
        if (lobby == null) {
            RemoteDatabaseLogger.error("TanksServices::addCrystall: lobby null!");
            return;
        }
        User user = lobby.getLocalUser();
        if (user == null) {
            RemoteDatabaseLogger.error("TanksServices::addCrystall: user null!");
            return;
        }
        lobby.send(Type.LOBBY, "add_crystall", String.valueOf(user.getCrystall()));
    }

    public void updateRatingData(LobbyManager controller) {
        if (controller == null || controller.getLocalUser() == null) {
            return;
        }
        User user = controller.getLocalUser();
        int kills = user.getKills();
        int deaths = user.getDeaths();
        double kd = deaths == 0 ? (double)kills : (double)kills / (double)deaths;
        user.setKd(kd);
        // Не держим боевой lock на время SQL-запроса места в рейтинге:
        // сразу отправляем актуальные rating/place, а место пересчитываем в фоне.
        controller.send(Type.LOBBY, "update_rating_data", String.valueOf(user.getRating()), String.valueOf(user.getPlace()));
        controller.markUserDirty();
        this.pendingRatingUpdates.add(controller);
        this.scheduleRatingUpdate();
    }

    private void scheduleRatingUpdate() {
        if (!this.ratingUpdateScheduled.compareAndSet(false, true)) {
            return;
        }
        try {
            RATING_UPDATER.execute(this::flushRatingUpdates);
        } catch (RuntimeException ex) {
            this.ratingUpdateScheduled.set(false);
            RemoteDatabaseLogger.error(ex);
        }
    }

    private void flushRatingUpdates() {
        try {
            while (true) {
                Iterator<LobbyManager> iterator = this.pendingRatingUpdates.iterator();
                if (!iterator.hasNext()) {
                    this.ratingUpdateScheduled.set(false);
                    if (this.pendingRatingUpdates.isEmpty() || !this.ratingUpdateScheduled.compareAndSet(false, true)) {
                        return;
                    }
                    continue;
                }
                LobbyManager lobby = iterator.next();
                iterator.remove();
                try {
                    User user = lobby.getLocalUser();
                    if (user == null) {
                        continue;
                    }
                    this.database.setPlace(user);
                    lobby.send(Type.LOBBY, "update_rating_data", String.valueOf(user.getRating()), String.valueOf(user.getPlace()));
                } catch (Exception ex) {
                    RemoteDatabaseLogger.error(ex);
                }
            }
        } catch (Throwable ex) {
            this.ratingUpdateScheduled.set(false);
            RemoteDatabaseLogger.error(ex instanceof Exception ? (Exception)ex : new RuntimeException(ex));
            if (!this.pendingRatingUpdates.isEmpty()) {
                this.scheduleRatingUpdate();
            }
        }
    }

    public void setBl(boolean bl) {
    }
}
