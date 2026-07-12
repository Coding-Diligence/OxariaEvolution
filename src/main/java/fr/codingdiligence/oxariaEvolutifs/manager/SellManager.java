package fr.codingdiligence.oxariaEvolutifs.manager;

import fr.codingdiligence.oxariaEvolutifs.OxariaEvolutifs;
import fr.codingdiligence.oxariaEvolutifs.util.MessageUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Gestion de l'auto-sell. Les appels de réflexion vers EconomyShopGUI sont
 * résolus une seule fois et les drops identiques sont regroupés avant le calcul
 * des prix afin de limiter fortement le travail effectué sur le thread serveur.
 */
public class SellManager {

    private final OxariaEvolutifs plugin;

    private final Map<UUID, PendingSell> pendingSells = new HashMap<>();
    private final Map<UUID, List<PendingSellRequest>> pendingSellRequests = new HashMap<>();
    private final Map<Class<?>, SellPriceAccessors> accessorCache = new HashMap<>();
    private final Map<Material, Double> fallbackPrices = new EnumMap<>(Material.class);

    private BukkitTask summaryTask;
    private BukkitTask processingTask;

    private boolean economyShopGuiApiEnabled;
    private boolean economyShopGuiBridgeAvailable;
    private boolean bridgeFailureLogged;
    private boolean batchedProcessingEnabled;
    private int batchIntervalTicks;

    private Method getSellPriceMethod;
    private Class<?> economyTypeClass;
    private Object vaultEconomyType;

    public SellManager(OxariaEvolutifs plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        flushPendingRequests();
        stopSummaryTask();
        stopProcessingTask();
        loadFallbackPrices();
        initializeEconomyShopGuiBridge();
        loadBatchSettings();
        startProcessingTask();
        startSummaryTask();
    }

    public void shutdown() {
        flushPendingRequests();
        flushAll();
        stopProcessingTask();
        stopSummaryTask();
        pendingSellRequests.clear();
        pendingSells.clear();
        accessorCache.clear();
    }

    private void loadBatchSettings() {
        batchIntervalTicks = Math.max(
                1,
                plugin.getConfig().getInt("settings.auto-sell.batch-interval-ticks", 20)
        );
        batchedProcessingEnabled = batchIntervalTicks > 1;
    }

    private void loadFallbackPrices() {
        fallbackPrices.clear();

        ConfigurationSection section = plugin.getConfig().getConfigurationSection(
                "settings.auto-sell.fallback-prices"
        );

        if (section == null) {
            return;
        }

        for (String rawMaterial : section.getKeys(false)) {
            Material material = Material.matchMaterial(rawMaterial);
            double price = section.getDouble(rawMaterial, -1.0);

            if (material != null && price > 0.0) {
                fallbackPrices.put(material, price);
            }
        }
    }

    private void initializeEconomyShopGuiBridge() {
        economyShopGuiApiEnabled = plugin.getConfig().getBoolean(
                "settings.auto-sell.use-economyshopgui-api",
                true
        );
        economyShopGuiBridgeAvailable = false;
        bridgeFailureLogged = false;
        getSellPriceMethod = null;
        economyTypeClass = null;
        vaultEconomyType = null;
        accessorCache.clear();

        if (!economyShopGuiApiEnabled) {
            return;
        }

        try {
            Class<?> hookClass = Class.forName("me.gypopo.economyshopgui.api.EconomyShopGUIHook");

            for (Method method : hookClass.getMethods()) {
                if (!method.getName().equals("getSellPrice")) {
                    continue;
                }

                Class<?>[] params = method.getParameterTypes();

                if (params.length == 2
                        && OfflinePlayer.class.isAssignableFrom(params[0])
                        && ItemStack.class.isAssignableFrom(params[1])) {
                    getSellPriceMethod = method;
                    break;
                }
            }

            if (getSellPriceMethod == null) {
                plugin.getLogger().warning(
                        "Auto-sell: méthode EconomyShopGUIHook#getSellPrice introuvable, fallback utilisé."
                );
                return;
            }

            String[] economyTypeClasses = {
                    "me.gypopo.economyshopgui.api.objects.EconomyType",
                    "me.gypopo.economyshopgui.api.objects.economy.EconomyType"
            };

            for (String className : economyTypeClasses) {
                try {
                    Class<?> type = Class.forName(className);
                    Method getFromString = type.getMethod("getFromString", String.class);
                    Object vault = getFromString.invoke(null, "VAULT");

                    if (vault != null) {
                        economyTypeClass = type;
                        vaultEconomyType = vault;
                        break;
                    }
                } catch (ReflectiveOperationException ignored) {
                }
            }

            economyShopGuiBridgeAvailable = true;
            plugin.getLogger().info("Auto-sell: pont EconomyShopGUI mis en cache et activé.");
        } catch (Throwable throwable) {
            plugin.getLogger().warning(
                    "Auto-sell: EconomyShopGUI API indisponible, prix fallback utilisés. Cause: "
                            + throwable.getClass().getSimpleName()
            );
        }
    }

    private void startSummaryTask() {
        int seconds = Math.max(
                1,
                plugin.getConfig().getInt("settings.auto-sell.summary-interval-seconds", 30)
        );

        long ticks = seconds * 20L;
        summaryTask = Bukkit.getScheduler().runTaskTimer(plugin, this::flushAll, ticks, ticks);
    }

    private void startProcessingTask() {
        if (!batchedProcessingEnabled) {
            return;
        }

        processingTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                this::flushPendingRequests,
                batchIntervalTicks,
                batchIntervalTicks
        );
    }

    private void stopSummaryTask() {
        if (summaryTask != null) {
            summaryTask.cancel();
            summaryTask = null;
        }
    }

    private void stopProcessingTask() {
        if (processingTask != null) {
            processingTask.cancel();
            processingTask = null;
        }
    }

    private void flushPendingRequests() {
        if (pendingSellRequests.isEmpty()) {
            return;
        }

        Iterator<Map.Entry<UUID, List<PendingSellRequest>>> iterator = pendingSellRequests.entrySet().iterator();

        while (iterator.hasNext()) {
            Map.Entry<UUID, List<PendingSellRequest>> entry = iterator.next();
            List<PendingSellRequest> requests = entry.getValue();

            if (requests == null || requests.isEmpty()) {
                iterator.remove();
                continue;
            }

            Player player = Bukkit.getPlayer(entry.getKey());

            if (player == null || !player.isOnline()) {
                continue;
            }

            List<ItemStack> unsoldItems = new ArrayList<>();

            for (PendingSellRequest request : requests) {
                SellResult result = sellCompactedItems(
                        player,
                        request.compactedDrops,
                        request.multiplier,
                        request.whitelist,
                        request.blacklist
                );

                unsoldItems.addAll(result.getUnsoldItems());
            }

            if (!unsoldItems.isEmpty()) {
                dropUnsoldItems(player.getLocation(), unsoldItems);
            }

            iterator.remove();
        }
    }

    private void flushAll() {
        if (pendingSells.isEmpty()) {
            return;
        }

        int seconds = plugin.getConfig().getInt("settings.auto-sell.summary-interval-seconds", 30);
        Iterator<Map.Entry<UUID, PendingSell>> iterator = pendingSells.entrySet().iterator();

        while (iterator.hasNext()) {
            Map.Entry<UUID, PendingSell> entry = iterator.next();
            Player player = Bukkit.getPlayer(entry.getKey());

            if (player == null || !player.isOnline()) {
                iterator.remove();
                continue;
            }

            PendingSell pending = entry.getValue();

            if (pending.amount <= 0.0 || pending.items <= 0) {
                iterator.remove();
                continue;
            }

            String message = MessageUtil.message(plugin, "auto-sell-summary")
                    .replace("{amount}", String.format(Locale.FRANCE, "%.2f", pending.amount))
                    .replace("{items}", String.valueOf(pending.items))
                    .replace("{seconds}", String.valueOf(seconds));

            MessageUtil.send(player, message);
            iterator.remove();
        }
    }

    public SellResult sellItems(Player player,
                                Collection<ItemStack> drops,
                                ConfigurationSection autoSellEffect) {
        if (autoSellEffect == null || !autoSellEffect.getBoolean("enabled", false)) {
            return SellResult.empty(drops);
        }

        double multiplier = Math.max(0.0, autoSellEffect.getDouble("multiplier", 1.0));
        Set<Material> whitelist = parseMaterials(autoSellEffect.getStringList("items-whitelist"));
        Set<Material> blacklist = parseMaterials(autoSellEffect.getStringList("items-blacklist"));
        List<ItemStack> compactedDrops = compactItems(drops);

        if (batchedProcessingEnabled) {
            queueSellRequest(player, compactedDrops, multiplier, whitelist, blacklist);
            return SellResult.queued(compactedDrops);
        }

        return sellCompactedItems(player, compactedDrops, multiplier, whitelist, blacklist);
    }

    public SellResult sellItems(Player player, Collection<ItemStack> drops, double multiplier) {
        List<ItemStack> compactedDrops = compactItems(drops);

        if (batchedProcessingEnabled) {
            queueSellRequest(player, compactedDrops, Math.max(0.0, multiplier), Set.of(), Set.of());
            return SellResult.queued(compactedDrops);
        }

        return sellCompactedItems(
                player,
                compactedDrops,
                Math.max(0.0, multiplier),
                Set.of(),
                Set.of()
        );
    }

    private void queueSellRequest(Player player,
                                  List<ItemStack> compactedDrops,
                                  double multiplier,
                                  Set<Material> whitelist,
                                  Set<Material> blacklist) {
        if (player == null || compactedDrops.isEmpty() || multiplier <= 0.0) {
            return;
        }

        List<ItemStack> clonedDrops = new ArrayList<>(compactedDrops.size());

        for (ItemStack drop : compactedDrops) {
            if (drop != null && drop.getType() != Material.AIR && drop.getAmount() > 0) {
                clonedDrops.add(drop.clone());
            }
        }

        if (clonedDrops.isEmpty()) {
            return;
        }

        List<PendingSellRequest> requests = pendingSellRequests.computeIfAbsent(
                player.getUniqueId(),
                ignored -> new ArrayList<>()
        );

        requests.add(new PendingSellRequest(clonedDrops, multiplier, whitelist, blacklist));
    }

    private SellResult sellCompactedItems(Player player,
                                          List<ItemStack> compactedDrops,
                                          double multiplier,
                                          Set<Material> whitelist,
                                          Set<Material> blacklist) {
        if (player == null || compactedDrops.isEmpty() || multiplier <= 0.0) {
            return new SellResult(0.0, 0, compactedDrops);
        }

        double total = 0.0;
        int soldItems = 0;
        List<ItemStack> unsoldItems = new ArrayList<>();

        for (ItemStack item : compactedDrops) {
            if (!canAutoSell(item.getType(), whitelist, blacklist)) {
                unsoldItems.add(item.clone());
                continue;
            }

            double price = getPrice(player, item);

            if (price <= 0.0) {
                unsoldItems.add(item.clone());
                continue;
            }

            total += price;
            soldItems += item.getAmount();
        }

        if (total <= 0.0 || soldItems <= 0) {
            return new SellResult(0.0, 0, unsoldItems);
        }

        double finalAmount = total * multiplier;

        if (finalAmount <= 0.0) {
            return new SellResult(0.0, 0, unsoldItems);
        }

        payPlayer(player, finalAmount);
        addPendingSell(player, finalAmount, soldItems);

        return new SellResult(finalAmount, soldItems, unsoldItems);
    }

    /**
     * Regroupe les stacks strictement similaires tout en respectant leur taille
     * maximale. EconomyShopGUI n'est donc appelé qu'une fois par stack compacté.
     */
    private List<ItemStack> compactItems(Collection<ItemStack> items) {
        List<ItemStack> compacted = new ArrayList<>();

        if (items == null || items.isEmpty()) {
            return compacted;
        }

        for (ItemStack source : items) {
            if (source == null || source.getType() == Material.AIR || source.getAmount() <= 0) {
                continue;
            }

            int remaining = source.getAmount();

            for (ItemStack target : compacted) {
                if (remaining <= 0 || !target.isSimilar(source)) {
                    continue;
                }

                int maxStack = Math.max(1, target.getMaxStackSize());
                int available = maxStack - target.getAmount();

                if (available <= 0) {
                    continue;
                }

                int moved = Math.min(remaining, available);
                target.setAmount(target.getAmount() + moved);
                remaining -= moved;
            }

            while (remaining > 0) {
                ItemStack clone = source.clone();
                int amount = Math.min(remaining, Math.max(1, clone.getMaxStackSize()));
                clone.setAmount(amount);
                compacted.add(clone);
                remaining -= amount;
            }
        }

        return compacted;
    }

    private Set<Material> parseMaterials(List<String> rawMaterials) {
        if (rawMaterials == null || rawMaterials.isEmpty()) {
            return Set.of();
        }

        EnumSet<Material> materials = EnumSet.noneOf(Material.class);

        for (String raw : rawMaterials) {
            Material material = Material.matchMaterial(raw);

            if (material != null) {
                materials.add(material);
            }
        }

        return materials;
    }

    private boolean canAutoSell(Material material,
                                Set<Material> whitelist,
                                Set<Material> blacklist) {
        if (blacklist.contains(material)) {
            return false;
        }

        return whitelist.isEmpty() || whitelist.contains(material);
    }

    private void payPlayer(Player player, double amount) {
        if (plugin.getEconomy() != null) {
            plugin.getEconomy().depositPlayer(player, amount);
            return;
        }

        String command = plugin.getConfig().getString("settings.auto-sell.no-vault-command", "");

        if (command != null && !command.isBlank()) {
            command = command
                    .replace("{player}", player.getName())
                    .replace("{uuid}", player.getUniqueId().toString())
                    .replace("{amount}", String.format(Locale.US, "%.2f", amount));

            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
            return;
        }

        plugin.getLogger().warning("Auto-sell impossible: Vault absent et no-vault-command vide.");
    }

    private void addPendingSell(Player player, double amount, int items) {
        PendingSell pending = pendingSells.computeIfAbsent(
                player.getUniqueId(),
                ignored -> new PendingSell()
        );

        pending.amount += amount;
        pending.items += items;
    }

    private double getPrice(Player player, ItemStack item) {
        if (economyShopGuiApiEnabled && economyShopGuiBridgeAvailable) {
            double apiPrice = getEconomyShopGuiPrice(player, item);

            if (apiPrice > 0.0) {
                return apiPrice;
            }
        }

        Double perItem = fallbackPrices.get(item.getType());
        return perItem == null || perItem <= 0.0 ? 0.0 : perItem * item.getAmount();
    }

    private double getEconomyShopGuiPrice(Player player, ItemStack item) {
        try {
            Object result = getSellPriceMethod.invoke(null, player, item.clone());

            if (!(result instanceof Optional<?> optional) || optional.isEmpty()) {
                return 0.0;
            }

            Object sellPrice = optional.get();
            SellPriceAccessors accessors = accessorCache.computeIfAbsent(
                    sellPrice.getClass(),
                    this::resolveSellPriceAccessors
            );

            double price = accessors.getVaultPrice(sellPrice, economyTypeClass, vaultEconomyType);

            if (price <= 0.0) {
                return 0.0;
            }

            accessors.updateLimits(sellPrice);
            return price;
        } catch (Throwable throwable) {
            if (!bridgeFailureLogged) {
                bridgeFailureLogged = true;
                plugin.getLogger().warning(
                        "Auto-sell: erreur EconomyShopGUI, fallback utilisé. Cause: "
                                + throwable.getClass().getSimpleName()
                                + (throwable.getMessage() == null ? "" : " - " + throwable.getMessage())
                );
            }

            return 0.0;
        }
    }

    private SellPriceAccessors resolveSellPriceAccessors(Class<?> sellPriceClass) {
        Method updateLimits = findNoArgMethod(sellPriceClass, "updateLimits");
        Method getPrices = findNoArgMethod(sellPriceClass, "getPrices");
        Method getPrice = null;

        if (economyTypeClass != null) {
            try {
                getPrice = sellPriceClass.getMethod("getPrice", economyTypeClass);
            } catch (ReflectiveOperationException ignored) {
            }
        }

        return new SellPriceAccessors(updateLimits, getPrices, getPrice);
    }

    private Method findNoArgMethod(Class<?> type, String name) {
        try {
            return type.getMethod(name);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    public void dropUnsoldItems(Location location, List<ItemStack> items) {
        if (location == null || location.getWorld() == null) {
            return;
        }

        for (ItemStack item : compactItems(items)) {
            location.getWorld().dropItemNaturally(location, item);
        }
    }

    private static class SellPriceAccessors {
        private final Method updateLimits;
        private final Method getPrices;
        private final Method getPrice;

        private SellPriceAccessors(Method updateLimits, Method getPrices, Method getPrice) {
            this.updateLimits = updateLimits;
            this.getPrices = getPrices;
            this.getPrice = getPrice;
        }

        private double getVaultPrice(Object sellPrice,
                                     Class<?> economyTypeClass,
                                     Object vaultEconomyType) throws ReflectiveOperationException {
            if (getPrice != null && economyTypeClass != null && vaultEconomyType != null) {
                Object value = getPrice.invoke(sellPrice, vaultEconomyType);

                if (value instanceof Number number && number.doubleValue() > 0.0) {
                    return number.doubleValue();
                }
            }

            if (getPrices == null) {
                return 0.0;
            }

            Object pricesObject = getPrices.invoke(sellPrice);

            if (!(pricesObject instanceof Map<?, ?> prices)) {
                return 0.0;
            }

            for (Map.Entry<?, ?> entry : prices.entrySet()) {
                Object key = entry.getKey();
                Object value = entry.getValue();

                if (key != null
                        && key.toString().toUpperCase(Locale.ROOT).contains("VAULT")
                        && value instanceof Number number) {
                    return number.doubleValue();
                }
            }

            return 0.0;
        }

        private void updateLimits(Object sellPrice) throws ReflectiveOperationException {
            if (updateLimits != null) {
                updateLimits.invoke(sellPrice);
            }
        }
    }

    private static class PendingSell {
        private double amount;
        private int items;
    }

    private static class PendingSellRequest {
        private final List<ItemStack> compactedDrops;
        private final double multiplier;
        private final Set<Material> whitelist;
        private final Set<Material> blacklist;

        private PendingSellRequest(List<ItemStack> compactedDrops,
                                   double multiplier,
                                   Set<Material> whitelist,
                                   Set<Material> blacklist) {
            this.compactedDrops = compactedDrops;
            this.multiplier = multiplier;
            this.whitelist = whitelist;
            this.blacklist = blacklist;
        }
    }

    public static class SellResult {
        private final double amount;
        private final int soldItems;
        private final List<ItemStack> unsoldItems;

        public SellResult(double amount, int soldItems, List<ItemStack> unsoldItems) {
            this.amount = amount;
            this.soldItems = soldItems;
            this.unsoldItems = unsoldItems == null ? new ArrayList<>() : unsoldItems;
        }

        public static SellResult empty(Collection<ItemStack> drops) {
            List<ItemStack> unsold = new ArrayList<>();

            if (drops != null) {
                for (ItemStack item : drops) {
                    if (item != null && item.getType() != Material.AIR && item.getAmount() > 0) {
                        unsold.add(item.clone());
                    }
                }
            }

            return new SellResult(0.0, 0, unsold);
        }

        public static SellResult queued(Collection<ItemStack> drops) {
            int queuedItems = 0;

            if (drops != null) {
                for (ItemStack item : drops) {
                    if (item != null && item.getType() != Material.AIR && item.getAmount() > 0) {
                        queuedItems += item.getAmount();
                    }
                }
            }

            return new SellResult(0.0, queuedItems, new ArrayList<>());
        }

        public boolean hasSoldItems() {
            return soldItems > 0;
        }

        public double getAmount() {
            return amount;
        }

        public int getSoldItems() {
            return soldItems;
        }

        public List<ItemStack> getUnsoldItems() {
            return unsoldItems;
        }
    }
}
