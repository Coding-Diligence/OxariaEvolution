package fr.codingdiligence.oxariaEvolutifs.gui;

import fr.codingdiligence.oxariaEvolutifs.util.MessageUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;
import java.util.UUID;

public final class AutoSellToggleGui implements InventoryHolder {

    public static final String HOLDER_TITLE = "Auto-sell";
    public static final int INVENTORY_SIZE = 27;
    public static final int SLOT_PREVIEW = 13;
    public static final int SLOT_AUTO_SELL = 11;
    public static final int SLOT_SILK_TOUCH = 15;
    public static final int SLOT_FIRE_ASPECT = 17;

    private final UUID playerId;
    private final ItemStack previewItem;
    private final boolean autoSellEnabled;
    private final boolean silkTouchVisible;
    private final boolean silkTouchEnabled;
    private final boolean fireAspectVisible;
    private final boolean fireAspectEnabled;
    private final Inventory inventory;

    public AutoSellToggleGui(Player player,
                             ItemStack previewItem,
                             boolean autoSellEnabled,
                             boolean silkTouchVisible,
                             boolean silkTouchEnabled,
                             boolean fireAspectVisible,
                             boolean fireAspectEnabled) {
        this.playerId = player.getUniqueId();
        this.previewItem = previewItem == null ? null : previewItem.clone();
        this.autoSellEnabled = autoSellEnabled;
        this.silkTouchVisible = silkTouchVisible;
        this.silkTouchEnabled = silkTouchEnabled;
        this.fireAspectVisible = fireAspectVisible;
        this.fireAspectEnabled = fireAspectEnabled;
        this.inventory = Bukkit.createInventory(this, INVENTORY_SIZE, MessageUtil.component(HOLDER_TITLE));
        populate();
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public ItemStack getPreviewItem() {
        return previewItem == null ? null : previewItem.clone();
    }

    public int getAutoSellSlot() {
        return SLOT_AUTO_SELL;
    }

    public boolean hasSilkTouchToggle() {
        return silkTouchVisible;
    }

    public int getSilkTouchSlot() {
        return SLOT_SILK_TOUCH;
    }

    public boolean hasFireAspectToggle() {
        return fireAspectVisible;
    }

    public int getFireAspectSlot() {
        return SLOT_FIRE_ASPECT;
    }

    public void open(Player player) {
        player.openInventory(inventory);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    private void populate() {
        if (previewItem == null) {
            return;
        }

        ItemStack preview = previewItem.clone();
        preview.setAmount(1);

        inventory.setItem(SLOT_PREVIEW, preview);
        inventory.setItem(
                SLOT_AUTO_SELL,
                createToggleItem(
                        autoSellEnabled ? Material.LIME_DYE : Material.GRAY_DYE,
                        "&eAuto-sell",
                        autoSellEnabled
                                ? List.of("&7Statut: &aActivé", "&eClique pour désactiver.")
                                : List.of("&7Statut: &cDésactivé", "&eClique pour activer.")
                )
        );

        if (silkTouchVisible) {
            inventory.setItem(
                    SLOT_SILK_TOUCH,
                    createToggleItem(
                            silkTouchEnabled ? Material.ENCHANTED_BOOK : Material.BOOK,
                            "&bSilk Touch",
                            silkTouchEnabled
                                    ? List.of("&7Statut: &aActivé", "&eClique pour désactiver.")
                                    : List.of("&7Statut: &cDésactivé", "&eClique pour activer.")
                    )
            );
        }

                if (fireAspectVisible) {
                    inventory.setItem(
                        SLOT_FIRE_ASPECT,
                        createToggleItem(
                            fireAspectEnabled ? Material.BLAZE_POWDER : Material.GUNPOWDER,
                            "&6Fire Aspect",
                            fireAspectEnabled
                                ? List.of("&7Statut: &aActivé", "&eClique pour désactiver.")
                                : List.of("&7Statut: &cDésactivé", "&eClique pour activer.")
                        )
                    );
                }
    }

    private ItemStack createToggleItem(Material material, String name, List<String> loreLines) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.displayName(MessageUtil.component(name));
            meta.lore(loreLines.stream().map(MessageUtil::component).toList());
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }

        return item;
    }
}
