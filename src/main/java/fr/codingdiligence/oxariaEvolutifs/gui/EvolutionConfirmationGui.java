package fr.codingdiligence.oxariaEvolutifs.gui;

import fr.codingdiligence.oxariaEvolutifs.OxariaEvolutifs;
import fr.codingdiligence.oxariaEvolutifs.util.MessageUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class EvolutionConfirmationGui implements InventoryHolder {

    public static final String HOLDER_TITLE = "Confirmer l'évolution";
    public static final int INVENTORY_SIZE = 27;
    public static final int SLOT_PREVIEW = 13;
    public static final int SLOT_CONFIRM = 15;
    public static final int SLOT_CANCEL = 11;

    private final UUID playerId;
    private final ItemStack previewItem;
    private final double cost;
    private final Inventory inventory;

    public EvolutionConfirmationGui(Player player, ItemStack previewItem, double cost) {
        this.playerId = player.getUniqueId();
        this.previewItem = previewItem == null ? null : previewItem.clone();
        this.cost = cost;
        this.inventory = Bukkit.createInventory(this, INVENTORY_SIZE, MessageUtil.component(HOLDER_TITLE));
        populate();
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public ItemStack getPreviewItem() {
        return previewItem == null ? null : previewItem.clone();
    }

    public double getCost() {
        return cost;
    }

    public int getConfirmSlot() {
        return SLOT_CONFIRM;
    }

    public int getCancelSlot() {
        return SLOT_CANCEL;
    }

    public int getPreviewSlot() {
        return SLOT_PREVIEW;
    }

    public void open(Player player) {
        player.openInventory(inventory);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    private void populate() {
        if (previewItem != null) {
            ItemStack preview = previewItem.clone();
            preview.setAmount(1);
            inventory.setItem(SLOT_PREVIEW, preview);
        }

        inventory.setItem(SLOT_CONFIRM, createConfirmItem());
        inventory.setItem(SLOT_CANCEL, createCancelItem());
    }

    private ItemStack createConfirmItem() {
        ItemStack item = new ItemStack(Material.GREEN_STAINED_GLASS_PANE);
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.displayName(MessageUtil.component("&aFaire évoluer"));
            List<Component> lore = new ArrayList<>();
            lore.add(MessageUtil.component("&7Coût: &f" + formatCost(cost) + "$"));
            lore.add(MessageUtil.component("&7Clique pour valider l'évolution."));
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }

        return item;
    }

    private ItemStack createCancelItem() {
        ItemStack item = new ItemStack(Material.RED_STAINED_GLASS_PANE);
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.displayName(MessageUtil.component("&cAnnuler"));
            meta.lore(List.of(MessageUtil.component("&7Ferme cet inventaire.")));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }

        return item;
    }

    private String formatCost(double amount) {
        long rounded = Math.round(amount);
        boolean negative = rounded < 0;
        String digits = Long.toString(Math.abs(rounded));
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
}
