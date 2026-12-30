/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.battles.bonuses;

import gtanks.battles.BattlefieldModel;
import gtanks.battles.bonuses.Bonus;
import gtanks.battles.bonuses.BonusRegion;
import gtanks.battles.bonuses.BonusType;
import gtanks.battles.tanks.math.Vector3;
import gtanks.commands.Type;
import gtanks.system.timers.SystemTimerScheduler;
import gtanks.utils.RandomUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ScheduledFuture;

public class BonusesSpawnService {
    private static final int DISAPPEARING_TIME_DROP = 30;
    private static final int GOLD_SPAWN_DELAY_MIN = 10000;
    private static final int GOLD_SPAWN_DELAY_MAX = 23000;
    public volatile BattlefieldModel battlefieldModel;
    private final Random random = new Random();
    private int inc = 0;
    private int prevFund = 0;
    private int crystallFund;
    private int goldFund;
    private int giftFund;
    private int nextGoldFund;
    private int nextGiftFund;
    private volatile boolean running = true;
    private volatile ScheduledFuture<?> task;

    public BonusesSpawnService(BattlefieldModel model) {
        this.battlefieldModel = model;
        this.nextGoldFund = (int)RandomUtils.getRandom(1.0f, 700.0f);
        this.nextGiftFund = (int)RandomUtils.getRandom(1.0f, 700.0f);
    }

    public void start() {
        if (!this.running || this.task != null) {
            return;
        }
        this.task = SystemTimerScheduler.scheduleTaskWithFixedDelay(this::spawnTick, 5000L, 5000L);
    }

    public void stop() {
        this.running = false;
        this.battlefieldModel = null;
        ScheduledFuture<?> current = this.task;
        this.task = null;
        if (current != null) {
            current.cancel(false);
        }
    }

    private boolean isUsable(BattlefieldModel model) {
        return model != null && !model.isDestroyed() && model.battleInfo != null && model.players != null;
    }

    public void spawnRandomBonus() {
        BattlefieldModel model = this.battlefieldModel;
        if (!this.isUsable(model)) {
            return;
        }
        synchronized (model.getStateLock()) {
            if (!this.isUsable(model)) {
                return;
            }
            boolean wasSpawned = this.random.nextBoolean();
            if (model.battleInfo.withoutBonuses) {
                return;
            }
            if (wasSpawned && model.players.size() > 0) {
                int id = this.random.nextInt(5);
                BonusType bonusType = null;
                switch (id) {
                    case 0: {
                        bonusType = BonusType.NITRO;
                        break;
                    }
                    case 1: {
                        bonusType = BonusType.ARMOR;
                        break;
                    }
                    case 2: {
                        bonusType = BonusType.HEALTH;
                        break;
                    }
                    case 3: {
                        bonusType = BonusType.DAMAGE;
                        break;
                    }
                    case 4: {
                        bonusType = BonusType.NITRO;
                    }
                }
                int count = this.random.nextInt(4);
                for (int i = 0; i < count; ++i) {
                    if (!this.spawnBonus(bonusType)) {
                        break;
                    }
                }
            }
        }
    }

    public boolean spawnBonus(BonusType type) {
        BattlefieldModel model = this.battlefieldModel;
        if (!this.isUsable(model)) {
            return false;
        }
        synchronized (model.getStateLock()) {
            if (!this.isUsable(model) || model.battleInfo.map == null) {
                return false;
            }
            switch (type) {
                case GOLD: {
                    return this.spawnBonusInRegion(model, BonusType.GOLD, model.battleInfo.map.goldsRegions, 300);
                }
                case GIFT: {
                    if (model.battleInfo.map.goldsRegions.isEmpty()) {
                        return false;
                    }
                    List<List<BonusRegion>> allRegions = Arrays.asList(
                            model.battleInfo.map.goldsRegions,
                            model.battleInfo.map.crystallsRegions,
                            model.battleInfo.map.armorsRegions,
                            model.battleInfo.map.damagesRegions,
                            model.battleInfo.map.healthsRegions,
                            model.battleInfo.map.nitrosRegions);
                    ArrayList<BonusRegion> possibleRegions = new ArrayList<BonusRegion>();
                    for (List<BonusRegion> regions : allRegions) {
                        if (regions == model.battleInfo.map.goldsRegions || regions == model.battleInfo.map.crystallsRegions) {
                            continue;
                        }
                        possibleRegions.addAll(regions);
                    }
                    return this.spawnBonusInRegion(model, BonusType.GIFT, possibleRegions, 300);
                }
                case CRYSTALL: {
                    return this.spawnBonusInRegion(model, BonusType.CRYSTALL, model.battleInfo.map.crystallsRegions, 300);
                }
                case ARMOR: {
                    return this.spawnBonusInRegion(model, BonusType.ARMOR, model.battleInfo.map.armorsRegions, 30);
                }
                case DAMAGE: {
                    return this.spawnBonusInRegion(model, BonusType.DAMAGE, model.battleInfo.map.damagesRegions, 30);
                }
                case HEALTH: {
                    return this.spawnBonusInRegion(model, BonusType.HEALTH, model.battleInfo.map.healthsRegions, 30);
                }
                case NITRO: {
                    return this.spawnBonusInRegion(model, BonusType.NITRO, model.battleInfo.map.nitrosRegions, 30);
                }
                default: {
                    return false;
                }
            }
        }
    }

    public int spawnGoldBoxes(int count) {
        BattlefieldModel model = this.battlefieldModel;
        if (count <= 0 || !this.isUsable(model)) {
            return 0;
        }
        synchronized (model.getStateLock()) {
            if (!this.isUsable(model) || model.battleInfo.map == null) {
                return 0;
            }
            List<BonusRegion> free = this.getFreeRegions(model, model.battleInfo.map.goldsRegions);
            int planned = Math.min(count, free.size());
            if (planned <= 0) {
                return 0;
            }
            this.scheduleGoldSpawnLocked(model, planned);
            return planned;
        }
    }

    private void scheduleGoldSpawnLocked(BattlefieldModel model, int count) {
        // Штатный ивент золотого ящика: клиент показывает надпись, проигрывает звук
        // и только после задержки получает spawn_bonus.
        model.sendToAllPlayers(Type.BATTLE, "gold_spawn");
        int delay = (int)RandomUtils.getRandom(GOLD_SPAWN_DELAY_MIN, GOLD_SPAWN_DELAY_MAX);
        SystemTimerScheduler.scheduleTask(() -> {
            if (this.battlefieldModel != model || model.isDestroyed()) {
                return;
            }
            synchronized (model.getStateLock()) {
                if (this.battlefieldModel != model || model.isDestroyed()
                        || model.battleInfo == null || model.battleInfo.map == null) {
                    return;
                }
                for (int i = 0; i < count; ++i) {
                    if (!this.spawnBonus(BonusType.GOLD)) {
                        break;
                    }
                }
            }
        }, delay);
    }

    private boolean spawnBonusInRegion(BattlefieldModel model, BonusType bonusType, List<BonusRegion> regions, int disappearingTime) {
        BonusRegion region = this.pickFreeRegion(model, regions);
        if (region == null) {
            return false;
        }
        Bonus bonus = new Bonus(this.getRandomSpawnPostiton(region), bonusType, region);
        if (!model.spawnBonus(bonus, this.inc, disappearingTime)) {
            return false;
        }
        ++this.inc;
        return true;
    }

    private BonusRegion pickFreeRegion(BattlefieldModel model, List<BonusRegion> regions) {
        List<BonusRegion> free = this.getFreeRegions(model, regions);
        if (free.isEmpty()) {
            return null;
        }
        return free.get(this.random.nextInt(free.size()));
    }

    private List<BonusRegion> getFreeRegions(BattlefieldModel model, List<BonusRegion> regions) {
        if (regions == null || regions.isEmpty()) {
            return Collections.emptyList();
        }
        ArrayList<BonusRegion> free = new ArrayList<BonusRegion>(regions.size());
        for (BonusRegion region : regions) {
            if (region == null || free.contains(region) || this.isRegionOccupied(model, region)) {
                continue;
            }
            free.add(region);
        }
        return free;
    }

    private boolean isRegionOccupied(BattlefieldModel model, BonusRegion region) {
        if (model.activeBonuses == null) {
            return false;
        }
        for (Bonus active : model.activeBonuses.values()) {
            if (active != null && active.region != null
                    && (active.region == region || active.region.intersects(region))) {
                return true;
            }
        }
        return false;
    }

    public void battleFinished() {
        BattlefieldModel model = this.battlefieldModel;
        if (model == null) {
            return;
        }
        synchronized (model.getStateLock()) {
            this.prevFund = 0;
            this.crystallFund = 0;
            this.goldFund = 0;
            this.giftFund = 0;
            this.nextGoldFund = (int)RandomUtils.getRandom(1.0f, 700.0f);
            this.nextGiftFund = (int)RandomUtils.getRandom(1.0f, 700.0f);
        }
    }

    private Vector3 getRandomSpawnPostiton(BonusRegion region) {
        Vector3 f = new Vector3(0.0f, 0.0f, 0.0f);
        f.x = region.min.x + (region.max.x - region.min.x) * this.random.nextFloat();
        f.y = region.min.y + (region.max.y - region.min.y) * this.random.nextFloat();
        f.z = region.max.z;
        return f;
    }

    public void updatedFund() {
        BattlefieldModel model = this.battlefieldModel;
        if (!this.isUsable(model) || model.tanksKillModel == null) {
            return;
        }
        synchronized (model.getStateLock()) {
            if (!this.isUsable(model) || model.tanksKillModel == null) {
                return;
            }
            int deff = (int)model.tanksKillModel.getBattleFund() - this.prevFund;
            this.goldFund += deff;
            this.giftFund += deff;
            this.crystallFund += deff;
            if (this.goldFund >= this.nextGoldFund / 2) {
                this.scheduleGoldSpawnLocked(model, 1);
                this.nextGoldFund = (int)RandomUtils.getRandom(1.0f, 700.0f);
                this.goldFund = 0;
            }
            if (this.giftFund >= this.nextGiftFund / 2) {
                this.spawnBonus(BonusType.GIFT);
                this.nextGiftFund = (int)RandomUtils.getRandom(1.0f, 700.0f);
                this.giftFund = 0;
            }
            if (this.crystallFund >= 6) {
                int count = (int)RandomUtils.getRandom(1.0f, 6.0f);
                for (int i = 0; i < count; ++i) {
                    if (!this.spawnBonus(BonusType.CRYSTALL)) {
                        break;
                    }
                }
                this.crystallFund = 0;
            }
            this.prevFund = (int)model.tanksKillModel.getBattleFund();
        }
    }

    private void spawnTick() {
        if (!this.running) {
            this.stop();
            return;
        }
        BattlefieldModel model = this.battlefieldModel;
        if (!this.isUsable(model)) {
            this.stop();
            return;
        }
        synchronized (model.getStateLock()) {
            if (!this.isUsable(model) || model.battleInfo.map == null) {
                this.stop();
                return;
            }
            if (model.battleInfo.map.crystallsRegions.size() <= 0 && model.battleInfo.map.goldsRegions.size() <= 0) {
                this.battlefieldModel = null;
                this.stop();
                return;
            }
        }
        if (this.running) {
            this.spawnRandomBonus();
        }
    }
}
