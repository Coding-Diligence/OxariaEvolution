package fr.codingdiligence.oxariaEvolutifs.commands;

import fr.codingdiligence.oxariaEvolutifs.OxariaEvolutifs;
import fr.codingdiligence.oxariaEvolutifs.manager.EvolvingItemManager;
import fr.codingdiligence.oxariaEvolutifs.util.MessageUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class OxariaEvolutifsCommand implements CommandExecutor, TabCompleter {

    private final OxariaEvolutifs plugin;

    public OxariaEvolutifsCommand(OxariaEvolutifs plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        if (args[0].equalsIgnoreCase("reload")) {
            return handleReload(sender);
        }

        if (args[0].equalsIgnoreCase("give")) {
            return handleGive(sender, args);
        }

        if (isAddXpSubcommand(args[0])) {
            return handleAddXp(sender, args);
        }

        if (args[0].equalsIgnoreCase("enable") || args[0].equalsIgnoreCase("disable")) {
            return handleItemToggle(sender, args, args[0].equalsIgnoreCase("enable"));
        }

        MessageUtil.send(sender, configurableMessage("unknown-command", "{prefix}&cCommande inconnue."));
        return true;
    }

    private boolean handleReload(CommandSender sender) {
        String permission = plugin.getConfig().getString(
                "settings.permissions.reload",
                "oxariaevolutifs.reload"
        );

        if (!sender.hasPermission(permission)) {
            MessageUtil.send(sender, MessageUtil.message(plugin, "no-permission"));
            return true;
        }

        plugin.reloadPlugin();
        plugin.getItemManager().refreshOnlineItems();
        MessageUtil.send(sender, MessageUtil.message(plugin, "reload"));
        return true;
    }

    private boolean handleGive(CommandSender sender, String[] args) {
        String permission = plugin.getConfig().getString(
                "settings.permissions.give",
                "oxariaevolutifs.give"
        );

        if (!sender.hasPermission(permission)) {
            MessageUtil.send(sender, MessageUtil.message(plugin, "no-permission"));
            return true;
        }

        if (args.length < 3) {
            MessageUtil.send(sender, "&cUtilisation: /oei give <joueur> <item> [niveau]");
            return true;
        }

        Player target = Bukkit.getPlayerExact(args[1]);

        if (target == null) {
            MessageUtil.send(sender, MessageUtil.message(plugin, "player-not-found"));
            return true;
        }

        String itemId = args[2];

        if (!plugin.getItemManager().exists(itemId)) {
            MessageUtil.send(sender, MessageUtil.message(plugin, "item-not-found"));
            return true;
        }

        int level = 1;

        if (args.length >= 4) {
            try {
                level = Integer.parseInt(args[3]);
            } catch (NumberFormatException exception) {
                MessageUtil.send(sender, MessageUtil.message(plugin, "invalid-level"));
                return true;
            }
        }

        ItemStack item = plugin.getItemManager().buildItem(itemId, level);

        if (item == null) {
            MessageUtil.send(sender, MessageUtil.message(plugin, "item-not-found"));
            return true;
        }

        target.getInventory().addItem(item);

        MessageUtil.send(sender, MessageUtil.message(plugin, "give")
                .replace("{item}", itemId)
                .replace("{level}", String.valueOf(level))
                .replace("{player}", target.getName()));

        MessageUtil.send(target, MessageUtil.message(plugin, "received")
                .replace("{item}", itemId)
                .replace("{level}", String.valueOf(level)));

        return true;
    }

    private boolean handleItemToggle(CommandSender sender, String[] args, boolean enabled) {
        String permission = plugin.getConfig().getString(
                "settings.permissions.toggle-item",
                "oxariaevolutifs.toggle"
        );

        if (!sender.hasPermission(permission)) {
            MessageUtil.send(sender, MessageUtil.message(plugin, "no-permission"));
            return true;
        }

        if (args.length < 2) {
            MessageUtil.send(sender, configurableMessage(
                    "item-toggle-usage",
                    "{prefix}&cUtilisation : /oei <enable|disable> <item>"
            ));
            return true;
        }

        String itemId = args[1];
        EvolvingItemManager itemManager = plugin.getItemManager();

        if (!itemManager.exists(itemId)) {
            MessageUtil.send(sender, MessageUtil.message(plugin, "item-not-found"));
            return true;
        }

        boolean current = itemManager.isItemEnabled(itemId);

        if (current == enabled) {
            String key = enabled ? "item-already-enabled" : "item-already-disabled";
            String fallback = enabled
                    ? "{prefix}&eL'item &f{item} &eest déjà activé."
                    : "{prefix}&eL'item &f{item} &eest déjà désactivé.";

            MessageUtil.send(sender, configurableMessage(key, fallback)
                    .replace("{item}", itemId));
            return true;
        }

        plugin.getConfig().set("items." + itemId + ".enabled", enabled);
        plugin.saveConfig();
        itemManager.reload();
        int refreshed = itemManager.refreshOnlineItems();

        String key = enabled ? "item-enabled" : "item-disabled";
        String fallback = enabled
                ? "{prefix}&aL'item évolutif &f{item} &aest maintenant activé."
                : "{prefix}&cL'item évolutif &f{item} &cest maintenant désactivé. &7Il reste giveable, mais ses pouvoirs et son XP évolutive ne fonctionnent plus.";

        MessageUtil.send(sender, configurableMessage(key, fallback)
                .replace("{item}", itemId)
                .replace("{refreshed}", String.valueOf(refreshed)));
        return true;
    }

    private boolean handleAddXp(CommandSender sender, String[] args) {
        String permission = plugin.getConfig().getString(
                "settings.permissions.add-xp",
                "oxariaevolutifs.addxp"
        );

        if (!sender.hasPermission(permission)) {
            MessageUtil.send(sender, configurableMessage(
                    "no-permission",
                    "{prefix}&cTu n'as pas la permission."
            ));
            return true;
        }

        if (args.length < 3) {
            MessageUtil.send(sender, configurableMessage(
                    "add-xp-usage",
                    "{prefix}&cUtilisation : /oei addxp <joueur> <montant>"
            ));
            return true;
        }

        Player target = Bukkit.getPlayerExact(args[1]);

        if (target == null) {
            MessageUtil.send(sender, configurableMessage(
                    "player-not-found",
                    "{prefix}&cJoueur introuvable."
            ));
            return true;
        }

        long parsedAmount;

        try {
            parsedAmount = Long.parseLong(args[2]);
        } catch (NumberFormatException exception) {
            MessageUtil.send(sender, configurableMessage(
                    "invalid-xp",
                    "{prefix}&cLe montant d'XP doit être un nombre entier positif."
            ));
            return true;
        }

        if (parsedAmount <= 0 || parsedAmount > Integer.MAX_VALUE) {
            MessageUtil.send(sender, configurableMessage(
                    "invalid-xp",
                    "{prefix}&cLe montant d'XP doit être un nombre entier positif."
            ));
            return true;
        }

        EvolvingItemManager itemManager = plugin.getItemManager();
        ItemStack item = target.getInventory().getItemInMainHand();

        if (!itemManager.hasEvolvingData(item)) {
            MessageUtil.send(sender, configurableMessage(
                    "must-hold-evolving-item",
                    "{prefix}&cLe joueur doit tenir un item évolutif dans sa main principale."
            ).replace("{player}", target.getName()));
            return true;
        }

        String itemId = itemManager.getItemId(item);
        int oldXp = itemManager.getXp(item);
        int oldLevel = itemManager.getLevel(item);
        long maxAddable = Integer.MAX_VALUE - (long) oldXp;

        if (parsedAmount > maxAddable) {
            MessageUtil.send(sender, configurableMessage(
                    "xp-too-large",
                    "{prefix}&cCe montant est trop élevé pour cet item."
            ));
            return true;
        }

        int amount = (int) parsedAmount;

        // Player null : montant administratif exact, sans bonus de pet et sans XP de pet.
        itemManager.addXp(null, item, amount, 0);
        target.getInventory().setItemInMainHand(item);
        target.updateInventory();

        int newXp = itemManager.getXp(item);
        int newLevel = itemManager.getLevel(item);

        if (newXp == oldXp) {
            MessageUtil.send(sender, configurableMessage(
                    "item-xp-disabled",
                    "{prefix}&cLe gain d'XP est désactivé pour cet item dans la configuration."
            ));
            return true;
        }

        String senderMessage = configurableMessage(
                "add-xp-success",
                "{prefix}&aTu as ajouté &f{amount} XP &aà l'item &f{item} &ade &f{player}&a. &7Niveau {old_level} → {level}, XP : {xp}."
        );

        MessageUtil.send(sender, replaceXpPlaceholders(
                senderMessage,
                target,
                itemId,
                amount,
                oldLevel,
                newLevel,
                newXp
        ));

        String targetMessage = configurableMessage(
                "add-xp-received",
                "{prefix}&aTon item &f{item} &aa reçu &f{amount} XP&a. &7Niveau {old_level} → {level}, XP : {xp}."
        );

        MessageUtil.send(target, replaceXpPlaceholders(
                targetMessage,
                target,
                itemId,
                amount,
                oldLevel,
                newLevel,
                newXp
        ));

        return true;
    }

    private String replaceXpPlaceholders(
            String message,
            Player target,
            String itemId,
            int amount,
            int oldLevel,
            int newLevel,
            int newXp
    ) {
        return message
                .replace("{player}", target.getName())
                .replace("{item}", itemId == null ? "inconnu" : itemId)
                .replace("{amount}", String.valueOf(amount))
                .replace("{old_level}", String.valueOf(oldLevel))
                .replace("{level}", String.valueOf(newLevel))
                .replace("{xp}", String.valueOf(newXp));
    }

    private String configurableMessage(String path, String fallback) {
        String prefix = plugin.getConfig().getString("messages.prefix", "");
        String message = plugin.getConfig().getString("messages." + path, fallback);
        return message.replace("{prefix}", prefix);
    }

    private boolean isAddXpSubcommand(String value) {
        return value.equalsIgnoreCase("addxp")
                || value.equalsIgnoreCase("givexp")
                || value.equalsIgnoreCase("xp");
    }

    private void sendHelp(CommandSender sender) {
        MessageUtil.send(sender, "&e/oei reload");
        MessageUtil.send(sender, "&e/oei give <joueur> <item> [niveau]");
        MessageUtil.send(sender, "&e/oei addxp <joueur> <montant>");
        MessageUtil.send(sender, "&e/oei enable <item>");
        MessageUtil.send(sender, "&e/oei disable <item>");
    }

    @Override
    public List<String> onTabComplete(
            CommandSender sender,
            Command command,
            String alias,
            String[] args
    ) {
        List<String> completions = new ArrayList<>();

        if (args.length == 1) {
            addIfStartsWith(completions, "reload", args[0]);
            addIfStartsWith(completions, "give", args[0]);
            addIfStartsWith(completions, "addxp", args[0]);
            addIfStartsWith(completions, "enable", args[0]);
            addIfStartsWith(completions, "disable", args[0]);
            return completions;
        }

        if (args.length == 2 && (args[0].equalsIgnoreCase("give") || isAddXpSubcommand(args[0]))) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                addIfStartsWith(completions, player.getName(), args[1]);
            }

            return completions;
        }

        if (args.length == 2 && (args[0].equalsIgnoreCase("enable") || args[0].equalsIgnoreCase("disable"))) {
            for (String id : plugin.getItemManager().getItemIds()) {
                addIfStartsWith(completions, id, args[1]);
            }

            return completions;
        }

        if (args.length == 3 && args[0].equalsIgnoreCase("give")) {
            for (String id : plugin.getItemManager().getItemIds()) {
                addIfStartsWith(completions, id, args[2]);
            }

            return completions;
        }

        if (args.length == 3 && isAddXpSubcommand(args[0])) {
            addIfStartsWith(completions, "100", args[2]);
            addIfStartsWith(completions, "1000", args[2]);
            addIfStartsWith(completions, "10000", args[2]);
            return completions;
        }

        if (args.length == 4 && args[0].equalsIgnoreCase("give")) {
            addIfStartsWith(completions, "1", args[3]);
            addIfStartsWith(completions, "2", args[3]);
            addIfStartsWith(completions, "3", args[3]);
            addIfStartsWith(completions, "4", args[3]);
            addIfStartsWith(completions, "5", args[3]);
        }

        return completions;
    }

    private void addIfStartsWith(List<String> list, String value, String current) {
        if (value.toLowerCase(Locale.ROOT).startsWith(current.toLowerCase(Locale.ROOT))) {
            list.add(value);
        }
    }
}
