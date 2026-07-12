package fr.codingdiligence.oxariaEvolutifs.manager;

import fr.codingdiligence.oxariaEvolutifs.OxariaEvolutifs;
import fr.codingdiligence.oxariaEvolutifs.hooks.OxariaPetsBridge;
import fr.codingdiligence.oxariaEvolutifs.util.MessageUtil;
import net.milkbowl.vault.economy.EconomyResponse;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class EvolvingItemManager {

    private final OxariaEvolutifs plugin;

    private final NamespacedKey itemIdKey;
    private final NamespacedKey levelKey;
    private final NamespacedKey xpKey;
    private final NamespacedKey lavaSpeedMultiplierKey;
    private final NamespacedKey minedBlocksKey;
    private final NamespacedKey miningMoneyCentsKey;
    private final NamespacedKey minedIronOreKey;
    private final NamespacedKey minedDiamondOreKey;
    private final NamespacedKey minedEmeraldOreKey;
    private final NamespacedKey minedCoalOreKey;
    private final NamespacedKey harvestedWheatKey;
    private final NamespacedKey harvestedNetherWartKey;
    private final NamespacedKey harvestedPumpkinKey;
    private final NamespacedKey harvestedMelonKey;
    private final NamespacedKey arrowsShotKey;
    private final NamespacedKey bowMobKillsKey;
    private final NamespacedKey minerJobLevelKey;
    private final NamespacedKey autoSellEnabledKey;
    private final NamespacedKey silkTouchEnabledKey;
    private final NamespacedKey fireAspectEnabledKey;

    private final Set<String> itemIds = new HashSet<>();

    public EvolvingItemManager(OxariaEvolutifs plugin) {
        this.plugin = plugin;
        this.itemIdKey = new NamespacedKey(plugin, "item_id");
        this.levelKey = new NamespacedKey(plugin, "level");
        this.xpKey = new NamespacedKey(plugin, "xp");
        this.minedBlocksKey = new NamespacedKey(plugin, "req_mined_blocks");
        this.miningMoneyCentsKey = new NamespacedKey(plugin, "req_mining_money_cents");
        this.minedIronOreKey = new NamespacedKey(plugin, "req_mined_iron_ore");
        this.minedDiamondOreKey = new NamespacedKey(plugin, "req_mined_diamond_ore");
        this.minedEmeraldOreKey = new NamespacedKey(plugin, "req_mined_emerald_ore");
        this.minedCoalOreKey = new NamespacedKey(plugin, "req_mined_coal_ore");
        this.harvestedWheatKey = new NamespacedKey(plugin, "req_harvested_wheat");
        this.harvestedNetherWartKey = new NamespacedKey(plugin, "req_harvested_nether_wart");
        this.harvestedPumpkinKey = new NamespacedKey(plugin, "req_harvested_pumpkin");
        this.harvestedMelonKey = new NamespacedKey(plugin, "req_harvested_melon");
        this.arrowsShotKey = new NamespacedKey(plugin, "req_arrows_shot");
        this.bowMobKillsKey = new NamespacedKey(plugin, "req_bow_mob_kills");
        this.minerJobLevelKey = new NamespacedKey(plugin, "req_miner_job_level");
        this.autoSellEnabledKey = new NamespacedKey(plugin, "auto_sell_enabled");
        this.silkTouchEnabledKey = new NamespacedKey(plugin, "silk_touch_enabled");
        this.fireAspectEnabledKey = new NamespacedKey(plugin, "fire_aspect_enabled");

        NamespacedKey key = NamespacedKey.fromString("oxariafishing:lava_speed_multiplier");
        this.lavaSpeedMultiplierKey = key == null ? new NamespacedKey(plugin, "lava_speed_multiplier") : key;
    }

    public void reload() {
        itemIds.clear();

        ConfigurationSection section = plugin.getConfig().getConfigurationSection("items");

        if (section == null) {
            plugin.getLogger().warning("Aucune section items dans config.yml.");
            return;
        }

        itemIds.addAll(section.getKeys(false));
        plugin.getLogger().info(itemIds.size() + " item(s) evolutif(s) chargé(s).");
    }

    public Set<String> getItemIds() {
        return Collections.unmodifiableSet(itemIds);
    }

    public boolean exists(String id) {
        return itemIds.contains(id);
    }

    /**
     * Un item désactivé reste connu du plugin et peut toujours être donné,
     * mais ses mécaniques évolutives ne sont plus exécutées.
     */
    public boolean isItemEnabled(String id) {
        if (id == null || !exists(id)) {
            return false;
        }

        return plugin.getConfig().getBoolean("items." + id + ".enabled", true);
    }

    public boolean isItemEnabled(ItemStack item) {
        return hasEvolvingData(item) && isItemEnabled(getRawItemId(item));
    }

    public boolean isActiveEvolvingItem(ItemStack item) {
        return isEvolvingItem(item);
    }

    /**
     * Rafraîchit tous les items évolutifs actuellement présents dans
     * l'inventaire du joueur. Cela retire notamment les tags d'effets externes
     * (comme la pêche dans la lave) lorsqu'un item vient d'être désactivé.
     */
    public int refreshPlayerItems(Player player) {
        if (player == null) {
            return 0;
        }

        int refreshed = 0;
        ItemStack[] contents = player.getInventory().getContents();

        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];

            if (!hasEvolvingData(item)) {
                continue;
            }

            refreshItem(player, item);
            player.getInventory().setItem(slot, item);
            refreshed++;
        }

        if (refreshed > 0) {
            player.updateInventory();
        }

        return refreshed;
    }

    public int refreshOnlineItems() {
        int refreshed = 0;

        for (Player player : Bukkit.getOnlinePlayers()) {
            refreshed += refreshPlayerItems(player);
        }

        return refreshed;
    }

    public ItemStack buildItem(String id, int level) {
        if (!exists(id)) {
            return null;
        }

        int maxLevel = getMaxLevel(id);
        level = Math.max(1, Math.min(level, maxLevel));

        String materialName = plugin.getConfig().getString("items." + id + ".material", "STONE");
        Material material = Material.matchMaterial(materialName);

        if (material == null) {
            material = Material.STONE;
        }

        ItemStack item = new ItemStack(material);
        setData(item, id, level, 0);
        refreshItem(null, item);

        return item;
    }

    public void refreshItem(ItemStack item) {
        refreshItem(null, item);
    }

    public void refreshItem(Player player, ItemStack item) {
        if (!hasEvolvingData(item)) {
            return;
        }

        String id = getItemId(item);
        if (id == null) return;
        int level = getLevel(item);
        int xp = getXp(item);

        ConfigurationSection levelSection = getLevelSection(id, level);

        if (levelSection == null) {
            return;
        }

        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return;
        }

        String name = levelSection.getString("name", id);
        meta.displayName(MessageUtil.component(applyPlaceholders(player, item, id, level, xp, name)));

        ArrayList<Component> lore = new ArrayList<>();
        for (String line : levelSection.getStringList("lore")) {
            lore.add(MessageUtil.component(applyPlaceholders(player, item, id, level, xp, line)));
        }

        if (hasAutoSellEffect(id, level)) {
            boolean autoSellEnabled = isAutoSellEnabled(item);
            lore.add(MessageUtil.component(""));
            lore.add(MessageUtil.component("&7Auto-sell: " + (autoSellEnabled ? "&aActivé" : "&cDésactivé")));
            lore.add(MessageUtil.component("&8Shift + clic droit pour modifier."));
        }

        meta.lore(lore);

        if (levelSection.contains("custom-model-data")) {
            int customModelData = levelSection.getInt("custom-model-data", 0);

            if (customModelData > 0) {
                meta.setCustomModelData(customModelData);
            } else {
                meta.setCustomModelData(null);
            }
        }

        meta.setUnbreakable(levelSection.getBoolean("unbreakable", false));

        if (meta instanceof Damageable damageable) {
            damageable.setDamage(0);
        }

        for (Enchantment enchantment : new HashSet<>(meta.getEnchants().keySet())) {
            meta.removeEnchant(enchantment);
        }

        ConfigurationSection enchants = levelSection.getConfigurationSection("enchants");

        if (enchants != null) {
            for (String enchantName : enchants.getKeys(false)) {
                if ("silk_touch".equalsIgnoreCase(enchantName) && hasSilkTouchToggleFeature(item)) {
                    continue;
                }

                if ("fire_aspect".equalsIgnoreCase(enchantName) && hasFireAspectToggleFeature(item)) {
                    continue;
                }

                Enchantment enchantment = getEnchantment(enchantName);

                if (enchantment == null) {
                    plugin.getLogger().warning("Enchantement invalide: " + enchantName + " pour " + id);
                    continue;
                }

                meta.addEnchant(enchantment, enchants.getInt(enchantName, 1), true);
            }
        }

        if (hasSilkTouchToggleFeature(item) && isSilkTouchEnabled(item)) {
            Enchantment silkTouch = getEnchantment("silk_touch");

            if (silkTouch != null) {
                meta.addEnchant(silkTouch, 1, true);
            }
        }

        if (enchants != null && hasFireAspectToggleFeature(item) && isFireAspectEnabled(item)) {
            int fireLevel = Math.max(0, enchants.getInt("fire_aspect", 0));

            if (fireLevel > 0) {
                Enchantment fireAspect = getEnchantment("fire_aspect");

                if (fireAspect != null) {
                    meta.addEnchant(fireAspect, fireLevel, true);
                }
            }
        }

        applyLavaFishingTag(meta, id, level);

        item.setItemMeta(meta);
    }

    private void applyLavaFishingTag(ItemMeta meta, String id, int level) {
        ConfigurationSection effect = getEffectSection(id, level, "LAVA_FISHING_SPEED");

        if (effect == null || !effect.getBoolean("enabled", false)) {
            meta.getPersistentDataContainer().remove(lavaSpeedMultiplierKey);
            return;
        }

        double multiplier = Math.max(0.1, effect.getDouble("multiplier", 1.0));

        meta.getPersistentDataContainer().set(
                lavaSpeedMultiplierKey,
                PersistentDataType.DOUBLE,
                multiplier
        );
    }

    public void addXp(Player player, ItemStack item, int amount) {
        addXp(player, item, amount, 1);
    }

    /**
     * Ajoute l'XP en une seule actualisation d'item pour plusieurs actions.
     * actionCount sert à conserver l'XP des pets qui était auparavant donnée
     * une fois par bloc.
     */
    public void addXp(Player player, ItemStack item, int amount, int actionCount) {
        if (amount <= 0 || !hasEvolvingData(item)) {
            return;
        }

        String id = getItemId(item);

        if (!isItemEnabled(id)) {
            return;
        }

        if (!plugin.getConfig().getBoolean("items." + id + ".xp.enabled", true)) {
            return;
        }

        if (player != null) {
            rememberMinerJobLevel(player, item, id);
        }

        String toolType = resolveToolType(id, item);
        int finalAmount = OxariaPetsBridge.applyEvolutiveToolXpBonus(player, toolType, amount);

        int oldLevel = getLevel(item);
        int maxLevel = getMaxLevel(id);

        int newXp = getXp(item) + finalAmount;
        int newLevel = oldLevel;

        while (newLevel < maxLevel) {
            int nextLevel = newLevel + 1;
            int required = getRequiredXp(id, nextLevel);

            if (newXp < required) {
                break;
            }

            if (player != null && !meetsRequirementsForNextLevel(player, item, id, nextLevel)) {
                break;
            }

            newLevel++;
        }

        setData(item, id, newLevel, newXp);
        refreshItem(player, item);

        OxariaPetsBridge.giveEvolutivePetXp(player, toolType, Math.max(1, actionCount));

        if (newLevel > oldLevel && player != null) {
            String msg = MessageUtil.message(plugin, "level-up")
                    .replace("{item}", id)
                    .replace("{level}", String.valueOf(newLevel));

            MessageUtil.send(player, msg);
        }

        if (player != null && plugin.getConfig().getBoolean("settings.auto-save-refresh", true)) {
            player.updateInventory();
        }
    }

    private String resolveToolType(String id, ItemStack item) {
        String rawId = id == null ? "" : id.toLowerCase(Locale.ROOT);

        if (rawId.contains("pickaxe") || rawId.contains("pioche")) {
            return "pickaxe";
        }

        if (rawId.contains("axe") || rawId.contains("hache")) {
            return "axe";
        }

        if (rawId.contains("hoe") || rawId.contains("houe")) {
            return "hoe";
        }

        if (rawId.contains("sword") || rawId.contains("epee") || rawId.contains("épée")) {
            return "sword";
        }

        if (rawId.contains("bow") || rawId.contains("arc")) {
            return "bow";
        }

        if (rawId.contains("rod") || rawId.contains("canne")) {
            return "rod";
        }

        if (rawId.contains("shovel") || rawId.contains("pelle")) {
            return "shovel";
        }

        if (item == null) {
            return "unknown";
        }

        Material material = item.getType();
        String materialName = material.name().toLowerCase(Locale.ROOT);

        if (materialName.endsWith("_pickaxe")) {
            return "pickaxe";
        }

        if (materialName.endsWith("_axe")) {
            return "axe";
        }

        if (materialName.endsWith("_hoe")) {
            return "hoe";
        }

        if (materialName.endsWith("_sword")) {
            return "sword";
        }

        if (material == Material.BOW) {
            return "bow";
        }

        if (material == Material.FISHING_ROD) {
            return "rod";
        }

        if (materialName.endsWith("_shovel")) {
            return "shovel";
        }

        return rawId.isBlank() ? "unknown" : rawId;
    }

    private void setData(ItemStack item, String id, int level, int xp) {
        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return;
        }

        meta.getPersistentDataContainer().set(itemIdKey, PersistentDataType.STRING, id);
        meta.getPersistentDataContainer().set(levelKey, PersistentDataType.INTEGER, level);
        meta.getPersistentDataContainer().set(xpKey, PersistentDataType.INTEGER, xp);

        meta.getPersistentDataContainer().set(
                new NamespacedKey(plugin, "evo_version"),
                PersistentDataType.INTEGER,
                1
        );

        item.setItemMeta(meta);
    }

    /**
     * Retourne true uniquement si l'item possède les données évolutives ET si
     * son type est actuellement activé dans la configuration.
     *
     * Les listeners historiques utilisent cette méthode : cela permet de
     * couper toutes les mécaniques d'un item sans supprimer l'objet ni
     * empêcher `/oei give`.
     */
    public boolean isEvolvingItem(ItemStack item) {
        if (!hasEvolvingData(item)) {
            return false;
        }

        String id = getRawItemId(item);

        if (!isItemEnabled(id)) {
            removeExternalEffectTags(item);
            return false;
        }

        return true;
    }

    /**
     * Vérifie uniquement la présence des données persistantes du plugin,
     * même lorsque l'item est désactivé.
     */
    public boolean hasEvolvingData(ItemStack item) {
        if (item == null || item.getType() == Material.AIR || !item.hasItemMeta()) {
            return false;
        }

        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return false;
        }

        return meta.getPersistentDataContainer().has(itemIdKey, PersistentDataType.STRING);
    }

    private String getRawItemId(ItemStack item) {
        if (!hasEvolvingData(item)) {
            return null;
        }

        ItemMeta meta = item.getItemMeta();
        return meta == null
                ? null
                : meta.getPersistentDataContainer().get(itemIdKey, PersistentDataType.STRING);
    }

    private void removeExternalEffectTags(ItemStack item) {
        ItemMeta meta = item.getItemMeta();

        if (meta == null || !meta.getPersistentDataContainer().has(lavaSpeedMultiplierKey)) {
            return;
        }

        meta.getPersistentDataContainer().remove(lavaSpeedMultiplierKey);
        item.setItemMeta(meta);
    }

    public String getItemId(ItemStack item) {
        return getRawItemId(item);
    }

    public int getLevel(ItemStack item) {
        if (!hasEvolvingData(item)) {
            return 1;
        }

        ItemMeta meta = item.getItemMeta();
        Integer level = meta == null
                ? null
                : meta.getPersistentDataContainer().get(levelKey, PersistentDataType.INTEGER);
        return level == null ? 1 : level;
    }

    public int getXp(ItemStack item) {
        if (!hasEvolvingData(item)) {
            return 0;
        }

        ItemMeta meta = item.getItemMeta();
        Integer xp = meta == null
                ? null
                : meta.getPersistentDataContainer().get(xpKey, PersistentDataType.INTEGER);
        return xp == null ? 0 : xp;
    }

    public int getMaxLevel(String id) {
        return Math.max(1, plugin.getConfig().getInt("items." + id + ".max-level", 1));
    }

    public int getRequiredXp(String id, int level) {
        return plugin.getConfig().getInt("items." + id + ".levels." + level + ".required-xp", 0);
    }

    public double getEvolutionCost(String id, int level) {
        return Math.max(0.0, plugin.getConfig().getDouble("items." + id + ".levels." + level + ".evolution-cost", 0.0));
    }

    public double getEvolutionCost(ItemStack item) {
        if (!hasEvolvingData(item)) {
            return 0.0;
        }

        String id = getItemId(item);

        if (id == null) {
            return 0.0;
        }

        return getEvolutionCost(id, getLevel(item));
    }

    public boolean canEvolveWithRequirements(Player player, ItemStack item) {
        if (player == null || !hasEvolvingData(item)) {
            return false;
        }

        String id = getItemId(item);

        if (id == null || !isItemEnabled(id)) {
            return false;
        }

        int level = getLevel(item);

        if (level >= getMaxLevel(id)) {
            return false;
        }

        return meetsRequirementsForNextLevel(player, item, id, level + 1);
    }

    public boolean purchaseEvolution(Player player, ItemStack item) {
        if (player == null || item == null || !hasEvolvingData(item)) {
            return false;
        }

        String id = getItemId(item);

        if (id == null || !isItemEnabled(id)) {
            return false;
        }

        int level = getLevel(item);
        int maxLevel = getMaxLevel(id);

        if (level >= maxLevel) {
            MessageUtil.send(player, MessageUtil.message(plugin, "evolution-gui-max-level"));
            return false;
        }

        if (!meetsRequirementsForNextLevel(player, item, id, level + 1)) {
            MessageUtil.send(player, MessageUtil.message(plugin, "evolution-gui-requirements-missing"));
            return false;
        }

        double cost = getEvolutionCost(id, level);

        if (cost <= 0.0) {
            MessageUtil.send(player, MessageUtil.message(plugin, "evolution-gui-no-cost"));
            return false;
        }

        if (plugin.getEconomy() == null) {
            MessageUtil.send(player, MessageUtil.message(plugin, "evolution-gui-no-economy"));
            return false;
        }

        double balance = plugin.getEconomy().getBalance(player);

        if (balance < cost) {
            MessageUtil.send(player, MessageUtil.message(plugin, "evolution-gui-no-money")
                    .replace("{cost}", formatCurrency(cost))
                    .replace("{balance}", formatCurrency(balance)));
            return false;
        }

        EconomyResponse response = plugin.getEconomy().withdrawPlayer(player, cost);

        if (response == null || !response.transactionSuccess()) {
            MessageUtil.send(player, MessageUtil.message(plugin, "evolution-gui-withdraw-failed"));
            return false;
        }

        int xp = getXp(item);
        setData(item, id, level + 1, xp);
        refreshItem(player, item);

        if (plugin.getConfig().getBoolean("settings.auto-save-refresh", true)) {
            player.updateInventory();
        }

        MessageUtil.send(player, MessageUtil.message(plugin, "evolution-gui-success")
                .replace("{item}", id)
                .replace("{level}", String.valueOf(level + 1))
                .replace("{cost}", formatCurrency(cost)));

        return true;
    }

    private String formatCurrency(double amount) {
        return formatNumber(Math.round(amount));
    }

    public ConfigurationSection getLevelSection(String id, int level) {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("items." + id + ".levels." + level);

        if (section != null) {
            return section;
        }

        return plugin.getConfig().getConfigurationSection("items." + id + ".levels.1");
    }

    public ConfigurationSection getEffectSection(ItemStack item, String effectName) {
        if (!hasEvolvingData(item)) {
            return null;
        }

        return getEffectSection(getItemId(item), getLevel(item), effectName);
    }

    public ConfigurationSection getEffectSection(String id, int level, String effectName) {
        if (!isItemEnabled(id)) {
            return null;
        }

        return plugin.getConfig().getConfigurationSection(
                "items." + id + ".levels." + level + ".effects." + effectName
        );
    }

    public boolean isEffectEnabled(ItemStack item, String effectName) {
        ConfigurationSection section = getEffectSection(item, effectName);
        return section != null && section.getBoolean("enabled", false);
    }

    public boolean hasAutoSellFeature(ItemStack item) {
        if (!hasEvolvingData(item)) {
            return false;
        }

        String id = getItemId(item);

        if (id == null) {
            return false;
        }

        return hasAutoSellEffect(id, getLevel(item));
    }

    public boolean isAutoSellEnabled(ItemStack item) {
        if (!hasAutoSellFeature(item)) {
            return false;
        }

        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return false;
        }

        Integer value = meta.getPersistentDataContainer().get(autoSellEnabledKey, PersistentDataType.INTEGER);
        return value == null || value == 1;
    }

    public boolean setAutoSellEnabled(Player player, ItemStack item, boolean enabled) {
        if (!hasAutoSellFeature(item)) {
            return false;
        }

        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return false;
        }

        meta.getPersistentDataContainer().set(
                autoSellEnabledKey,
                PersistentDataType.INTEGER,
                enabled ? 1 : 0
        );
        item.setItemMeta(meta);
        refreshItem(player, item);
        return true;
    }

    public boolean hasSilkTouchToggleFeature(ItemStack item) {
        if (!hasAutoSellFeature(item)) {
            return false;
        }

        return item.getType().name().endsWith("_PICKAXE");
    }

    public boolean isSilkTouchEnabled(ItemStack item) {
        if (!hasSilkTouchToggleFeature(item)) {
            return false;
        }

        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return false;
        }

        Integer value = meta.getPersistentDataContainer().get(silkTouchEnabledKey, PersistentDataType.INTEGER);
        return value != null && value == 1;
    }

    public boolean setSilkTouchEnabled(Player player, ItemStack item, boolean enabled) {
        if (!hasSilkTouchToggleFeature(item)) {
            return false;
        }

        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return false;
        }

        meta.getPersistentDataContainer().set(
                silkTouchEnabledKey,
                PersistentDataType.INTEGER,
                enabled ? 1 : 0
        );
        item.setItemMeta(meta);
        refreshItem(player, item);
        return true;
    }

    public boolean hasFireAspectToggleFeature(ItemStack item) {
        if (!hasAutoSellFeature(item)) {
            return false;
        }

        return item.getType().name().endsWith("_SWORD");
    }

    public boolean isFireAspectEnabled(ItemStack item) {
        if (!hasFireAspectToggleFeature(item)) {
            return false;
        }

        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return false;
        }

        Integer value = meta.getPersistentDataContainer().get(fireAspectEnabledKey, PersistentDataType.INTEGER);
        return value == null || value == 1;
    }

    public boolean setFireAspectEnabled(Player player, ItemStack item, boolean enabled) {
        if (!hasFireAspectToggleFeature(item)) {
            return false;
        }

        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return false;
        }

        meta.getPersistentDataContainer().set(
                fireAspectEnabledKey,
                PersistentDataType.INTEGER,
                enabled ? 1 : 0
        );
        item.setItemMeta(meta);
        refreshItem(player, item);
        return true;
    }

    public int getXpPerBlock(String id) {
        return plugin.getConfig().getInt("items." + id + ".xp.per-block-break", 0);
    }

    public int getXpPerFish(String id) {
        return plugin.getConfig().getInt("items." + id + ".xp.per-fish", 0);
    }

    public int getXpPerMobKill(String id) {
        return plugin.getConfig().getInt("items." + id + ".xp.per-mob-kill", 0);
    }

    public record ObjectiveRequirement(
            int index,
            String key,
            String label,
            long progress,
            long required,
            boolean completed
    ) {
    }

    public List<ObjectiveRequirement> getCurrentObjectiveRequirements(Player player, ItemStack item) {
        if (!hasEvolvingData(item)) {
            return List.of();
        }

        String itemId = getItemId(item);

        if (itemId == null) {
            return List.of();
        }

        int level = getLevel(item);
        int maxLevel = getMaxLevel(itemId);

        if (level >= maxLevel) {
            return List.of();
        }

        ConfigurationSection section = plugin.getConfig().getConfigurationSection(
                "items." + itemId + ".levels." + (level + 1) + ".requirements"
        );

        if (section == null) {
            return List.of();
        }

        List<ObjectiveRequirement> objectives = new ArrayList<>();
        int index = 1;

        int blocksRequired = Math.max(0, section.getInt("blocks-mined", 0));

        if (blocksRequired > 0) {
            long progress = getRequirementCounter(item, minedBlocksKey);
            objectives.add(new ObjectiveRequirement(
                    index++,
                    "blocks-mined",
                    "Blocs minés",
                    progress,
                    blocksRequired,
                    progress >= blocksRequired
            ));
        }

        int arrowsRequired = Math.max(0, section.getInt("arrows-shot", 0));

        if (arrowsRequired > 0) {
            long progress = getRequirementCounter(item, arrowsShotKey);
            objectives.add(new ObjectiveRequirement(
                    index++,
                    "arrows-shot",
                    "Flèches tirées",
                    progress,
                    arrowsRequired,
                    progress >= arrowsRequired
            ));
        }

        int bowKillsRequired = Math.max(0, section.getInt("bow-mob-kills", 0));

        if (bowKillsRequired > 0) {
            long progress = getRequirementCounter(item, bowMobKillsKey);
            objectives.add(new ObjectiveRequirement(
                    index++,
                    "bow-mob-kills",
                    "Mobs tués à l'arc",
                    progress,
                    bowKillsRequired,
                    progress >= bowKillsRequired
            ));
        }

        int minerLevelRequired = resolveRequiredJobLevel(section);

        if (minerLevelRequired > 0) {
            String jobName = resolveRequiredJobName(section, "Mineur");
            long progress = resolveDisplayedMinerLevel(player, item, jobName);
            objectives.add(new ObjectiveRequirement(
                    index++,
                    "job-level",
                    "Niveau métier " + jobName,
                    progress,
                    minerLevelRequired,
                    progress >= minerLevelRequired
            ));
        }

        long miningMoneyRequiredCents = Math.max(0L, Math.round(section.getDouble("mining-money", 0.0) * 100.0));

        if (miningMoneyRequiredCents > 0L) {
            long progressCents = getRequirementMoneyCents(item);
            long progress = progressCents / 100L;
            long required = miningMoneyRequiredCents / 100L;
            objectives.add(new ObjectiveRequirement(
                    index++,
                    "mining-money",
                    "Argent minage",
                    progress,
                    required,
                    progressCents >= miningMoneyRequiredCents
            ));
        }

        ConfigurationSection oresSection = section.getConfigurationSection("ores");

        if (oresSection != null) {
            Map<String, String> oreLabels = new LinkedHashMap<>();
            oreLabels.put("emerald", "Minerais d'émeraude");
            oreLabels.put("diamond", "Minerais de diamant");
            oreLabels.put("iron", "Minerais de fer");
            oreLabels.put("coal", "Minerais de charbon");

            for (Map.Entry<String, String> entry : oreLabels.entrySet()) {
                String ore = entry.getKey();
                int required = Math.max(0, oresSection.getInt(ore, 0));

                if (required <= 0) {
                    continue;
                }

                long progress = getOreProgress(item, ore);
                objectives.add(new ObjectiveRequirement(
                        index++,
                        "ore-" + ore,
                        entry.getValue(),
                        progress,
                        required,
                        progress >= required
                ));
            }
        }

        ConfigurationSection cropsSection = section.getConfigurationSection("crops");

        if (cropsSection != null) {
            Map<String, String> cropLabels = new LinkedHashMap<>();
            cropLabels.put("wheat", "Blé récolté");
            cropLabels.put("nether_wart", "Verrues du Nether récoltées");
            cropLabels.put("pumpkin", "Citrouilles récoltées");
            cropLabels.put("melon", "Pastèques récoltées");

            for (Map.Entry<String, String> entry : cropLabels.entrySet()) {
                String crop = entry.getKey();
                int required = Math.max(0, cropsSection.getInt(crop, 0));

                if (required <= 0) {
                    continue;
                }

                long progress = getCropProgress(item, crop);
                objectives.add(new ObjectiveRequirement(
                        index++,
                        "crop-" + crop,
                        entry.getValue(),
                        progress,
                        required,
                        progress >= required
                ));
            }
        }

        return objectives;
    }

    public boolean addObjectiveProgress(Player player, ItemStack item, int objectiveIndex, long amount) {
        if (amount <= 0 || !hasEvolvingData(item)) {
            return false;
        }

        List<ObjectiveRequirement> objectives = getCurrentObjectiveRequirements(player, item);

        if (objectiveIndex < 1 || objectiveIndex > objectives.size()) {
            return false;
        }

        ObjectiveRequirement selected = objectives.get(objectiveIndex - 1);
        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return false;
        }

        switch (selected.key()) {
            case "blocks-mined" -> addIntMeta(meta, minedBlocksKey, safeToInt(amount));
            case "job-level", "miner-job-level" -> addIntMeta(meta, minerJobLevelKey, safeToInt(amount));
            case "arrows-shot" -> addIntMeta(meta, arrowsShotKey, safeToInt(amount));
            case "bow-mob-kills" -> addIntMeta(meta, bowMobKillsKey, safeToInt(amount));
            case "mining-money" -> addLongMeta(meta, miningMoneyCentsKey, amount * 100L);
            case "ore-iron" -> addIntMeta(meta, minedIronOreKey, safeToInt(amount));
            case "ore-diamond" -> addIntMeta(meta, minedDiamondOreKey, safeToInt(amount));
            case "ore-emerald" -> addIntMeta(meta, minedEmeraldOreKey, safeToInt(amount));
            case "ore-coal" -> addIntMeta(meta, minedCoalOreKey, safeToInt(amount));
            case "crop-wheat" -> addIntMeta(meta, harvestedWheatKey, safeToInt(amount));
            case "crop-nether_wart" -> addIntMeta(meta, harvestedNetherWartKey, safeToInt(amount));
            case "crop-pumpkin" -> addIntMeta(meta, harvestedPumpkinKey, safeToInt(amount));
            case "crop-melon" -> addIntMeta(meta, harvestedMelonKey, safeToInt(amount));
            default -> {
                return false;
            }
        }

        item.setItemMeta(meta);
        refreshItem(null, item);
        return true;
    }

    public boolean completeObjectiveByIndex(Player player, ItemStack item, int objectiveIndex) {
        if (!hasEvolvingData(item)) {
            return false;
        }

        List<ObjectiveRequirement> objectives = getCurrentObjectiveRequirements(player, item);

        if (objectiveIndex < 1 || objectiveIndex > objectives.size()) {
            return false;
        }

        ObjectiveRequirement selected = objectives.get(objectiveIndex - 1);

        if (selected.completed()) {
            return true;
        }

        long missing = Math.max(0L, selected.required() - selected.progress());

        if (missing <= 0L) {
            return true;
        }

        return addObjectiveProgress(player, item, objectiveIndex, missing);
    }

    private void rememberMinerJobLevel(Player player, ItemStack item, String itemId) {
        if (player == null || item == null || itemId == null || plugin.getJobsRebornManager() == null) {
            return;
        }

        String jobName = resolveMinerJobName(itemId);
        int jobLevel = plugin.getJobsRebornManager().getJobLevel(player, jobName);

        if (jobLevel <= 0) {
            return;
        }

        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return;
        }

        Integer current = meta.getPersistentDataContainer().get(minerJobLevelKey, PersistentDataType.INTEGER);

        if (current == null || jobLevel > current) {
            meta.getPersistentDataContainer().set(minerJobLevelKey, PersistentDataType.INTEGER, jobLevel);
            item.setItemMeta(meta);
        }
    }

    private String resolveMinerJobName(String itemId) {
        ConfigurationSection levels = plugin.getConfig().getConfigurationSection("items." + itemId + ".levels");

        if (levels != null) {
            for (String levelKey : levels.getKeys(false)) {
            String hunterConfigured = plugin.getConfig().getString(
                "items." + itemId + ".levels." + levelKey + ".requirements.hunter-job-name"
            );

            if (hunterConfigured != null && !hunterConfigured.isBlank()) {
                return hunterConfigured;
            }

                String configured = plugin.getConfig().getString(
                        "items." + itemId + ".levels." + levelKey + ".requirements.miner-job-name"
                );

                if (configured != null && !configured.isBlank()) {
                    return configured;
                }
            }
        }

        return "Mineur";
    }

    public void recordArrowShot(ItemStack item) {
        addRequirementCounter(item, arrowsShotKey, 1);
    }

    public void recordFishCatch(ItemStack item) {
        addRequirementCounter(item, minedBlocksKey, 1);
    }

    public void recordBowMobKill(ItemStack item) {
        addRequirementCounter(item, bowMobKillsKey, 1);
    }

    private void addRequirementCounter(ItemStack item, NamespacedKey key, int amount) {
        if (amount <= 0 || key == null || !hasEvolvingData(item)) {
            return;
        }

        String itemId = getItemId(item);

        if (itemId == null) {
            return;
        }

        ConfigurationSection requirements = plugin.getConfig().getConfigurationSection(
                "items." + itemId + ".requirements"
        );

        if (requirements == null || !requirements.getBoolean("enabled", false)) {
            return;
        }

        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return;
        }

        addIntMeta(meta, key, amount);
        item.setItemMeta(meta);
    }

    public void recordMiningProgress(ItemStack item,
                                     Map<Material, Integer> brokenMaterials,
                                     double miningMoney) {
        if (!hasEvolvingData(item)) {
            return;
        }

        String itemId = getItemId(item);

        if (itemId == null) {
            return;
        }

        ConfigurationSection requirements = plugin.getConfig().getConfigurationSection(
                "items." + itemId + ".requirements"
        );

        if (requirements == null || !requirements.getBoolean("enabled", false)) {
            return;
        }

        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return;
        }

        int totalBroken = 0;
        Map<OreType, Integer> oreBreakCounts = new EnumMap<>(OreType.class);
        Map<CropType, Integer> cropBreakCounts = new EnumMap<>(CropType.class);

        if (brokenMaterials != null) {
            for (Map.Entry<Material, Integer> entry : brokenMaterials.entrySet()) {
                Material material = entry.getKey();
                int amount = Math.max(0, entry.getValue() == null ? 0 : entry.getValue());

                if (material == null || amount <= 0) {
                    continue;
                }

                totalBroken += amount;

                OreType oreType = oreTypeFromMaterial(material);

                if (oreType != null) {
                    oreBreakCounts.merge(oreType, amount, Integer::sum);
                }

                CropType cropType = cropTypeFromMaterial(material);

                if (cropType != null) {
                    cropBreakCounts.merge(cropType, amount, Integer::sum);
                }
            }
        }

        if (totalBroken > 0) {
            addIntMeta(meta, minedBlocksKey, totalBroken);
        }

        for (Map.Entry<OreType, Integer> entry : oreBreakCounts.entrySet()) {
            addIntMeta(meta, entry.getKey().counterKey(this), entry.getValue());
        }

        for (Map.Entry<CropType, Integer> entry : cropBreakCounts.entrySet()) {
            addIntMeta(meta, entry.getKey().counterKey(this), entry.getValue());
        }

        if (miningMoney > 0.0) {
            long cents = Math.max(0L, Math.round(miningMoney * 100.0));
            addLongMeta(meta, miningMoneyCentsKey, cents);
        }

        item.setItemMeta(meta);
    }

    private void addIntMeta(ItemMeta meta, NamespacedKey key, int amount) {
        if (meta == null || key == null || amount <= 0) {
            return;
        }

        Integer current = meta.getPersistentDataContainer().get(key, PersistentDataType.INTEGER);
        int safeCurrent = current == null ? 0 : current;
        long raw = (long) safeCurrent + amount;
        int next = raw > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) raw;

        meta.getPersistentDataContainer().set(key, PersistentDataType.INTEGER, next);
    }

    private void addLongMeta(ItemMeta meta, NamespacedKey key, long amount) {
        if (meta == null || key == null || amount <= 0L) {
            return;
        }

        Long current = meta.getPersistentDataContainer().get(key, PersistentDataType.LONG);
        long safeCurrent = current == null ? 0L : current;
        long next;

        if (Long.MAX_VALUE - safeCurrent < amount) {
            next = Long.MAX_VALUE;
        } else {
            next = safeCurrent + amount;
        }

        meta.getPersistentDataContainer().set(key, PersistentDataType.LONG, next);
    }

    private boolean meetsRequirementsForNextLevel(Player player,
                                                  ItemStack item,
                                                  String itemId,
                                                  int nextLevel) {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection(
                "items." + itemId + ".levels." + nextLevel + ".requirements"
        );

        if (section == null) {
            return true;
        }

        int requiredBlocks = Math.max(0, section.getInt("blocks-mined", 0));
        int requiredArrowsShot = Math.max(0, section.getInt("arrows-shot", 0));
        int requiredBowMobKills = Math.max(0, section.getInt("bow-mob-kills", 0));
        long requiredMoneyCents = Math.max(0L, Math.round(section.getDouble("mining-money", 0.0) * 100.0));
        int requiredJobLevel = resolveRequiredJobLevel(section);
        String requiredJobName = resolveRequiredJobName(section, "Mineur");

        int currentBlocks = getRequirementCounter(item, minedBlocksKey);
        int currentArrowsShot = getRequirementCounter(item, arrowsShotKey);
        int currentBowMobKills = getRequirementCounter(item, bowMobKillsKey);
        long currentMoneyCents = getRequirementMoneyCents(item);

        if (currentBlocks < requiredBlocks) {
            return false;
        }

        if (currentMoneyCents < requiredMoneyCents) {
            return false;
        }

        if (currentArrowsShot < requiredArrowsShot) {
            return false;
        }

        if (currentBowMobKills < requiredBowMobKills) {
            return false;
        }

        if (requiredJobLevel > 0 && plugin.getJobsRebornManager() != null) {
            int jobLevel = plugin.getJobsRebornManager().getJobLevel(player, requiredJobName);

            if (jobLevel < requiredJobLevel) {
                return false;
            }
        }

        ConfigurationSection oresSection = section.getConfigurationSection("ores");

        if (oresSection != null) {
            for (String oreKey : oresSection.getKeys(false)) {
                int required = Math.max(0, oresSection.getInt(oreKey, 0));

                if (required <= 0) {
                    continue;
                }

                OreType oreType = OreType.fromConfigKey(oreKey);

                if (oreType == null) {
                    continue;
                }

                int current = getRequirementCounter(item, oreType.counterKey(this));

                if (current < required) {
                    return false;
                }
            }
        }

        ConfigurationSection cropsSection = section.getConfigurationSection("crops");

        if (cropsSection == null) {
            return true;
        }

        for (String cropKey : cropsSection.getKeys(false)) {
            int required = Math.max(0, cropsSection.getInt(cropKey, 0));

            if (required <= 0) {
                continue;
            }

            CropType cropType = CropType.fromConfigKey(cropKey);

            if (cropType == null) {
                continue;
            }

            int current = getRequirementCounter(item, cropType.counterKey(this));

            if (current < required) {
                return false;
            }
        }

        return true;
    }

    private int getRequirementCounter(ItemStack item, NamespacedKey key) {
        if (!hasEvolvingData(item) || key == null) {
            return 0;
        }

        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return 0;
        }

        Integer value = meta.getPersistentDataContainer().get(key, PersistentDataType.INTEGER);
        return value == null ? 0 : Math.max(0, value);
    }

    private long getRequirementMoneyCents(ItemStack item) {
        if (!hasEvolvingData(item)) {
            return 0L;
        }

        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return 0L;
        }

        Long value = meta.getPersistentDataContainer().get(miningMoneyCentsKey, PersistentDataType.LONG);
        return value == null ? 0L : Math.max(0L, value);
    }

    private int safeToInt(long value) {
        if (value <= 0L) {
            return 0;
        }

        return value > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) value;
    }

    private int getOreProgress(ItemStack item, String oreKey) {
        return switch (oreKey) {
            case "iron" -> getRequirementCounter(item, minedIronOreKey);
            case "diamond" -> getRequirementCounter(item, minedDiamondOreKey);
            case "emerald" -> getRequirementCounter(item, minedEmeraldOreKey);
            case "coal" -> getRequirementCounter(item, minedCoalOreKey);
            default -> 0;
        };
    }

    private int getCropProgress(ItemStack item, String cropKey) {
        return switch (cropKey) {
            case "wheat" -> getRequirementCounter(item, harvestedWheatKey);
            case "nether_wart" -> getRequirementCounter(item, harvestedNetherWartKey);
            case "pumpkin" -> getRequirementCounter(item, harvestedPumpkinKey);
            case "melon" -> getRequirementCounter(item, harvestedMelonKey);
            default -> 0;
        };
    }

    private int resolveRequiredJobLevel(ConfigurationSection section) {
        if (section == null) {
            return 0;
        }

        int farmerLevel = Math.max(0, section.getInt("farmer-job-level", 0));

        if (farmerLevel > 0) {
            return farmerLevel;
        }

        int hunterLevel = Math.max(0, section.getInt("hunter-job-level", 0));

        if (hunterLevel > 0) {
            return hunterLevel;
        }

        return Math.max(0, section.getInt("miner-job-level", 0));
    }

    private String resolveRequiredJobName(ConfigurationSection section, String fallback) {
        if (section == null) {
            return fallback;
        }

        String farmer = section.getString("farmer-job-name");

        if (farmer != null && !farmer.isBlank()) {
            return farmer;
        }

        String hunter = section.getString("hunter-job-name");

        if (hunter != null && !hunter.isBlank()) {
            return hunter;
        }

        String miner = section.getString("miner-job-name");

        if (miner != null && !miner.isBlank()) {
            return miner;
        }

        return fallback;
    }

    private long resolveDisplayedMinerLevel(Player player, ItemStack item, String jobName) {
        long stored = getRequirementCounter(item, minerJobLevelKey);

        if (player == null || plugin.getJobsRebornManager() == null) {
            return stored;
        }

        int live = plugin.getJobsRebornManager().getJobLevel(player, jobName);
        return Math.max(stored, Math.max(0, live));
    }

    private String requirementColor(boolean completed, boolean hasRequirement) {
        if (!hasRequirement) {
            return "&7";
        }

        return completed ? "&a" : "&c";
    }

    private OreType oreTypeFromMaterial(Material material) {
        if (material == null) {
            return null;
        }

        return switch (material) {
            case IRON_ORE, DEEPSLATE_IRON_ORE -> OreType.IRON;
            case DIAMOND_ORE, DEEPSLATE_DIAMOND_ORE -> OreType.DIAMOND;
            case EMERALD_ORE, DEEPSLATE_EMERALD_ORE -> OreType.EMERALD;
            case COAL_ORE, DEEPSLATE_COAL_ORE -> OreType.COAL;
            default -> null;
        };
    }

    private CropType cropTypeFromMaterial(Material material) {
        if (material == null) {
            return null;
        }

        return switch (material) {
            case WHEAT -> CropType.WHEAT;
            case NETHER_WART -> CropType.NETHER_WART;
            case PUMPKIN -> CropType.PUMPKIN;
            case MELON, MELON_STEM, ATTACHED_MELON_STEM -> CropType.MELON;
            default -> null;
        };
    }

    private enum OreType {
        IRON,
        DIAMOND,
        EMERALD,
        COAL;

        private static OreType fromConfigKey(String key) {
            if (key == null) {
                return null;
            }

            String normalized = key.toLowerCase(Locale.ROOT)
                    .replace('-', '_')
                    .replace(' ', '_');

            return switch (normalized) {
                case "iron", "iron_ore" -> IRON;
                case "diamond", "diamond_ore" -> DIAMOND;
                case "emerald", "emerald_ore" -> EMERALD;
                case "coal", "coal_ore" -> COAL;
                default -> null;
            };
        }

        private NamespacedKey counterKey(EvolvingItemManager manager) {
            return switch (this) {
                case IRON -> manager.minedIronOreKey;
                case DIAMOND -> manager.minedDiamondOreKey;
                case EMERALD -> manager.minedEmeraldOreKey;
                case COAL -> manager.minedCoalOreKey;
            };
        }
    }

    private enum CropType {
        WHEAT,
        NETHER_WART,
        PUMPKIN,
        MELON;

        private static CropType fromConfigKey(String key) {
            if (key == null) {
                return null;
            }

            String normalized = key.toLowerCase(Locale.ROOT)
                    .replace('-', '_')
                    .replace(' ', '_');

            return switch (normalized) {
                case "wheat" -> WHEAT;
                case "nether_wart", "nether_warts" -> NETHER_WART;
                case "pumpkin", "pumpkins" -> PUMPKIN;
                case "melon", "melons" -> MELON;
                default -> null;
            };
        }

        private NamespacedKey counterKey(EvolvingItemManager manager) {
            return switch (this) {
                case WHEAT -> manager.harvestedWheatKey;
                case NETHER_WART -> manager.harvestedNetherWartKey;
                case PUMPKIN -> manager.harvestedPumpkinKey;
                case MELON -> manager.harvestedMelonKey;
            };
        }
    }

    private String applyPlaceholders(Player player, ItemStack item, String id, int level, int xp, String text) {
        int max = getMaxLevel(id);
        String nextXp = level >= max ? "MAX" : String.valueOf(getRequiredXp(id, level + 1));

        ConfigurationSection nextReq = level >= max
            ? null
            : plugin.getConfig().getConfigurationSection(
            "items." + id + ".levels." + (level + 1) + ".requirements"
        );

        int reqBlocksMined = getRequirementCounter(item, minedBlocksKey);
        long reqMiningMoneyCents = getRequirementMoneyCents(item);
        long reqMiningMoney = reqMiningMoneyCents / 100L;
        int reqIronOre = getRequirementCounter(item, minedIronOreKey);
        int reqDiamondOre = getRequirementCounter(item, minedDiamondOreKey);
        int reqEmeraldOre = getRequirementCounter(item, minedEmeraldOreKey);
        int reqCoalOre = getRequirementCounter(item, minedCoalOreKey);
        int reqWheat = getRequirementCounter(item, harvestedWheatKey);
        int reqNetherWart = getRequirementCounter(item, harvestedNetherWartKey);
        int reqPumpkin = getRequirementCounter(item, harvestedPumpkinKey);
        int reqMelon = getRequirementCounter(item, harvestedMelonKey);
        int reqArrowsShot = getRequirementCounter(item, arrowsShotKey);
        int reqBowMobKills = getRequirementCounter(item, bowMobKillsKey);
        int reqMinerLevel = safeToInt(resolveDisplayedMinerLevel(
            player,
            item,
            resolveRequiredJobName(nextReq, "Mineur")
        ));

        int reqBlocksTarget = nextReq == null ? 0 : Math.max(0, nextReq.getInt("blocks-mined", 0));
        int reqArrowsShotTarget = nextReq == null ? 0 : Math.max(0, nextReq.getInt("arrows-shot", 0));
        int reqBowMobKillsTarget = nextReq == null ? 0 : Math.max(0, nextReq.getInt("bow-mob-kills", 0));
        int reqMinerLevelTarget = resolveRequiredJobLevel(nextReq);
        long reqMoneyTargetCents = nextReq == null
            ? 0L
            : Math.max(0L, Math.round(nextReq.getDouble("mining-money", 0.0) * 100.0));

        ConfigurationSection oresReq = nextReq == null ? null : nextReq.getConfigurationSection("ores");
        int reqIronTarget = oresReq == null ? 0 : Math.max(0, oresReq.getInt("iron", 0));
        int reqDiamondTarget = oresReq == null ? 0 : Math.max(0, oresReq.getInt("diamond", 0));
        int reqEmeraldTarget = oresReq == null ? 0 : Math.max(0, oresReq.getInt("emerald", 0));
        int reqCoalTarget = oresReq == null ? 0 : Math.max(0, oresReq.getInt("coal", 0));

        ConfigurationSection cropsReq = nextReq == null ? null : nextReq.getConfigurationSection("crops");
        int reqWheatTarget = cropsReq == null ? 0 : Math.max(0, cropsReq.getInt("wheat", 0));
        int reqNetherWartTarget = cropsReq == null ? 0 : Math.max(0, cropsReq.getInt("nether_wart", 0));
        int reqPumpkinTarget = cropsReq == null ? 0 : Math.max(0, cropsReq.getInt("pumpkin", 0));
        int reqMelonTarget = cropsReq == null ? 0 : Math.max(0, cropsReq.getInt("melon", 0));

        double evolutionCost = getEvolutionCost(id, level);

        String reqBlocksColor = requirementColor(reqBlocksMined >= reqBlocksTarget, reqBlocksTarget > 0);
        String reqMinerLevelColor = requirementColor(reqMinerLevel >= reqMinerLevelTarget, reqMinerLevelTarget > 0);
        String reqMiningMoneyColor = requirementColor(reqMiningMoneyCents >= reqMoneyTargetCents, reqMoneyTargetCents > 0L);
        String reqIronColor = requirementColor(reqIronOre >= reqIronTarget, reqIronTarget > 0);
        String reqDiamondColor = requirementColor(reqDiamondOre >= reqDiamondTarget, reqDiamondTarget > 0);
        String reqEmeraldColor = requirementColor(reqEmeraldOre >= reqEmeraldTarget, reqEmeraldTarget > 0);
        String reqCoalColor = requirementColor(reqCoalOre >= reqCoalTarget, reqCoalTarget > 0);
        String reqWheatColor = requirementColor(reqWheat >= reqWheatTarget, reqWheatTarget > 0);
        String reqNetherWartColor = requirementColor(reqNetherWart >= reqNetherWartTarget, reqNetherWartTarget > 0);
        String reqPumpkinColor = requirementColor(reqPumpkin >= reqPumpkinTarget, reqPumpkinTarget > 0);
        String reqMelonColor = requirementColor(reqMelon >= reqMelonTarget, reqMelonTarget > 0);
        String reqArrowsShotColor = requirementColor(reqArrowsShot >= reqArrowsShotTarget, reqArrowsShotTarget > 0);
        String reqBowMobKillsColor = requirementColor(reqBowMobKills >= reqBowMobKillsTarget, reqBowMobKillsTarget > 0);
        boolean autoSellAvailable = hasAutoSellFeature(item);
        boolean autoSellEnabled = autoSellAvailable && isAutoSellEnabled(item);
        String autoSellStatus = autoSellAvailable
            ? (autoSellEnabled ? "Activé" : "Désactivé")
            : "Indisponible";
        String autoSellStatusColor = autoSellAvailable
            ? (autoSellEnabled ? "&a" : "&c")
            : "&8";

        return text
                .replace("{id}", id)
                .replace("{level}", formatNumber(level))
                .replace("{max_level}", formatNumber(max))
                .replace("{xp}", formatNumber(xp))
                .replace("{total_xp}", formatNumber(xp))
            .replace("{next_xp}", nextXp)
                .replace("{req_blocks_mined}", formatNumber(reqBlocksMined))
                .replace("{req_mining_money}", formatNumber(reqMiningMoney))
                .replace("{evolution_cost}", formatNumber(Math.round(evolutionCost)))
                .replace("{req_iron_ore}", formatNumber(reqIronOre))
                .replace("{req_diamond_ore}", formatNumber(reqDiamondOre))
                .replace("{req_emerald_ore}", formatNumber(reqEmeraldOre))
                .replace("{req_coal_ore}", formatNumber(reqCoalOre))
                .replace("{req_wheat}", formatNumber(reqWheat))
                .replace("{req_nether_wart}", formatNumber(reqNetherWart))
                .replace("{req_pumpkin}", formatNumber(reqPumpkin))
                .replace("{req_melon}", formatNumber(reqMelon))
                .replace("{req_arrows_shot}", formatNumber(reqArrowsShot))
                .replace("{req_bow_mob_kills}", formatNumber(reqBowMobKills))
                .replace("{req_bow_kills}", formatNumber(reqBowMobKills))
                .replace("{req_miner_level}", formatNumber(reqMinerLevel))
                .replace("{req_blocks_color}", reqBlocksColor)
                .replace("{req_miner_level_color}", reqMinerLevelColor)
                .replace("{req_mining_money_color}", reqMiningMoneyColor)
                .replace("{req_iron_ore_color}", reqIronColor)
                .replace("{req_diamond_ore_color}", reqDiamondColor)
                .replace("{req_emerald_ore_color}", reqEmeraldColor)
                .replace("{req_coal_ore_color}", reqCoalColor)
                .replace("{req_wheat_color}", reqWheatColor)
                .replace("{req_nether_wart_color}", reqNetherWartColor)
                .replace("{req_pumpkin_color}", reqPumpkinColor)
                .replace("{req_melon_color}", reqMelonColor)
                .replace("{req_arrows_shot_color}", reqArrowsShotColor)
                .replace("{req_bow_mob_kills_color}", reqBowMobKillsColor)
                .replace("{req_bow_kills_color}", reqBowMobKillsColor)
                .replace("{auto_sell_status}", autoSellStatus)
                .replace("{auto_sell_status_color}", autoSellStatusColor);
    }

    private boolean hasAutoSellEffect(String id, int level) {
        ConfigurationSection section = getEffectSection(id, level, "AUTO_SELL");
        return section != null && section.getBoolean("enabled", false);
    }

    private String formatNumber(long value) {
        boolean negative = value < 0;
        String digits = Long.toString(Math.abs(value));
        StringBuilder builder = new StringBuilder(digits.length() + digits.length() / 3);

        for (int i = 0; i < digits.length(); i++) {
            if (i > 0 && (digits.length() - i) % 3 == 0) {
                builder.append(' ');
            }

            builder.append(digits.charAt(i));
        }

        if (negative) {
            builder.insert(0, '-');
        }

        return builder.toString();
    }

    private Enchantment getEnchantment(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }

        String key = name.toLowerCase(Locale.ROOT);
        NamespacedKey namespacedKey = NamespacedKey.minecraft(key);

        return Registry.ENCHANTMENT.get(namespacedKey);
    }
}