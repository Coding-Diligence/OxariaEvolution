package fr.codingdiligence.oxariaEvolutifs.event;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Map;

public class EvolvingToolMultiBreakEvent extends Event {

    private static final HandlerList handlers = new HandlerList();

    private final Player player;
    private final ItemStack tool;
    private final List<Block> blocks;
    private final Map<Material, Integer> harvested;

    public EvolvingToolMultiBreakEvent(Player player,
                                       ItemStack tool,
                                       List<Block> blocks,
                                       Map<Material, Integer> harvested) {
        this.player = player;
        this.tool = tool;
        this.blocks = blocks;
        this.harvested = harvested;
    }

    public Player getPlayer() {
        return player;
    }

    public ItemStack getTool() {
        return tool;
    }

    public List<Block> getBlocks() {
        return blocks;
    }

    public Map<Material, Integer> getHarvested() {
        return harvested;
    }

    @Override
    public HandlerList getHandlers() {
        return handlers;
    }

    public static HandlerList getHandlerList() {
        return handlers;
    }
}