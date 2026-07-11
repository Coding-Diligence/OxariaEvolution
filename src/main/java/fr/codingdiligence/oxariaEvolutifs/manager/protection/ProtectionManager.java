package fr.codingdiligence.oxariaEvolutifs.manager.protection;

import fr.codingdiligence.oxariaEvolutifs.OxariaEvolutifs;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

public class ProtectionManager {

    private final OxariaEvolutifs plugin;

    private ProtectionHook worldGuardHook;

    private ProtectionHook superiorSkyblockHook;

    public ProtectionManager(OxariaEvolutifs plugin) {
        this.plugin = plugin;
    }

    private void loadSuperiorSkyblock() {

        if (!plugin.getConfig().getBoolean("settings.protection.superiorskyblock.enabled", true))
            return;

        if (Bukkit.getPluginManager().getPlugin("SuperiorSkyblock2") == null)
            return;

        superiorSkyblockHook = new SuperiorSkyblockProtectionHook(plugin);

        plugin.getLogger().info("Hook protection chargé : SuperiorSkyblock.");
    }

    public void reload() {
        worldGuardHook = null;
        superiorSkyblockHook = null;

        if (!plugin.getConfig().getBoolean("settings.protection.enabled", true)) {
            plugin.getLogger().info("ProtectionManager désactivé.");
            return;
        }

        loadWorldGuard();
        loadSuperiorSkyblock();
    }

    private void loadWorldGuard() {
        if (!plugin.getConfig().getBoolean("settings.protection.worldguard.enabled", true)) {
            return;
        }

        if (Bukkit.getPluginManager().getPlugin("WorldGuard") == null) {
            if (plugin.getConfig().getBoolean("settings.protection.debug", false)) {
                plugin.getLogger().info("WorldGuard non trouvé, hook protection ignoré.");
            }
            return;
        }

        try {
            Class<?> hookClass = Class.forName(
                    "fr.codingdiligence.oxariaEvolutifs.manager.protection.WorldGuardProtectionHook"
            );

            Object hook = hookClass.getConstructor(OxariaEvolutifs.class).newInstance(plugin);

            if (hook instanceof ProtectionHook protectionHook) {
                this.worldGuardHook = protectionHook;
                plugin.getLogger().info("Hook protection chargé : WorldGuard.");
            }
        } catch (Throwable throwable) {
            plugin.getLogger().warning("Impossible de charger le hook WorldGuard : " + throwable.getMessage());
        }
    }

    public boolean canBreak(Player player, Block block) {
        if (player == null || block == null) {
            return false;
        }

        if (!plugin.getConfig().getBoolean("settings.protection.enabled", true)) {
            return true;
        }

        String bypassPermission = plugin.getConfig().getString(
                "settings.protection.bypass-permission",
                "oxariaevolutifs.protection.bypass"
        );

        if (bypassPermission != null && !bypassPermission.isBlank() && player.hasPermission(bypassPermission)) {
            return true;
        }

        Material type = block.getType();

        if (type == Material.AIR || block.isLiquid()) {
            return false;
        }

        if (type.getHardness() < 0) {
            return false;
        }

        if (worldGuardHook != null && !worldGuardHook.canBreak(player, block)) {
            debug(player.getName() + " ne peut pas casser " + type.name() + " en WorldGuard.");
            return false;
        }
        if (superiorSkyblockHook != null && !superiorSkyblockHook.canBreak(player, block)) {
            debug(player.getName() + " ne peut pas casser " + type.name() + " sur son île.");
            return false;
        }

        return true;
    }

    private void debug(String message) {
        if (plugin.getConfig().getBoolean("settings.protection.debug", false)) {
            plugin.getLogger().info("[Protection] " + message);
        }
    }
}