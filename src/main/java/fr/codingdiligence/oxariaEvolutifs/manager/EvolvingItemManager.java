package fr.codingdiligence.oxariaEvolutifs.manager;

import fr.codingdiligence.oxariaEvolutifs.OxariaEvolutifs;
import fr.codingdiligence.oxariaEvolutifs.hooks.OxariaPetsBridge;
import fr.codingdiligence.oxariaEvolutifs.util.MessageUtil;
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
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public class EvolvingItemManager {

    private final OxariaEvolutifs plugin;

    private final NamespacedKey itemIdKey;
    private final NamespacedKey levelKey;
    private final NamespacedKey xpKey;
    private final NamespacedKey lavaSpeedMultiplierKey;

    private final Set<String> itemIds = new HashSet<>();

    public EvolvingItemManager(OxariaEvolutifs plugin) {
        this.plugin = plugin;
        this.itemIdKey = new NamespacedKey(plugin, "item_id");
        this.levelKey = new NamespacedKey(plugin, "level");
        this.xpKey = new NamespacedKey(plugin, "xp");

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

            refreshItem(item);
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
        refreshItem(item);

        return item;
    }

    public void refreshItem(ItemStack item) {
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
        meta.displayName(MessageUtil.component(applyPlaceholders(id, level, xp, name)));

        ArrayList<Component> lore = new ArrayList<>();
        for (String line : levelSection.getStringList("lore")) {
            lore.add(MessageUtil.component(applyPlaceholders(id, level, xp, line)));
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
                Enchantment enchantment = getEnchantment(enchantName);

                if (enchantment == null) {
                    plugin.getLogger().warning("Enchantement invalide: " + enchantName + " pour " + id);
                    continue;
                }

                meta.addEnchant(enchantment, enchants.getInt(enchantName, 1), true);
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

            newLevel++;
        }

        setData(item, id, newLevel, newXp);
        refreshItem(item);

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

    public int getXpPerBlock(String id) {
        return plugin.getConfig().getInt("items." + id + ".xp.per-block-break", 0);
    }

    public int getXpPerFish(String id) {
        return plugin.getConfig().getInt("items." + id + ".xp.per-fish", 0);
    }

    public int getXpPerMobKill(String id) {
        return plugin.getConfig().getInt("items." + id + ".xp.per-mob-kill", 0);
    }

    private String applyPlaceholders(String id, int level, int xp, String text) {
        int max = getMaxLevel(id);
        String nextXp = level >= max ? "MAX" : String.valueOf(getRequiredXp(id, level + 1));

        return text
                .replace("{id}", id)
                .replace("{level}", String.valueOf(level))
                .replace("{max_level}", String.valueOf(max))
                .replace("{xp}", String.valueOf(xp))
                .replace("{total_xp}", String.valueOf(xp))
                .replace("{next_xp}", nextXp);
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