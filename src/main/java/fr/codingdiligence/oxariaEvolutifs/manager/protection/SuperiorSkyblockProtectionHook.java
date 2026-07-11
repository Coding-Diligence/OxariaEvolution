package fr.codingdiligence.oxariaEvolutifs.manager.protection;

import com.bgsoftware.superiorskyblock.api.SuperiorSkyblockAPI;
import com.bgsoftware.superiorskyblock.api.island.Island;
import com.bgsoftware.superiorskyblock.api.island.IslandPrivilege;
import com.bgsoftware.superiorskyblock.api.wrappers.SuperiorPlayer;
import fr.codingdiligence.oxariaEvolutifs.OxariaEvolutifs;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

public class SuperiorSkyblockProtectionHook implements ProtectionHook {

    private OxariaEvolutifs plugin;

    public SuperiorSkyblockProtectionHook(OxariaEvolutifs plugin) {
        this.plugin=plugin;
    }

    @Override
    public boolean canBreak(Player player, Block block) {

        Island island = SuperiorSkyblockAPI.getIslandAt(block.getLocation());

        if (island == null) {
            return true;
        }

        SuperiorPlayer sp = SuperiorSkyblockAPI.getPlayer(player);

        plugin.getLogger().info("===== SuperiorSkyblock Debug =====");
        plugin.getLogger().info("Joueur : " + player.getName());
        plugin.getLogger().info("Île joueur : " + sp.getIsland());
        plugin.getLogger().info("Île bloc : " + island);
        plugin.getLogger().info("Même île : " + island.equals(sp.getIsland()));
        plugin.getLogger().info("BREAK : " + island.hasPermission(sp, IslandPrivilege.getByName("BREAK")));
        plugin.getLogger().info("BUILD : " + island.hasPermission(sp, IslandPrivilege.getByName("BUILD")));
        plugin.getLogger().info("================================");

        // Le joueur est membre de cette île
        if (sp.getIsland() != null && sp.getIsland().equals(island)) {
            return true;
        }

        // Sinon on vérifie les permissions de visiteur/coop
        return island.hasPermission(sp, IslandPrivilege.getByName("BREAK"));
    }
    @Override
    public String getName() {
        return "SuperiorSkyblock";
    }
}