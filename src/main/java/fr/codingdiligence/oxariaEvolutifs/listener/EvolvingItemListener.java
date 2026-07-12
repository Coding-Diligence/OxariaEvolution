package fr.codingdiligence.oxariaEvolutifs.listener;

import fr.codingdiligence.oxariaEvolutifs.OxariaEvolutifs;
import fr.codingdiligence.oxariaEvolutifs.gui.AutoSellToggleGui;
import fr.codingdiligence.oxariaEvolutifs.event.EvolvingToolMultiBreakEvent;
import fr.codingdiligence.oxariaEvolutifs.gui.EvolutionConfirmationGui;
import fr.codingdiligence.oxariaEvolutifs.manager.EvolvingItemManager;
import fr.codingdiligence.oxariaEvolutifs.manager.SellManager;
import fr.codingdiligence.oxariaEvolutifs.util.MessageUtil;
import fr.kinuro.oxariaFishing.api.event.OxariaLavaFishCatchEvent;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.SpectralArrow;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.enchantment.PrepareItemEnchantEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;

public class EvolvingItemListener implements Listener {

    private final OxariaEvolutifs plugin;
    private final Random random = new Random();

    public EvolvingItemListener(OxariaEvolutifs plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCropBreakWithWrongEvolvingTool(BlockBreakEvent event) {
        Player player = event.getPlayer();

        if (isDisabledWorld(player.getWorld().getName())) {
            return;
        }

        Block block = event.getBlock();

        if (!isCropBlock(block)) {
            return;
        }

        ItemStack tool = player.getInventory().getItemInMainHand();

        if (!plugin.getItemManager().isEvolvingItem(tool) || isHoe(tool)) {
            return;
        }

        // Bloque avant Jobs Reborn : une culture ne peut être récoltée
        // avec un autre outil évolutif que la houe.
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        Block block = event.getBlock();

        if (isDisabledWorld(player.getWorld().getName())) {
            return;
        }

        ItemStack tool = player.getInventory().getItemInMainHand();

        if (!plugin.getItemManager().isEvolvingItem(tool)) {
            return;
        }

        EvolvingItemManager manager = plugin.getItemManager();
        String id = manager.getItemId(tool);

        // Les cultures sont réservées à la houe évolutive. Avec un autre
        // outil évolutif, la casse est bloquée avant tout gain ou traitement.
        if (isCropBlock(block) && !isHoe(tool)) {
            event.setCancelled(true);
            return;
        }

        // Une couche de neige (Material.SNOW) reste cassable normalement avec
        // la pelle, mais ne donne ni XP évolutive, ni récompense Jobs, ni chance
        // de commande. Le bloc de neige complet (SNOW_BLOCK) reste supporté.
        if (block.getType() == Material.SNOW && isShovel(tool)) {
            return;
        }

        if (manager.isEffectEnabled(tool, "TREE_FELL") && canUseTreeFell(player, tool, block)) {
            event.setCancelled(true);
            breakTreeBlocksOverTime(player, tool, collectTreeBlocks(tool, block));
            return;
        }

        if (isHoe(tool) && isCropBlock(block)) {
            ItemStack currentHoe = getCurrentTool(player, tool);
            int hoeLevel = getHoeLevel(currentHoe);

            if (hoeLevel >= 2) {
                event.setCancelled(true);

                boolean replant = canHoeReplant(currentHoe);
                boolean multiBreak = canHoeUse3x3(hoeLevel);

                if (multiBreak) {
                    List<CropBlockData> crops = collectHoeCropBlocksInstant(tool, block);
                    List<BlockBreakTarget> targets = new ArrayList<>(crops.size());

                    for (CropBlockData crop : crops) {
                        boolean cropReplant = shouldReplantCropType(crop.replantType, replant);
                        targets.add(new BlockBreakTarget(crop.block, cropReplant, cropReplant ? crop.replantType : null));
                    }

                    BreakBatch batch = processBlockTargets(player, currentHoe, targets);

                    if (isJobsDebugEnabled()) {
                        plugin.getLogger().info("[HOE_3X3] " + batch.brokenCount + " culture(s) récoltée(s) autour de "
                                + block.getX() + " " + block.getY() + " " + block.getZ()
                                + " dans le monde " + block.getWorld().getName());
                    }

                    if (batch.brokenCount > 0) {
                        EvolvingToolMultiBreakEvent multiEvent = new EvolvingToolMultiBreakEvent(
                                player,
                                currentHoe,
                                List.copyOf(batch.brokenBlocks),
                                Map.copyOf(batch.brokenMaterials)
                        );
                        Bukkit.getPluginManager().callEvent(multiEvent);
                    }

                    return;
                }

                boolean cropReplant = shouldReplantCropType(block.getType(), replant);
                processBlockTargets(
                        player,
                    currentHoe,
                        List.of(new BlockBreakTarget(block, cropReplant, cropReplant ? block.getType() : null))
                );
                return;
            }
        }

        if (manager.isEffectEnabled(tool, "PICKAXE_3X3") && canUsePickaxe3x3(player, tool, block)) {
            event.setCancelled(true);

            List<Block> blocks = collectPickaxeBlocks(player, tool, block);
            List<BlockBreakTarget> targets = new ArrayList<>(blocks.size());

            for (Block target : blocks) {
                targets.add(new BlockBreakTarget(target, false, null));
            }

            processBlockTargets(player, tool, targets);
            return;
        }

        if (shouldManageDrops(tool)) {
            event.setCancelled(true);
            processBlockTargets(
                    player,
                    tool,
                    List.of(new BlockBreakTarget(block, false, null))
            );
            return;
        }

        if (manager.isEffectEnabled(tool, "SHOVEL_COMMAND_CHANCE")) {
            handleShovelCommand(player, tool);
        }

        if (isCropBlock(block)) {
            if (!isMatureCrop(block)) {
                return;
            }

            manager.addXp(player, tool, manager.getXpPerBlock(id));
            return;
        }

        Map<Material, Integer> singleBroken = new EnumMap<>(Material.class);
        singleBroken.put(block.getType(), 1);

        double miningMoney = 0.0;

        if (plugin.getJobsRebornManager() != null) {
            miningMoney = plugin.getJobsRebornManager()
                    .estimateBreakRewards(player, block.getType())
                    .getMoney();
        }

        manager.recordMiningProgress(tool, singleBroken, miningMoney);

        manager.addXp(player, tool, manager.getXpPerBlock(id));
    }

    private BreakBatch processBlockTargets(Player player,
                                           ItemStack tool,
                                           Collection<BlockBreakTarget> targets) {
        BreakBatch batch = new BreakBatch();

        if (player == null || targets == null || targets.isEmpty()) {
            return batch;
        }

        ItemStack currentTool = getCurrentTool(player, tool);

        if (!plugin.getItemManager().isEvolvingItem(currentTool)) {
            return batch;
        }

        for (BlockBreakTarget target : targets) {
            if (target == null) {
                continue;
            }

            breakSingleBlock(player, currentTool, target, batch);
        }

        if (batch.brokenCount <= 0) {
            return batch;
        }

        Location dropLocation = batch.dropLocation != null
                ? batch.dropLocation
                : player.getLocation();

        processDrops(player, dropLocation, currentTool, batch.drops);

        String id = plugin.getItemManager().getItemId(currentTool);
        int xpPerBlock = plugin.getItemManager().getXpPerBlock(id);

        if (xpPerBlock > 0) {
            plugin.getItemManager().addXp(
                    player,
                    currentTool,
                    xpPerBlock * batch.brokenCount,
                    batch.brokenCount
            );
        }

        double miningMoney = 0.0;

        if (plugin.getJobsRebornManager() != null) {
            miningMoney = plugin.getJobsRebornManager()
                    .grantBreakRewards(player, batch.brokenMaterials)
                    .getMoney();
        }

        plugin.getItemManager().recordMiningProgress(currentTool, batch.brokenMaterials, miningMoney);

        if (plugin.getItemManager().isEffectEnabled(currentTool, "SHOVEL_COMMAND_CHANCE")) {
            for (int i = 0; i < batch.brokenCount; i++) {
                handleShovelCommand(player, currentTool);
            }
        }

        return batch;
    }

    private void breakSingleBlock(Player player,
                                  ItemStack currentTool,
                                  BlockBreakTarget target,
                                  BreakBatch batch) {
        Block block = target.block;

        if (block == null || isDisabledWorld(block.getWorld().getName())) {
            return;
        }

        Material originalType = block.getType();

        if (originalType == Material.AIR || block.isLiquid() || originalType.getHardness() < 0) {
            return;
        }

        if (plugin.getProtectionManager() != null
                && !plugin.getProtectionManager().canBreak(player, block)) {
            if (isJobsDebugEnabled()) {
                plugin.getLogger().info("[MANUAL_BREAK] Protection: " + player.getName()
                        + " ne peut pas casser " + originalType.name()
                        + " en " + block.getWorld().getName()
                        + " " + block.getX() + " " + block.getY() + " " + block.getZ());
            }
            return;
        }

        Location location = block.getLocation();
        Collection<ItemStack> drops = block.getDrops(currentTool);

        if (batch.dropLocation == null) {
            batch.dropLocation = location.clone();
        }

        if (drops != null && !drops.isEmpty()) {
            for (ItemStack drop : drops) {
                if (drop != null && drop.getType() != Material.AIR && drop.getAmount() > 0) {
                    batch.drops.add(drop.clone());
                }
            }
        }

        block.setType(Material.AIR, false);

        if (target.replant && target.replantType != null) {
            replantInstantly(block, target.replantType);
        }

        batch.brokenCount++;
        batch.brokenBlocks.add(block);
        batch.brokenMaterials.merge(originalType, 1, Integer::sum);
    }

    private void replantInstantly(Block block, Material material) {
        if (block == null || material == null) {
            return;
        }

        block.setType(material, false);

        if (block.getBlockData() instanceof Ageable ageable) {
            ageable.setAge(0);
            block.setBlockData(ageable, false);
        }
    }

    private boolean isJobsDebugEnabled() {
        return plugin.getConfig().getBoolean("jobs-reborn.debug", false)
                || plugin.getConfig().getBoolean("settings.jobs-reborn.debug", false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemHeld(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();

        if (isDisabledWorld(player.getWorld().getName())) {
            return;
        }

        Bukkit.getScheduler().runTask(plugin, () -> {
            ItemStack held = player.getInventory().getItemInMainHand();

            if (plugin.getItemManager().hasEvolvingData(held)) {
                plugin.getItemManager().refreshItem(player, held);
                player.getInventory().setItemInMainHand(held);
                player.updateInventory();
            }
        });
    }

    @EventHandler
    public void onOxariaLavaFishCatch(OxariaLavaFishCatchEvent event) {
        Player player = event.getPlayer();

        if (isDisabledWorld(player.getWorld().getName())) {
            return;
        }

        ItemStack rod = player.getInventory().getItemInMainHand();

        if (rod == null || rod.getType() != Material.FISHING_ROD) {
            return;
        }

        if (!plugin.getItemManager().isEvolvingItem(rod)) {
            return;
        }

        String id = plugin.getItemManager().getItemId(rod);
        plugin.getItemManager().recordFishCatch(rod);

        plugin.getItemManager().addXp(
                player,
                rod,
                plugin.getItemManager().getXpPerFish(id)
        );
    }

    private ItemStack getCurrentTool(Player player, ItemStack fallback) {
        ItemStack current = player.getInventory().getItemInMainHand();

        if (plugin.getItemManager().isEvolvingItem(current)) {
            return current;
        }

        return fallback;
    }

    private boolean isHoe(ItemStack tool) {
        return tool != null && tool.getType().name().endsWith("_HOE");
    }

    private boolean isShovel(ItemStack tool) {
        return tool != null && tool.getType().name().endsWith("_SHOVEL");
    }

    private boolean shouldManageDrops(ItemStack tool) {
        if (plugin.getItemManager().isAutoSellEnabled(tool)) {
            return true;
        }

        return isDropsToInventoryEnabled(tool);
    }

    private void processDrops(Player player, Location location, ItemStack tool, Collection<ItemStack> drops) {
        if (drops == null || drops.isEmpty()) {
            return;
        }

        if (plugin.getItemManager().isAutoSellEnabled(tool)) {
            ConfigurationSection autoSell = plugin.getItemManager().getEffectSection(tool, "AUTO_SELL");
            SellManager.SellResult result = plugin.getSellManager().sellItems(player, drops, autoSell);

            plugin.getSellManager().dropUnsoldItems(location, result.getUnsoldItems());
            return;
        }

        if (isHoe(tool) && getHoeLevel(tool) >= 3) {
            giveDropsToInventory(player, location, drops);
            return;
        }

        if (isDropsToInventoryEnabled(tool)) {
            giveDropsToInventory(player, location, drops);
            return;
        }

        if (location.getWorld() == null) {
            return;
        }

        for (ItemStack drop : drops) {
            if (drop == null || drop.getType() == Material.AIR || drop.getAmount() <= 0) {
                continue;
            }

            location.getWorld().dropItemNaturally(location, drop);
        }
    }

    private boolean isDropsToInventoryEnabled(ItemStack tool) {
        if (plugin.getItemManager().isAutoSellEnabled(tool)) {
            return false;
        }

        ConfigurationSection section = plugin.getItemManager().getEffectSection(tool, "DROPS_TO_INVENTORY");

        return section != null && section.getBoolean("enabled", false);
    }

    private void giveDropsToInventory(Player player, Location location, Collection<ItemStack> drops) {
        if (location.getWorld() == null) {
            return;
        }

        for (ItemStack drop : drops) {
            if (drop == null || drop.getType() == Material.AIR || drop.getAmount() <= 0) {
                continue;
            }

            HashMap<Integer, ItemStack> leftovers = player.getInventory().addItem(drop.clone());

            for (ItemStack leftover : leftovers.values()) {
                if (leftover != null && leftover.getType() != Material.AIR) {
                    location.getWorld().dropItemNaturally(location, leftover);
                }
            }
        }
    }

    private List<CropBlockData> collectHoeCropBlocksInstant(ItemStack tool, Block center) {
        ConfigurationSection effect = plugin.getItemManager().getEffectSection(tool, "HOE_3X3");

        int radius = effect == null ? 1 : Math.max(0, effect.getInt("radius", 1));

        List<CropBlockData> crops = new ArrayList<>();

        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                Block block = center.getRelative(x, 0, z);

                if (!isCropBlock(block)) {
                    continue;
                }

                if (!isMatureCrop(block)) {
                    continue;
                }

                crops.add(new CropBlockData(block, block.getType()));
            }
        }

        return crops;
    }

    private boolean isCropBlock(Block block) {
        Material type = block.getType();

        return switch (type) {
            case WHEAT, CARROTS, POTATOES, BEETROOTS, NETHER_WART,
                    MELON, PUMPKIN, COCOA, SWEET_BERRY_BUSH -> true;
            default -> false;
        };
    }

    private boolean canUsePickaxe3x3(Player player, ItemStack tool, Block center) {
        ConfigurationSection effect = plugin.getItemManager().getEffectSection(tool, "PICKAXE_3X3");

        if (effect == null || !effect.getBoolean("enabled", false)) {
            return false;
        }

        if (!isWorldAllowed(effect, player.getWorld().getName())) {
            return false;
        }

        return isBlockAllowed(effect, center.getType());
    }
    private static class BlockBreakTarget {
        private final Block block;
        private final boolean replant;
        private final Material replantType;

        private BlockBreakTarget(Block block, boolean replant, Material replantType) {
            this.block = block;
            this.replant = replant;
            this.replantType = replantType;
        }
    }

    private static class BreakBatch {
        private final List<ItemStack> drops = new ArrayList<>();
        private final List<Block> brokenBlocks = new ArrayList<>();
        private final Map<Material, Integer> brokenMaterials = new EnumMap<>(Material.class);
        private Location dropLocation;
        private int brokenCount;
    }

    private static class CropBlockData {

        private final Block block;
        private final Material replantType;

        private CropBlockData(Block block, Material replantType) {
            this.block = block;
            this.replantType = replantType;
        }
    }

    private List<Block> collectPickaxeBlocks(Player player, ItemStack tool, Block center) {
        ConfigurationSection effect = plugin.getItemManager().getEffectSection(tool, "PICKAXE_3X3");

        int radius = effect == null ? 1 : Math.max(0, effect.getInt("radius", 1));
        boolean onlySameType = effect != null && effect.getBoolean("only-same-type", false);

        List<Block> blocks = get3x3Blocks(player, center, radius);
        List<Block> allowedBlocks = new ArrayList<>();

        for (Block block : blocks) {
            if (block.getType() == Material.AIR || block.isLiquid()) {
                continue;
            }

            if (block.getType().getHardness() < 0) {
                continue;
            }

            if (onlySameType && block.getType() != center.getType()) {
                continue;
            }

            if (!isBlockAllowed(effect, block.getType())) {
                continue;
            }

            allowedBlocks.add(block);
        }

        return allowedBlocks;
    }

    private List<Block> get3x3Blocks(Player player, Block center, int radius) {
        List<Block> blocks = new ArrayList<>();

        float pitch = player.getLocation().getPitch();
        BlockFace facing = player.getFacing();

        for (int a = -radius; a <= radius; a++) {
            for (int b = -radius; b <= radius; b++) {
                Block block;

                if (Math.abs(pitch) > 50) {
                    block = center.getRelative(a, 0, b);
                } else if (facing == BlockFace.NORTH || facing == BlockFace.SOUTH) {
                    block = center.getRelative(a, b, 0);
                } else {
                    block = center.getRelative(0, b, a);
                }

                blocks.add(block);
            }
        }

        return blocks;
    }

    private boolean canUseTreeFell(Player player, ItemStack tool, Block block) {
        ConfigurationSection effect = plugin.getItemManager().getEffectSection(tool, "TREE_FELL");

        if (effect == null || !effect.getBoolean("enabled", false)) {
            return false;
        }

        if (!isWorldAllowed(effect, player.getWorld().getName())) {
            return false;
        }

        return isLogAllowed(effect, block.getType());
    }

    private List<Block> collectTreeBlocks(ItemStack tool, Block start) {
        ConfigurationSection effect = plugin.getItemManager().getEffectSection(tool, "TREE_FELL");

        int maxBlocks = effect == null ? 128 : Math.max(1, effect.getInt("max-blocks", 128));

        Set<Location> visited = new HashSet<>();
        Queue<Block> queue = new ArrayDeque<>();
        List<Block> logs = new ArrayList<>();

        queue.add(start);
        visited.add(start.getLocation());

        while (!queue.isEmpty() && logs.size() < maxBlocks) {
            Block current = queue.poll();

            if (!isLogAllowed(effect, current.getType())) {
                continue;
            }

            logs.add(current);

            for (int x = -1; x <= 1; x++) {
                for (int y = -1; y <= 1; y++) {
                    for (int z = -1; z <= 1; z++) {
                        if (x == 0 && y == 0 && z == 0) {
                            continue;
                        }

                        Block relative = current.getRelative(x, y, z);
                        Location relativeLocation = relative.getLocation();

                        if (visited.contains(relativeLocation)) {
                            continue;
                        }

                        if (!isLogAllowed(effect, relative.getType())) {
                            continue;
                        }

                        visited.add(relativeLocation);
                        queue.add(relative);
                    }
                }
            }
        }

        return logs;
    }

    private boolean isLogAllowed(ConfigurationSection effect, Material material) {
        if (!isLogMaterial(material)) {
            return false;
        }

        if (effect == null) {
            return true;
        }

        List<String> whitelist = effect.getStringList("logs-whitelist");

        if (whitelist.isEmpty()) {
            return true;
        }

        for (String raw : whitelist) {
            Material allowed = Material.matchMaterial(raw);

            if (allowed != null && allowed == material) {
                return true;
            }
        }

        return false;
    }

    private boolean isLogMaterial(Material material) {
        String name = material.name();

        return name.endsWith("_LOG")
                || name.endsWith("_WOOD")
                || name.endsWith("_STEM")
                || name.endsWith("_HYPHAE")
                || name.equals("MANGROVE_ROOTS");
    }

    private boolean isWorldAllowed(ConfigurationSection effect, String worldName) {
        List<String> worlds = effect.getStringList("worlds");

        if (worlds.isEmpty()) {
            return true;
        }

        for (String world : worlds) {
            if (world.equalsIgnoreCase(worldName)) {
                return true;
            }
        }

        return false;
    }

    private boolean isBlockAllowed(ConfigurationSection effect, Material material) {
        List<String> whitelist = effect.getStringList("blocks-whitelist");

        if (whitelist.isEmpty()) {
            return true;
        }

        for (String raw : whitelist) {
            Material allowed = Material.matchMaterial(raw);

            if (allowed != null && allowed == material) {
                return true;
            }
        }

        return false;
    }

    private boolean isMatureCrop(Block block) {
        if (block == null) {
            return false;
        }

        Material type = block.getType();

        return switch (type) {
            case WHEAT, CARROTS, POTATOES, BEETROOTS, NETHER_WART, COCOA -> {
                if (!(block.getBlockData() instanceof Ageable ageable)) {
                    yield false;
                }

                yield ageable.getAge() >= ageable.getMaximumAge();
            }
            case SWEET_BERRY_BUSH -> {
                if (!(block.getBlockData() instanceof Ageable ageable)) {
                    yield false;
                }

                yield ageable.getAge() >= 2;
            }
            case MELON, PUMPKIN -> true;
            default -> false;
        };
    }

    private boolean shouldReplantCropType(Material type, boolean replant) {
        if (!replant || type == null) {
            return false;
        }

        return type != Material.MELON && type != Material.PUMPKIN;
    }

    private boolean canHoeReplant(ItemStack hoe) {
        int hoeLevel = getHoeLevel(hoe);
        return hoeLevel >= 5;
    }

    private boolean canHoeUse3x3(int hoeLevel) {
        return hoeLevel >= 4;
    }

    private int getHoeLevel(ItemStack hoe) {
        if (hoe == null || !isHoe(hoe) || !plugin.getItemManager().isEvolvingItem(hoe)) {
            return 0;
        }

        return plugin.getItemManager().getLevel(hoe);
    }

    private void handleShovelCommand(Player player, ItemStack tool) {
        ConfigurationSection effect = plugin.getItemManager().getEffectSection(tool, "SHOVEL_COMMAND_CHANCE");

        if (effect == null || !effect.getBoolean("enabled", false)) {
            return;
        }

        int chanceOneIn = Math.max(1, effect.getInt("chance-one-in", 100));

        if (random.nextInt(chanceOneIn) != 0) {
            return;
        }

        for (String rawCommand : effect.getStringList("commands")) {
            String command = rawCommand
                    .replace("{player}", player.getName())
                    .replace("{uuid}", player.getUniqueId().toString());

            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
        }
    }

    @EventHandler
    public void onBowShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }

        ItemStack bow = event.getBow();

        if (!plugin.getItemManager().isEvolvingItem(bow)) {
            return;
        }

        String id = plugin.getItemManager().getItemId(bow);
        plugin.getItemManager().addXp(player, bow, plugin.getItemManager().getXpPerMobKill(id));
        plugin.getItemManager().recordArrowShot(bow);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }

        if (event.getItem() == null) {
            return;
        }

        Player player = event.getPlayer();
        ItemStack item = event.getItem();

        if (isDisabledWorld(player.getWorld().getName())) {
            return;
        }

        if (!plugin.getItemManager().isEvolvingItem(item)) {
            return;
        }

        if (player.isSneaking()) {
            switch (event.getAction()) {
                case RIGHT_CLICK_AIR, RIGHT_CLICK_BLOCK -> {
                    EvolvingItemManager itemManager = plugin.getItemManager();
                    String itemId = itemManager.getItemId(item);

                    if (itemId == null || !itemManager.isItemEnabled(itemId)) {
                        return;
                    }

                    int level = itemManager.getLevel(item);

                    if (level >= 5 && itemManager.hasAutoSellFeature(item)) {
                        event.setCancelled(true);
                        openAutoSellGui(player, item);
                        return;
                    }

                    if (level >= itemManager.getMaxLevel(itemId)) {
                        return;
                    }

                    event.setCancelled(true);

                    if (!itemManager.canEvolveWithRequirements(player, item)) {
                        MessageUtil.send(player, MessageUtil.message(plugin, "evolution-gui-requirements-missing"));
                        return;
                    }

                    openEvolutionGui(player, item);
                    return;
                }
                default -> {
                    return;
                }
            }
        }

        if (!plugin.getItemManager().isEffectEnabled(item, "BOW_INSTANT_SHOT")) {
            return;
        }

        if (item.getType() != Material.BOW) {
            return;
        }

        switch (event.getAction()) {
            case RIGHT_CLICK_AIR, RIGHT_CLICK_BLOCK -> {
            }
            default -> {
                return;
            }
        }

        if (player.hasCooldown(Material.BOW)) {
            return;
        }

        ConfigurationSection effect = plugin.getItemManager().getEffectSection(item, "BOW_INSTANT_SHOT");

        if (effect == null || !effect.getBoolean("enabled", false)) {
            return;
        }

        boolean consumeArrow = effect.getBoolean("consume-arrow", true);
        boolean infinity = getEnchantLevel(item, "infinity") > 0;

        ItemStack arrowItem = findArrow(player);

        if (arrowItem == null && player.getGameMode() != GameMode.CREATIVE) {
            MessageUtil.send(player, MessageUtil.message(plugin, "no-arrow"));
            return;
        }

        if (consumeArrow && !infinity && player.getGameMode() != GameMode.CREATIVE) {
            removeOneArrow(player);
        }

        event.setCancelled(true);

        double velocity = effect.getDouble("velocity", 3.0);
        int cooldownTicks = Math.max(1, effect.getInt("cooldown-ticks", 4));

        AbstractArrow arrow;

        if (arrowItem != null && arrowItem.getType() == Material.SPECTRAL_ARROW) {
            arrow = player.launchProjectile(SpectralArrow.class);
        } else {
            arrow = player.launchProjectile(Arrow.class);
        }

        arrow.setVelocity(player.getEyeLocation().getDirection().multiply(velocity));
        arrow.setShooter(player);
        arrow.setCritical(true);

        applyBowEnchantments(item, arrow);

        player.setCooldown(Material.BOW, cooldownTicks);
        player.playSound(player.getLocation(), Sound.ENTITY_ARROW_SHOOT, 1.0f, 1.4f);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPrepareEnchant(PrepareItemEnchantEvent event) {
        if (plugin.getItemManager().isEvolvingItem(event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEnchantItem(EnchantItemEvent event) {
        if (plugin.getItemManager().isEvolvingItem(event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        ItemStack first = event.getInventory().getFirstItem();
        ItemStack second = event.getInventory().getSecondItem();

        if (!plugin.getItemManager().isEvolvingItem(first)) {
            return;
        }

        if (!hasAnyEnchant(second)) {
            return;
        }

        event.setResult(null);
    }

    private boolean hasAnyEnchant(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) {
            return false;
        }

        if (!item.getEnchantments().isEmpty()) {
            return true;
        }

        if (item.getItemMeta() instanceof EnchantmentStorageMeta storageMeta
                && !storageMeta.getStoredEnchants().isEmpty()) {
            return true;
        }

        return false;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEvolutionGuiClick(InventoryClickEvent event) {
        InventoryHolder holder = event.getView().getTopInventory().getHolder();

        if (holder instanceof AutoSellToggleGui gui) {
            event.setCancelled(true);

            if (!(event.getWhoClicked() instanceof Player player)) {
                return;
            }

            if (!player.getUniqueId().equals(gui.getPlayerId())) {
                return;
            }

            if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) {
                return;
            }

            boolean clickedAutoSell = event.getSlot() == gui.getAutoSellSlot();
            boolean clickedSilkTouch = gui.hasSilkTouchToggle() && event.getSlot() == gui.getSilkTouchSlot();
            boolean clickedFireAspect = gui.hasFireAspectToggle() && event.getSlot() == gui.getFireAspectSlot();

            if (!clickedAutoSell && !clickedSilkTouch && !clickedFireAspect) {
                return;
            }

            ItemStack current = player.getInventory().getItemInMainHand();
            ItemStack preview = gui.getPreviewItem();

            if (preview == null
                    || !plugin.getItemManager().hasEvolvingData(current)
                    || !plugin.getItemManager().hasEvolvingData(preview)
                    || !Objects.equals(plugin.getItemManager().getItemId(current), plugin.getItemManager().getItemId(preview))
                    || plugin.getItemManager().getLevel(current) != plugin.getItemManager().getLevel(preview)
                    || !plugin.getItemManager().hasAutoSellFeature(current)) {
                MessageUtil.send(player, MessageUtil.message(plugin, "auto-sell-toggle-item-changed"));
                player.closeInventory();
                return;
            }

            if (clickedAutoSell) {
                boolean currentState = plugin.getItemManager().isAutoSellEnabled(current);

                if (!plugin.getItemManager().setAutoSellEnabled(player, current, !currentState)) {
                    MessageUtil.send(player, MessageUtil.message(plugin, "auto-sell-toggle-unavailable"));
                    return;
                }

                player.getInventory().setItemInMainHand(current);

                MessageUtil.send(
                        player,
                        MessageUtil.message(plugin, currentState ? "auto-sell-toggle-disabled" : "auto-sell-toggle-enabled")
                );

                openAutoSellGui(player, current);
                return;
            }

            if (clickedSilkTouch) {
                boolean currentSilkState = plugin.getItemManager().isSilkTouchEnabled(current);

                if (!plugin.getItemManager().setSilkTouchEnabled(player, current, !currentSilkState)) {
                    MessageUtil.send(player, MessageUtil.message(plugin, "silk-touch-toggle-unavailable"));
                    return;
                }

                player.getInventory().setItemInMainHand(current);

                MessageUtil.send(
                        player,
                        MessageUtil.message(plugin, currentSilkState ? "silk-touch-toggle-disabled" : "silk-touch-toggle-enabled")
                );

                openAutoSellGui(player, current);
                return;
            }

            if (clickedFireAspect) {
                boolean currentFireState = plugin.getItemManager().isFireAspectEnabled(current);

                if (!plugin.getItemManager().setFireAspectEnabled(player, current, !currentFireState)) {
                    MessageUtil.send(player, MessageUtil.message(plugin, "fire-aspect-toggle-unavailable"));
                    return;
                }

                player.getInventory().setItemInMainHand(current);

                MessageUtil.send(
                        player,
                        MessageUtil.message(plugin, currentFireState ? "fire-aspect-toggle-disabled" : "fire-aspect-toggle-enabled")
                );

                openAutoSellGui(player, current);
            }

            return;
        }

        if (!(holder instanceof EvolutionConfirmationGui gui)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        if (!player.getUniqueId().equals(gui.getPlayerId())) {
            return;
        }

        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }

        if (event.getSlot() == gui.getConfirmSlot()) {
            ItemStack current = player.getInventory().getItemInMainHand();

            ItemStack preview = gui.getPreviewItem();

            if (preview == null
                    || !plugin.getItemManager().hasEvolvingData(current)
                    || !plugin.getItemManager().hasEvolvingData(preview)
                    || !Objects.equals(plugin.getItemManager().getItemId(current), plugin.getItemManager().getItemId(preview))
                    || plugin.getItemManager().getLevel(current) != plugin.getItemManager().getLevel(preview)) {
                MessageUtil.send(player, MessageUtil.message(plugin, "evolution-gui-item-changed"));
                player.closeInventory();
                return;
            }

            if (!plugin.getItemManager().purchaseEvolution(player, current)) {
                return;
            }

            player.closeInventory();
            return;
        }

        if (event.getSlot() == gui.getCancelSlot()) {
            player.closeInventory();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEvolutionGuiDrag(InventoryDragEvent event) {
        InventoryHolder holder = event.getView().getTopInventory().getHolder();

        if (holder instanceof EvolutionConfirmationGui || holder instanceof AutoSellToggleGui) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onEvolutionGuiClose(org.bukkit.event.inventory.InventoryCloseEvent event) {
        InventoryHolder holder = event.getInventory().getHolder();

        if (holder instanceof AutoSellToggleGui gui && event.getPlayer() instanceof Player player) {
            if (player.getUniqueId().equals(gui.getPlayerId())) {
                return;
            }
        }

        if (holder instanceof EvolutionConfirmationGui gui && event.getPlayer() instanceof Player player) {
            if (player.getUniqueId().equals(gui.getPlayerId())) {
                // GUI virtuelle, aucun item n'est conservé.
            }
        }
    }

    private void openEvolutionGui(Player player, ItemStack item) {
        EvolvingItemManager itemManager = plugin.getItemManager();
        double cost = itemManager.getEvolutionCost(item);

        if (cost <= 0.0) {
            MessageUtil.send(player, MessageUtil.message(plugin, "evolution-gui-no-cost"));
            return;
        }

        EvolutionConfirmationGui gui = new EvolutionConfirmationGui(player, item, cost);
        gui.open(player);
    }

    private void openAutoSellGui(Player player, ItemStack item) {
        EvolvingItemManager itemManager = plugin.getItemManager();

        if (!itemManager.hasAutoSellFeature(item)) {
            MessageUtil.send(player, MessageUtil.message(plugin, "auto-sell-toggle-unavailable"));
            return;
        }

        AutoSellToggleGui gui = new AutoSellToggleGui(
            player,
            item,
            itemManager.isAutoSellEnabled(item),
            itemManager.hasSilkTouchToggleFeature(item),
                itemManager.isSilkTouchEnabled(item),
                itemManager.hasFireAspectToggleFeature(item),
                itemManager.isFireAspectEnabled(item)
        );
        gui.open(player);
    }

    private void applyBowEnchantments(ItemStack bow, AbstractArrow arrow) {
        int power = getEnchantLevel(bow, "power");
        int punch = getEnchantLevel(bow, "punch");
        int flame = getEnchantLevel(bow, "flame");

        double damage = arrow.getDamage();

        if (power > 0) {
            damage += 0.5D * power + 0.5D;
        }

        arrow.setDamage(damage);

        if (punch > 0) {
            arrow.setKnockbackStrength(punch);
        }

        if (flame > 0) {
            arrow.setFireTicks(100);
        }
    }

    private int getEnchantLevel(ItemStack item, String key) {
        Enchantment enchantment = Registry.ENCHANTMENT.get(NamespacedKey.minecraft(key));

        if (enchantment == null) {
            return 0;
        }

        return item.getEnchantmentLevel(enchantment);
    }

    private ItemStack findArrow(Player player) {
        for (ItemStack content : player.getInventory().getContents()) {
            if (content == null) {
                continue;
            }

            if (content.getType() == Material.ARROW
                    || content.getType() == Material.SPECTRAL_ARROW
                    || content.getType() == Material.TIPPED_ARROW) {
                return content;
            }
        }

        return null;
    }

    private boolean removeOneArrow(Player player) {
        ItemStack[] contents = player.getInventory().getContents();

        for (int i = 0; i < contents.length; i++) {
            ItemStack content = contents[i];

            if (content == null) {
                continue;
            }

            if (content.getType() != Material.ARROW
                    && content.getType() != Material.SPECTRAL_ARROW
                    && content.getType() != Material.TIPPED_ARROW) {
                continue;
            }

            if (content.getAmount() <= 1) {
                player.getInventory().setItem(i, null);
            } else {
                content.setAmount(content.getAmount() - 1);
            }

            return true;
        }

        return false;
    }

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player)) {
            return;
        }
        if (isDisabledWorld(player.getWorld().getName())) {
            return;
        }
        if (!(event.getEntity() instanceof LivingEntity victim)) {
            return;
        }

        ItemStack weapon = player.getInventory().getItemInMainHand();

        if (!plugin.getItemManager().isEvolvingItem(weapon)) {
            return;
        }

        if (!plugin.getItemManager().isEffectEnabled(weapon, "SWORD_FAST_ATTACK")) {
            return;
        }

        ConfigurationSection effect = plugin.getItemManager().getEffectSection(weapon, "SWORD_FAST_ATTACK");

        if (effect == null) {
            return;
        }

        double damageMultiplier = effect.getDouble("damage-multiplier", 1.0);
        int noDamageTicks = Math.max(0, effect.getInt("no-damage-ticks", 6));
        boolean ignoreAttackCooldown = effect.getBoolean("ignore-attack-cooldown", true);

        double damage = event.getDamage();

        if (ignoreAttackCooldown) {
            double cooldown = Math.max(0.2D, player.getAttackCooldown());
            damage = damage / cooldown;
        }

        event.setDamage(damage * damageMultiplier);

        Bukkit.getScheduler().runTask(plugin, () -> victim.setNoDamageTicks(noDamageTicks));
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();

        if (killer == null) {
            return;
        }
        if (isDisabledWorld(killer.getWorld().getName())) {
            return;
        }

        ItemStack weapon = killer.getInventory().getItemInMainHand();

        if (!plugin.getItemManager().isEvolvingItem(weapon)) {
            return;
        }

        String id = plugin.getItemManager().getItemId(weapon);

        if (plugin.getItemManager().isAutoSellEnabled(weapon)) {
            ConfigurationSection autoSell = plugin.getItemManager().getEffectSection(weapon, "AUTO_SELL");

            SellManager.SellResult result = plugin.getSellManager().sellItems(killer, event.getDrops(), autoSell);

            if (result.hasSoldItems()) {
                event.getDrops().clear();
                event.getDrops().addAll(result.getUnsoldItems());
            }
        }

        if (weapon.getType() == Material.BOW) {
            plugin.getItemManager().recordBowMobKill(weapon);
        }

        if (weapon.getType().name().endsWith("_SWORD")) {
            plugin.getItemManager().recordBowMobKill(weapon);
        }

        plugin.getItemManager().addXp(killer, weapon, plugin.getItemManager().getXpPerMobKill(id));
    }

    @EventHandler
    public void onFish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH) {
            return;
        }

        Player player = event.getPlayer();

        if (isDisabledWorld(player.getWorld().getName())) {
            return;
        }

        if (event.getHook() != null && isFishingHookInLava(event.getHook().getLocation())) {
            return;
        }

        ItemStack rod = player.getInventory().getItemInMainHand();

        if (rod == null || rod.getType() != Material.FISHING_ROD) {
            return;
        }

        if (!plugin.getItemManager().isEvolvingItem(rod)) {
            return;
        }

        String id = plugin.getItemManager().getItemId(rod);
        plugin.getItemManager().recordFishCatch(rod);
        plugin.getItemManager().addXp(player, rod, plugin.getItemManager().getXpPerFish(id));
    }
    private boolean isFishingHookInLava(Location location) {
        if (location == null) {
            return false;
        }

        Block block = location.getBlock();
        Block below = block.getRelative(BlockFace.DOWN);

        return block.getType() == Material.LAVA || below.getType() == Material.LAVA;
    }
    private boolean isDisabledWorld(String worldName) {
        if (worldName == null || worldName.isBlank()) {
            return false;
        }

        for (String disabledWorld : plugin.getConfig().getStringList("settings.disabled-worlds")) {
            if (disabledWorld.equalsIgnoreCase(worldName)) {
                return true;
            }
        }

        return false;
    }
    private void breakTreeBlocksOverTime(Player player, ItemStack tool, List<Block> blocks) {
        if (blocks == null || blocks.isEmpty()) {
            return;
        }

        ConfigurationSection effect = plugin.getItemManager().getEffectSection(tool, "TREE_FELL");

        int blocksPerTick = 1;

        if (effect != null) {
            blocksPerTick = Math.max(1, effect.getInt("blocks-per-tick", 1));
        }

        Queue<Block> queue = new ArrayDeque<>(blocks);
        int finalBlocksPerTick = blocksPerTick;

        new BukkitRunnable() {
            @Override
            public void run() {
                if (!player.isOnline()) {
                    cancel();
                    return;
                }

                ItemStack currentTool = player.getInventory().getItemInMainHand();

                if (!plugin.getItemManager().isEvolvingItem(currentTool)) {
                    cancel();
                    return;
                }

                if (!plugin.getItemManager().isEffectEnabled(currentTool, "TREE_FELL")) {
                    cancel();
                    return;
                }

                int selectedThisTick = 0;
                List<BlockBreakTarget> targets = new ArrayList<>(finalBlocksPerTick);

                while (!queue.isEmpty() && selectedThisTick < finalBlocksPerTick) {
                    Block block = queue.poll();

                    if (block == null || block.getType() == Material.AIR || block.isLiquid()) {
                        continue;
                    }

                    if (!canUseTreeFell(player, currentTool, block)) {
                        continue;
                    }

                    targets.add(new BlockBreakTarget(block, false, null));
                    selectedThisTick++;
                }

                if (!targets.isEmpty()) {
                    processBlockTargets(player, currentTool, targets);
                }

                if (queue.isEmpty()) {
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }
}