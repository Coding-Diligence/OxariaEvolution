package fr.codingdiligence.oxariaEvolutifs.manager.protection;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.util.Location;
import com.sk89q.worldedit.world.World;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import fr.codingdiligence.oxariaEvolutifs.OxariaEvolutifs;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

public class WorldGuardProtectionHook implements ProtectionHook {

    private final OxariaEvolutifs plugin;

    public WorldGuardProtectionHook(OxariaEvolutifs plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getName() {
        return "WorldGuard";
    }

    @Override
    public boolean canBreak(Player player, Block block) {
        try {
            LocalPlayer localPlayer = WorldGuardPlugin.inst().wrapPlayer(player);
            World world = BukkitAdapter.adapt(player.getWorld());

            boolean respectBypass = plugin.getConfig().getBoolean(
                    "settings.protection.worldguard.respect-bypass",
                    true
            );

            if (respectBypass && WorldGuard.getInstance().getPlatform().getSessionManager().hasBypass(localPlayer, world)) {
                return true;
            }

            Location location = BukkitAdapter.adapt(block.getLocation());
            RegionQuery query = WorldGuard.getInstance().getPlatform().getRegionContainer().createQuery();

            return query.testState(location, localPlayer, Flags.BLOCK_BREAK);
        } catch (Throwable throwable) {
            if (plugin.getConfig().getBoolean("settings.protection.debug", false)) {
                plugin.getLogger().warning("Erreur WorldGuard canBreak : " + throwable.getMessage());
            }

            return true;
        }
    }
}