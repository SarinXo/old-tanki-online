/*
 * Decompiled with CFR 0.150.
 */
package gtanks.battles.inventory;

import gtanks.battles.BattlefieldModel;
import gtanks.battles.BattlefieldPlayerController;
import gtanks.battles.effects.Effect;
import gtanks.battles.effects.impl.ArmorEffect;
import gtanks.battles.effects.impl.DamageEffect;
import gtanks.battles.effects.impl.HealthEffect;
import gtanks.battles.effects.impl.Mine;
import gtanks.battles.effects.impl.NitroEffect;
import gtanks.battles.tanks.math.Vector3;
import gtanks.commands.Type;
import gtanks.json.JSONUtils;
import gtanks.logger.Logger;
import gtanks.main.database.DatabaseManager;
import gtanks.main.database.impl.DatabaseManagerImpl;
import gtanks.services.annotations.ServicesInject;
import gtanks.users.garage.items.Item;

import java.util.Collections;

public class InventoryController {
    private static final String INIT_INVENTORY_COMAND = "init_inventory";
    private static final String ACTIVATE_ITEM_COMAND = "activate_item";
    private static final String ENABLE_EFFECT_COMAND = "enable_effect";
    @ServicesInject(target=DatabaseManagerImpl.class)
    private DatabaseManager database = DatabaseManagerImpl.instance();
    private BattlefieldPlayerController player;

    public InventoryController(BattlefieldPlayerController player) {
        this.player = player;
    }

    public void init() {
        if (!this.player.battle.battleInfo.isPaid) {
            this.player.send(Type.BATTLE, INIT_INVENTORY_COMAND, JSONUtils.parseInitInventoryComand(this.player.getGarage()));
        }
        else {
            this.player.send(Type.BATTLE, INIT_INVENTORY_COMAND, Collections.emptyList().toString());
        }
    }

    public void activateItem(String id, Vector3 tankPos) {
        BattlefieldPlayerController current = this.player;
        if (current == null || current.battle == null || current.tank == null || current.parentLobby == null) {
            return;
        }
        BattlefieldModel battle = current.battle;
        synchronized (battle.getStateLock()) {
            if (battle.isDestroyed() || current.battle != battle || current.tank == null || current.parentLobby == null) {
                return;
            }
            Item item = current.getGarage().getItemById(id);
            if (item == null || item.count < 1) {
                return;
            }
            Effect effect = this.getEffectById(id);
            if (effect == null) {
                return;
            }
            if (!current.tank.isUsedEffect(effect.getEffectType())) {
                effect.activate(current, true, tankPos);
                this.onActivatedItem(item, effect.getDurationTime());
                --item.count;
                if (item.count <= 0) {
                    current.getGarage().items.remove(item);
                }
                current.parentLobby.markGarageDirty();
            }
        }
    }

    private void onActivatedItem(Item item, int durationTime) {
        this.player.send(Type.BATTLE, ACTIVATE_ITEM_COMAND, item.id);
        this.player.battle.sendToAllPlayers(Type.BATTLE, ENABLE_EFFECT_COMAND, this.player.getUser().getNickname(), String.valueOf(item.index), String.valueOf(durationTime));
    }

    private Effect getEffectById(String id) {
        Effect effect = null;
        switch (id) {
            case "armor": {
                effect = new ArmorEffect();
                break;
            }
            case "double_damage": {
                effect = new DamageEffect();
                break;
            }
            case "n2o": {
                effect = new NitroEffect();
                break;
            }
            case "health": {
                effect = new HealthEffect();
                break;
            }
            case "mine": {
                effect = new Mine();
                break;
            }
            default: {
                Logger.log("Effect with id:" + id + " not found!");
            }
        }
        return effect;
    }
}

