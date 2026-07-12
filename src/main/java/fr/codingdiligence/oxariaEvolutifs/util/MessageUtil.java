package fr.codingdiligence.oxariaEvolutifs.util;

import fr.codingdiligence.oxariaEvolutifs.OxariaEvolutifs;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class MessageUtil {

    private static final LegacyComponentSerializer SERIALIZER = LegacyComponentSerializer.legacyAmpersand();

    private MessageUtil() {
    }

    public static String message(OxariaEvolutifs plugin, String path) {
        String prefix = plugin.getConfig().getString("messages.prefix", "");
        String msg = plugin.getConfig().getString("messages." + path, "");
        return msg.replace("{prefix}", prefix);
    }

    public static void send(CommandSender sender, String message) {
        if (message == null || message.isBlank()) {
            return;
        }

        sender.sendMessage(component(message));
    }

    public static void send(Player player, String message) {
        if (message == null || message.isBlank()) {
            return;
        }

        player.sendMessage(component(message));
    }

    public static void sendActionBar(Player player, String message) {
        if (player == null || message == null || message.isBlank()) {
            return;
        }

        player.sendActionBar(component(message));
    }

    public static Component component(String text) {
        return SERIALIZER.deserialize(text == null ? "" : text)
                .decoration(TextDecoration.ITALIC, false);
    }

    public static String color(String text) {
        return org.bukkit.ChatColor.translateAlternateColorCodes('&', text == null ? "" : text);
    }
}