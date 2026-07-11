package fr.codingdiligence.oxariaEvolutifs.manager.protection;

import org.bukkit.block.Block;
import org.bukkit.entity.Player;

public interface ProtectionHook {

    String getName();

    boolean canBreak(Player player, Block block);
}