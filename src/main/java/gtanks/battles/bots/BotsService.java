package gtanks.battles.bots;

import gtanks.battles.BattlefieldModel;
import gtanks.battles.BattlefieldPlayerController;
import gtanks.battles.managers.SpawnManager;
import gtanks.battles.tanks.math.Vector3;
import gtanks.commands.Type;
import gtanks.json.JSONUtils;
import gtanks.logger.Logger;
import gtanks.lobby.battles.BattleInfo;
import gtanks.services.LobbysServices;
import gtanks.users.User;
import gtanks.users.garage.items.Item;
import gtanks.users.locations.UserLocation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Создание, заполнение и замена серверных ботов.
 * Боты НЕ управляются сервером: никакого AI, движения и стрельбы.
 * Жизненный цикл полностью повторяет игрока:
 * init_bot_tank -> prepare_to_spawn -> spawn (клиент ставит танк на z+200) -> падение на грунт -> activate_tank.
 * Единственное отличие от игрока: у бота нет клиентской физики (чужие танки в клиенте кинематические),
 * поэтому падение и высоту покоя повторяет сервер — только по вертикали, без горизонтального движения.
 */
public final class BotsService {

    private static final Random RANDOM = new Random();
    private static final LobbysServices LOBBYS = LobbysServices.getInstance();
    private static final ScheduledExecutorService SCHEDULER = Executors.newScheduledThreadPool(1, runnable -> {
        Thread thread = new Thread(runnable, "Bots-Spawn");
        thread.setDaemon(true);
        return thread;
    });
    private static final ConcurrentHashMap<BattleInfo, ScheduledFuture<?>> TASKS = new ConcurrentHashMap<>();

    /** Задержка между init_bot_tank и prepare_to_spawn/spawn, чтобы клиент успел создать танк. */
    private static final long SPAWN_COMMAND_DELAY_MS = 350L;
    /** Задержка активации после посадки (у игрока клиент активируется сам после таймера). */
    private static final long ACTIVATE_DELAY_MS = 2000L;
    /** Гравитация клиента (BattlefieldModel.initPhysicsAndViewport: -1000). */
    private static final float GRAVITY = 1000.0f;
    /** Насколько выше поверхности спавнится танк (клиент добавляет столько же в spawn). */
    private static final float SPAWN_HEIGHT = 200.0f;
    /** Тик lifecycle, сек. */
    private static final float TICK_DT = 0.05f;
    /**
     * Подъём подвески: точка подвески гусениц в клиенте = -0.5*высоты корпуса + 5,
     * подвеска в покое держит луч на rayOptimalLength = 25.
     * Итого центр корпуса = поверхность + halfHeight + 20.
     */
    private static final float RAY_SUSPENSION_LIFT = 20.0f;

    /**
     * Половина высоты корпуса над поверхностью (без учёта подвески).
     * Уточняется по калибровке от живых игроков (лог CALIBRATION).
     */
    private static final HashMap<String, Float> HULL_HALF_HEIGHT = new HashMap<>();

    static {
        HULL_HALF_HEIGHT.put("wasp", 45.0f);
        HULL_HALF_HEIGHT.put("hornet", 48.0f);
        HULL_HALF_HEIGHT.put("hunter", 52.0f);
        HULL_HALF_HEIGHT.put("viking", 58.0f);
        HULL_HALF_HEIGHT.put("dictator", 62.0f);
        HULL_HALF_HEIGHT.put("titan", 68.0f);
        HULL_HALF_HEIGHT.put("mammoth", 75.0f);
        HULL_HALF_HEIGHT.put("praetorian", 60.0f);
        HULL_HALF_HEIGHT.put("ufo", 45.0f);
    }

    private BotsService() {
    }

    public static void startBattle(BattleInfo battleInfo) {
        if (battleInfo == null || !battleInfo.withBots) {
            return;
        }
        TASKS.computeIfAbsent(battleInfo, key -> SCHEDULER.scheduleAtFixedRate(
                () -> tickLifecycle(battleInfo),
                500L,
                (long) (TICK_DT * 1000.0f),
                TimeUnit.MILLISECONDS
        ));
    }

    public static void stopBattle(BattleInfo battleInfo) {
        ScheduledFuture<?> task = TASKS.remove(battleInfo);
        if (task != null) {
            task.cancel(false);
        }
    }

    public static void fillBattle(BattleInfo battleInfo) {
        if (battleInfo == null || battleInfo.model == null || !battleInfo.withBots) {
            return;
        }

        if (battleInfo.team) {
            fillTeam(battleInfo, "RED");
            fillTeam(battleInfo, "BLUE");
        } else {
            int target = Math.max(0, battleInfo.maxPeople - 1);
            while (battleInfo.model.players.size() < target) {
                sendBot(battleInfo, createBot(battleInfo.model, "NONE"));
                ++battleInfo.countPeople;
            }
        }
        notifyCounts(battleInfo);
        startBattle(battleInfo);
    }

    private static void fillTeam(BattleInfo battleInfo, String teamType) {
        int target = Math.max(0, battleInfo.maxPeople - 1);
        int current = teamType.equals("RED") ? battleInfo.redPeople : battleInfo.bluePeople;
        while (current < target) {
            sendBot(battleInfo, createBot(battleInfo.model, teamType));
            if (teamType.equals("RED")) {
                ++battleInfo.redPeople;
            } else {
                ++battleInfo.bluePeople;
            }
            ++current;
        }
    }

    /**
     * Убирает одного бота из указанной команды, чтобы освободить слот игроку.
     * Для DM teamType игнорируется.
     */
    public static boolean removeBotForHuman(BattleInfo battleInfo, String teamType) {
        if (battleInfo == null || battleInfo.model == null) {
            return false;
        }

        List<BotPlayerController> bots = new ArrayList<>();
        for (BattlefieldPlayerController controller : battleInfo.model.players.values()) {
            User user = controller.getUser();
            boolean isBotController = controller instanceof BotPlayerController;
            if (!isBotController && (user == null || !user.isBot())) {
                continue;
            }
            if (battleInfo.team && teamType != null && !teamType.equals(controller.playerTeamType)) {
                continue;
            }
            bots.add((BotPlayerController) controller);
        }
        if (bots.isEmpty()) {
            return false;
        }

        BotPlayerController bot = bots.get(RANDOM.nextInt(bots.size()));
        battleInfo.model.removeUser(bot, false);
        notifyCounts(battleInfo);
        return true;
    }

    /**
     * Возвращает бота в освободившийся слот после выхода игрока.
     */
    public static void refillBattle(BattleInfo battleInfo, String teamType) {
        if (battleInfo == null || battleInfo.model == null || !battleInfo.withBots) {
            return;
        }
        if (battleInfo.model.battleFinish) {
            return;
        }

        if (battleInfo.team) {
            String team = teamType == null || teamType.equals("NONE") ? "RED" : teamType;
            int target = Math.max(0, battleInfo.maxPeople - 1);
            int current = team.equals("RED") ? battleInfo.redPeople : battleInfo.bluePeople;
            if (current >= target) {
                return;
            }
            BotPlayerController bot = createBot(battleInfo.model, team);
            if (team.equals("RED")) {
                ++battleInfo.redPeople;
            } else {
                ++battleInfo.bluePeople;
            }
            sendBot(battleInfo, bot);
        } else {
            int target = Math.max(0, battleInfo.maxPeople - 1);
            if (battleInfo.countPeople >= target) {
                return;
            }
            BotPlayerController bot = createBot(battleInfo.model, "NONE");
            ++battleInfo.countPeople;
            sendBot(battleInfo, bot);
        }
        notifyCounts(battleInfo);
    }

    private static void sendBot(BattleInfo battleInfo, BotPlayerController bot) {
        String botJson = JSONUtils.parseTankData(
                battleInfo.model,
                bot,
                bot.getGarage(),
                bot.tank.position,
                true,
                battleInfo.model.incration,
                bot.tank.id,
                bot.getUser().getNickname(),
                bot.getUser().getRang()
        );
        battleInfo.model.sendToAllPlayers(Type.BATTLE, "init_bot_tank", botJson);

        // prepare_to_spawn + spawn — как у игрока (TankRespawnScheduler).
        // Клиент сам поставит танк на z + 200.
        SCHEDULER.schedule(() -> spawnBot(battleInfo, bot), SPAWN_COMMAND_DELAY_MS, TimeUnit.MILLISECONDS);
    }

    /**
     * Аналог SpawnTask у игрока: prepare_to_spawn + spawn с точкой спавна.
     */
    private static void spawnBot(BattleInfo battleInfo, BotPlayerController bot) {
        if (bot.battle == null || bot.tank == null || bot.tank.position == null) {
            return;
        }
        Vector3 pos = new Vector3(bot.tank.position.x, bot.tank.position.y, bot.groundZ);
        pos.rot = bot.tank.orientation == null ? 0.0 : bot.tank.orientation.z;
        String pose = pos.x + "@" + pos.y + "@" + pos.z + "@" + pos.rot;

        bot.battle.sendToAllPlayers(Type.BATTLE, "prepare_to_spawn", bot.tank.id, pose);
        bot.battle.sendToAllPlayers(Type.BATTLE, "spawn", JSONUtils.parseSpawnCommand(bot, pos));

        // У игрока танк роняет клиентская физика. У бота её нет — повторяем падение сервером
        // (только по вертикали, без какого-либо управления).
        bot.spawnRequested = true;
        Logger.debug("[BOTS] " + bot.getUser().getNickname() + ": spawn sent at "
                + pos.x + "@" + pos.y + "@" + pos.z);
    }

    /**
     * Хук из TankRespawnScheduler: сервер заспавнил бота (в т.ч. после смерти) —
     * запускаем серверное повторение падения.
     */
    public static void onBotSpawn(BattlefieldPlayerController bot) {
        if (bot instanceof BotPlayerController && bot.tank != null) {
            ((BotPlayerController) bot).spawnRequested = true;
        }
    }

    public static BotPlayerController createBot(BattlefieldModel battle, String teamType) {
        int minRank = Math.max(1, battle.battleInfo.minRank);
        int maxRank = Math.min(27, battle.battleInfo.maxRank <= 0 ? 27 : battle.battleInfo.maxRank);
        if (maxRank < minRank) {
            maxRank = minRank;
        }
        int rank = minRank + RANDOM.nextInt(maxRank - minRank + 1);
        return createBot(battle, teamType, rank);
    }

    public static BotPlayerController createBot(BattlefieldModel battle, String teamType, int rank) {
        String nickname = BotNameGenerator.nextName();
        User user = BotUserFactory.create(nickname, rank);
        BotPlayerController bot = new BotPlayerController(battle, user, teamType);
        Vector3 spawn = SpawnManager.getSpawnState(battle.battleInfo.map, teamType);
        // Копируем спавн-точку: мутация оригинала ломает спавны карты.
        // Высота спавна — как у игрока: ровно точка спавна.
        bot.groundZ = spawn.z;
        bot.tank.position = new Vector3(spawn.x, spawn.y, spawn.z + SPAWN_HEIGHT);
        bot.tank.position.rot = spawn.rot;
        bot.tank.orientation = new Vector3(0.0f, 0.0f, (float) spawn.rot);
        bot.tank.turretDir = spawn.rot;
        bot.tank.state = "newcome";
        Item hull = bot.getGarage() != null ? bot.getGarage().mountHull : null;
        Logger.debug("[BOTS] " + nickname + ": map=" + battle.battleInfo.map.id
                + " spawn=" + spawn.x + "@" + spawn.y + "@" + spawn.z
                + " hull=" + (hull == null ? "null" : hull.id));
        return bot;
    }

    /**
     * Только жизненный цикл спавна: падение на грунт и активация.
     * Никакого движения: скорость, поворот и путь боту не задаются.
     */
    private static void tickLifecycle(BattleInfo battleInfo) {
        BattlefieldModel model = battleInfo.model;
        if (model == null || model.battleFinish || model.players == null) {
            return;
        }
        for (BattlefieldPlayerController controller : model.players.values()) {
            if (!(controller instanceof BotPlayerController)) {
                continue;
            }
            updateLifecycle((BotPlayerController) controller);
        }
    }

    private static void updateLifecycle(BotPlayerController bot) {
        if (bot.tank == null || bot.tank.position == null || bot.battle == null) {
            return;
        }
        long now = System.currentTimeMillis();

        // Клиент получил spawn и ставит танк на z+200 — сервер повторяет падение с той же точки.
        // spawnRequested «сгорает», иначе цикл падение/посадка повторялся бы бесконечно.
        if (bot.spawnRequested && "newcome".equals(bot.tank.state) && !bot.falling) {
            bot.spawnRequested = false;
            startFall(bot);
        }

        if (bot.falling) {
            bot.verticalVelocity -= GRAVITY * TICK_DT;
            bot.tank.position.z += bot.verticalVelocity * TICK_DT;
            float rest = bot.groundZ + clearance(bot);
            if (bot.tank.position.z <= rest) {
                bot.tank.position.z = rest;
                bot.verticalVelocity = 0.0f;
                bot.falling = false;
                bot.grounded = true;
                bot.activateAt = now + ACTIVATE_DELAY_MS;
                Logger.debug("[BOTS] " + bot.getUser().getNickname() + ": landed z=" + bot.tank.position.z
                        + " groundZ=" + bot.groundZ);
            }
            bot.battle.sendToAllPlayers(Type.BATTLE, "move_bot", JSONUtils.parseBotMoveCommand(bot));
        }

        if (bot.grounded && "newcome".equals(bot.tank.state)
                && (bot.activateAt == 0L || now >= bot.activateAt)) {
            Logger.debug("[BOTS] " + bot.getUser().getNickname() + ": activate");
            bot.battle.activateTank(bot);
        }
    }

    /**
     * Начало падения: клонируем позицию, чтобы не мутировать спавн-точки карты.
     * Двигается только z; x/y и ориентация не меняются.
     */
    private static void startFall(BotPlayerController bot) {
        Vector3 current = bot.tank.position;
        // У игрока клиент роняет танк с z+200 от точки спавна.
        float ground = bot.grounded
                ? current.z
                : bot.groundZ;
        bot.groundZ = ground;
        bot.tank.position = new Vector3(current.x, current.y, bot.groundZ + SPAWN_HEIGHT);
        bot.tank.position.rot = current.rot;
        bot.verticalVelocity = 0.0f;
        bot.falling = true;
        bot.grounded = false;
        bot.activateAt = 0L;
        bot.everSpawned = true;
        Logger.debug("[BOTS] " + bot.getUser().getNickname() + ": falling from z=" + bot.tank.position.z
                + " groundZ=" + bot.groundZ);
    }

    private static float clearance(BotPlayerController bot) {
        Item hull = bot.getGarage() != null ? bot.getGarage().mountHull : null;
        return halfHeight(hull) + RAY_SUSPENSION_LIFT;
    }

    private static float halfHeight(Item hull) {
        if (hull != null && hull.id != null) {
            Float known = HULL_HALF_HEIGHT.get(hull.id);
            if (known != null) {
                return known;
            }
        }
        return 35.0f;
    }

    /**
     * Калибровка по живым игрокам: реальная высота центра корпуса над поверхностью.
     * Вызывается из parseAndMove, когда танк игрока стоит на месте.
     */
    private static final HashSet<String> CALIBRATED_HULLS = new HashSet<>();

    public static void observeHumanHeight(BattlefieldPlayerController controller) {
        if (controller == null || controller.tank == null
                || controller.tank.position == null || controller.tank.linVel == null
                || controller.getUser().isBot() || controller.getGarage() == null) {
            return;
        }
        Item hull = controller.getGarage().mountHull;
        if (hull == null || hull.id == null
                || CALIBRATED_HULLS.contains(hull.id)
                || Math.abs(controller.tank.linVel.x) > 5.0f
                || Math.abs(controller.tank.linVel.y) > 5.0f
                || Math.abs(controller.tank.linVel.z) > 5.0f) {
            return;
        }
        float z = controller.tank.position.z;
        // Поверхность берём как самый низкий уровень под танком, который он мог бы занимать:
        // используем ближайшую известную высоту спавна — просто логируем z для ручной сверки.
        CALIBRATED_HULLS.add(hull.id);
        Logger.debug("[CALIBRATION] hull=" + hull.id + " z=" + z);
    }

    private static void notifyCounts(BattleInfo battleInfo) {
        if (battleInfo.team) {
            LOBBYS.sendCommandToAllUsers(
                    Type.LOBBY,
                    UserLocation.BATTLESELECT,
                    "update_count_users_in_team_battle",
                    JSONUtils.parseUpdateCoundPeoplesCommand(battleInfo)
            );
        } else {
            LOBBYS.sendCommandToAllUsers(
                    Type.LOBBY,
                    UserLocation.BATTLESELECT,
                    "update_count_users_in_dm_battle",
                    battleInfo.battleId,
                    String.valueOf(battleInfo.countPeople)
            );
        }
    }
}
