package gtanks.battles.bots;

import gtanks.battles.BattlefieldModel;
import gtanks.battles.BattlefieldPlayerController;
import gtanks.lobby.LobbyManager;
import gtanks.users.User;

/**
 * Серверный танк-бот. Использует временный User и LobbyManager без сети и БД.
 * Бот не управляется сервером: только жизненный цикл спавна (как у игрока).
 */
public class BotPlayerController extends BattlefieldPlayerController {

    private final User botUser;
    // Жизненный цикл спавна: NEWCOME -> падение -> посадка -> ACTIVE
    public boolean spawnRequested = false;
    public boolean falling = false;
    public boolean grounded = false;
    public float verticalVelocity = 0.0f;
    public float groundZ = 0.0f;
    public long activateAt = 0L;
    public final long createdAt = System.currentTimeMillis();
    public boolean everSpawned = false;

    public BotPlayerController(BattlefieldModel battle, User botUser, String teamType) {
        super(new LobbyManager(null, botUser), battle, teamType);
        this.botUser = botUser;
    }

    public User getBotUser() {
        return this.botUser;
    }

    public boolean isBot() {
        return true;
    }
}
