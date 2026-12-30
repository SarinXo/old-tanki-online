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
import java.util.List;
import java.util.Random;
import java.util.concurrent.ScheduledFuture;

public class BonusesSpawnService {
    private static final int DISAPPEARING_TIME_DROP = 30;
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
                    this.spawnBonus(bonusType);
                }
            }
        }
    }

    public void spawnBonus(BonusType type) {
        BattlefieldModel model = this.battlefieldModel;
        if (!this.isUsable(model)) {
            return;
        }
        synchronized (model.getStateLock()) {
            if (!this.isUsable(model) || model.battleInfo.map == null) {
                return;
            }
            List<List> allRegions = Arrays.asList(model.battleInfo.map.goldsRegions, model.battleInfo.map.crystallsRegions, model.battleInfo.map.armorsRegions, model.battleInfo.map.damagesRegions, model.battleInfo.map.healthsRegions, model.battleInfo.map.nitrosRegions);
            switch (type) {
                case GOLD: {
                    if (model.battleInfo.map.goldsRegions.size() <= 0) break;
                    int index = this.random.nextInt(model.battleInfo.map.goldsRegions.size());
                    BonusRegion region = model.battleInfo.map.goldsRegions.get(index);
                    Bonus bonus = new Bonus(this.getRandomSpawnPostiton(region), BonusType.GOLD);
                    model.spawnBonus(bonus, this.inc, 300);
                    break;
                }
                case GIFT: {
                    ArrayList<List> availableRegions = new ArrayList<List>(allRegions);
                    availableRegions.remove(model.battleInfo.map.goldsRegions);
                    availableRegions.remove(model.battleInfo.map.crystallsRegions);
                    ArrayList possibleRegions = new ArrayList();
                    for (List regions : availableRegions) {
                        possibleRegions.addAll(regions);
                    }
                    if (model.battleInfo.map.goldsRegions.size() <= 0 || possibleRegions.isEmpty()) break;
                    int index = this.random.nextInt(possibleRegions.size());
                    BonusRegion region = (BonusRegion)possibleRegions.get(index);
                    Bonus bonus = new Bonus(this.getRandomSpawnPostiton(region), BonusType.GIFT);
                    model.spawnBonus(bonus, this.inc, 300);
                    break;
                }
                case CRYSTALL: {
                    if (model.battleInfo.map.crystallsRegions.size() <= 0) break;
                    int index = this.random.nextInt(model.battleInfo.map.crystallsRegions.size());
                    BonusRegion region = model.battleInfo.map.crystallsRegions.get(index);
                    Bonus bonus = new Bonus(this.getRandomSpawnPostiton(region), BonusType.CRYSTALL);
                    model.spawnBonus(bonus, this.inc, 300);
                    break;
                }
                case ARMOR: {
                    if (model.battleInfo.map.armorsRegions.size() <= 0) break;
                    int index = this.random.nextInt(model.battleInfo.map.armorsRegions.size());
                    BonusRegion region = model.battleInfo.map.armorsRegions.get(index);
                    Bonus bonus = new Bonus(this.getRandomSpawnPostiton(region), BonusType.ARMOR);
                    model.spawnBonus(bonus, this.inc, 30);
                    break;
                }
                case DAMAGE: {
                    if (model.battleInfo.map.damagesRegions.size() <= 0) break;
                    int index = this.random.nextInt(model.battleInfo.map.damagesRegions.size());
                    BonusRegion region = model.battleInfo.map.damagesRegions.get(index);
                    Bonus bonus = new Bonus(this.getRandomSpawnPostiton(region), BonusType.DAMAGE);
                    model.spawnBonus(bonus, this.inc, 30);
                    break;
                }
                case HEALTH: {
                    if (model.battleInfo.map.healthsRegions.size() <= 0) break;
                    int index = this.random.nextInt(model.battleInfo.map.healthsRegions.size());
                    BonusRegion region = model.battleInfo.map.healthsRegions.get(index);
                    Bonus bonus = new Bonus(this.getRandomSpawnPostiton(region), BonusType.HEALTH);
                    model.spawnBonus(bonus, this.inc, 30);
                    break;
                }
                case NITRO: {
                    if (model.battleInfo.map.nitrosRegions.size() <= 0) break;
                    int index = this.random.nextInt(model.battleInfo.map.nitrosRegions.size());
                    BonusRegion region = model.battleInfo.map.nitrosRegions.get(index);
                    Bonus bonus = new Bonus(this.getRandomSpawnPostiton(region), BonusType.NITRO);
                    model.spawnBonus(bonus, this.inc, 30);
                }
            }
            ++this.inc;
        }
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
                model.sendToAllPlayers(Type.BATTLE, "gold_spawn");
                SystemTimerScheduler.scheduleTask(() -> {
                    if (this.battlefieldModel != model || model.isDestroyed()) {
                        return;
                    }
                    synchronized (model.getStateLock()) {
                        if (this.battlefieldModel == model && !model.isDestroyed()) {
                            this.spawnBonus(BonusType.GOLD);
                        }
                    }
                }, (int)RandomUtils.getRandom(10000.0f, 23000.0f));
                this.nextGoldFund = (int)RandomUtils.getRandom(1.0f, 700.0f);
                this.goldFund = 0;
            }
            if (this.giftFund >= this.nextGiftFund / 2) {
                this.spawnBonus(BonusType.GIFT);
                this.nextGiftFund = (int)RandomUtils.getRandom(1.0f, 700.0f);
                this.giftFund = 0;
            }
            if (this.crystallFund >= 6) {
                for (int i = 0; i < (int)RandomUtils.getRandom(1.0f, 6.0f); ++i) {
                    this.spawnBonus(BonusType.CRYSTALL);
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
