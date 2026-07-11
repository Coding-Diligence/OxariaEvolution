package fr.codingdiligence.oxariaEvolutifs.hooks;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.Locale;

public final class OxariaPetsBridge {

    private OxariaPetsBridge() {
    }

    public static boolean givePetXp(Player player, String sourceType, String value, long baseXp) {
        if (player == null) {
            return false;
        }

        if (!Bukkit.getPluginManager().isPluginEnabled("OxariaPets")) {
            return false;
        }

        try {
            Class<?> serviceClass = Class.forName("fr.codingdiligence.oxariapets.api.OxariaPetsService");
            Object provider = Bukkit.getServicesManager().load(serviceClass);

            if (provider == null) {
                return false;
            }

            Method method = provider.getClass().getMethod(
                    "giveExternalPetXp",
                    Player.class,
                    String.class,
                    String.class,
                    long.class
            );

            Object result = method.invoke(provider, player, sourceType, value, baseXp);
            return result instanceof Boolean bool && bool;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static double getPerkBonus(Player player, String perkType, String target) {
        if (player == null) {
            return 0.0;
        }

        if (!Bukkit.getPluginManager().isPluginEnabled("OxariaPets")) {
            return 0.0;
        }

        try {
            Class<?> serviceClass = Class.forName("fr.codingdiligence.oxariapets.api.OxariaPetsService");
            Object provider = Bukkit.getServicesManager().load(serviceClass);

            if (provider == null) {
                return 0.0;
            }

            Method method = provider.getClass().getMethod(
                    "getActivePetPerkBonus",
                    Player.class,
                    String.class,
                    String.class
            );

            Object result = method.invoke(provider, player, perkType, target);
            return result instanceof Number number ? number.doubleValue() : 0.0;
        } catch (Throwable ignored) {
            return 0.0;
        }
    }

    public static int applyEvolutiveToolXpBonus(Player player, String toolType, int baseXp) {
        if (baseXp <= 0) {
            return baseXp;
        }

        String target = normalizeToolType(toolType);
        double bonus = getPerkBonus(player, "EVOLUTIVE_TOOL_XP", target);

        return Math.max(1, (int) Math.round(baseXp * (1.0 + bonus / 100.0)));
    }

    public static void giveEvolutivePetXp(Player player, String toolType, long baseXp) {
        String target = normalizeToolType(toolType);
        String value = "OXARIAEVOLUTIFS_" + target.toUpperCase(Locale.ROOT);

        givePetXp(player, "external", value, baseXp);
    }

    private static String normalizeToolType(String toolType) {
        if (toolType == null) {
            return "unknown";
        }

        String type = toolType.toLowerCase(Locale.ROOT);

        return switch (type) {
            case "pioche", "pickaxe" -> "pickaxe";
            case "hache", "axe" -> "axe";
            case "houe", "hoe" -> "hoe";
            case "epee", "épée", "sword" -> "sword";
            case "arc", "bow" -> "bow";
            case "canne", "canne_a_peche", "canne_a_pêche", "rod", "fishing_rod" -> "rod";
            case "pelle", "shovel" -> "shovel";
            default -> type;
        };
    }
}