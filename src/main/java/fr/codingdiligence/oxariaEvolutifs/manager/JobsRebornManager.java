package fr.codingdiligence.oxariaEvolutifs.manager;

import com.gamingmesh.jobs.Jobs;
import com.gamingmesh.jobs.container.ActionType;
import com.gamingmesh.jobs.container.Boost;
import com.gamingmesh.jobs.container.CurrencyType;
import com.gamingmesh.jobs.container.Job;
import com.gamingmesh.jobs.container.JobInfo;
import com.gamingmesh.jobs.container.JobProgression;
import com.gamingmesh.jobs.container.JobsPlayer;
import fr.codingdiligence.oxariaEvolutifs.OxariaEvolutifs;
import fr.codingdiligence.oxariaEvolutifs.util.MessageUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pont léger vers Jobs Reborn pour les blocs cassés manuellement par les
 * pouvoirs des outils. Les récompenses sont calculées par lot afin d'éviter
 * une recherche Jobs, un dépôt Vault, une sauvegarde et une tâche actionbar
 * pour chaque bloc d'un 3x3.
 */
public class JobsRebornManager {

    private final OxariaEvolutifs plugin;

    private final Map<UUID, PendingJobsReward> pendingActionBars = new HashMap<>();
    private final Map<JobInfoCacheKey, JobInfo> jobInfoCache = new HashMap<>();
    private final Set<JobInfoCacheKey> missingJobInfoCache = new LinkedHashSet<>();

    private BukkitTask actionBarFlushTask;

    private boolean enabled;
    private boolean giveMoney;
    private boolean giveExperience;
    private boolean givePoints;
    private boolean respectLimits;
    private boolean debug;
    private boolean actionBarEnabled;

    private int actionBarDelayTicks;
    private int moneyDecimals;
    private int experienceDecimals;
    private int pointsDecimals;

    private String actionBarMessage;
    private String noVaultMoneyCommand;

    public JobsRebornManager(OxariaEvolutifs plugin) {
        this.plugin = plugin;
    }

    public void reload() {
        flushActionBars();
        cancelTasks();
        pendingActionBars.clear();
        jobInfoCache.clear();
        missingJobInfoCache.clear();

        enabled = getBoolean("enabled", true);
        giveMoney = getBoolean("give-money", true);
        giveExperience = getBoolean("give-experience", true);
        givePoints = getBoolean("give-points", true);
        respectLimits = getBoolean("respect-limits", true);
        debug = getBoolean("debug", false);

        actionBarEnabled = getBoolean("actionbar.enabled", true);
        actionBarDelayTicks = Math.max(1, getInt("actionbar.delay-ticks", 5));
        actionBarMessage = getString(
                "actionbar.message",
                "&aVous recevez: &e{money} $ &7{experience} XP &6{points} points"
        );
        moneyDecimals = Math.max(0, getInt("actionbar.money-decimals", 2));
        experienceDecimals = Math.max(0, getInt("actionbar.experience-decimals", 2));
        pointsDecimals = Math.max(0, getInt("actionbar.points-decimals", 0));

        noVaultMoneyCommand = getString("no-vault-money-command", "eco give {player} {money}");

        if (!enabled) {
            plugin.getLogger().info("Intégration Jobs Reborn désactivée.");
            return;
        }

        if (Bukkit.getPluginManager().getPlugin("Jobs") == null) {
            enabled = false;
            plugin.getLogger().warning("Jobs Reborn introuvable. L'intégration Jobs est désactivée.");
            return;
        }

        if (actionBarEnabled) {
            actionBarFlushTask = Bukkit.getScheduler().runTaskTimer(
                    plugin,
                    this::flushReadyActionBars,
                    actionBarDelayTicks,
                    actionBarDelayTicks
            );
        }

        plugin.getLogger().info("Intégration Jobs Reborn optimisée activée.");
    }

    public void shutdown() {
        flushActionBars();
        cancelTasks();
        pendingActionBars.clear();
        jobInfoCache.clear();
        missingJobInfoCache.clear();
    }

    public JobsRewardResult grantBreakRewards(Player player, Material material) {
        if (material == null) {
            return JobsRewardResult.empty();
        }

        Map<Material, Integer> oneBlock = new EnumMap<>(Material.class);
        oneBlock.put(material, 1);
        return grantBreakRewards(player, oneBlock);
    }

    public JobsRewardResult estimateBreakRewards(Player player, Material material) {
        if (material == null) {
            return JobsRewardResult.empty();
        }

        Map<Material, Integer> oneBlock = new EnumMap<>(Material.class);
        oneBlock.put(material, 1);
        return estimateBreakRewards(player, oneBlock);
    }

    public JobsRewardResult estimateBreakRewards(Player player, Map<Material, Integer> brokenBlocks) {
        return calculateBreakRewards(player, brokenBlocks, false);
    }

    /**
     * Accorde en une fois les récompenses Jobs correspondant à plusieurs blocs.
     */
    public JobsRewardResult grantBreakRewards(Player player, Map<Material, Integer> brokenBlocks) {
        return calculateBreakRewards(player, brokenBlocks, true);
    }

    private JobsRewardResult calculateBreakRewards(Player player,
                                                   Map<Material, Integer> brokenBlocks,
                                                   boolean applyPayout) {
        if (!enabled || player == null || brokenBlocks == null || brokenBlocks.isEmpty()) {
            return JobsRewardResult.empty();
        }

        JobsPlayer jobsPlayer = Jobs.getPlayerManager().getJobsPlayer(player);

        if (jobsPlayer == null) {
            return JobsRewardResult.empty();
        }

        List<JobProgression> progressions = jobsPlayer.getJobProgression();

        if (progressions == null || progressions.isEmpty()) {
            return JobsRewardResult.empty();
        }

        int numJobs = progressions.size();
        int maxJobs = Jobs.getPlayerManager().getMaxJobs(jobsPlayer);

        double totalMoney = 0.0;
        double totalExperience = 0.0;
        double totalPoints = 0.0;
        boolean foundAnyMatch = false;

        Map<Job, Double> experienceByJob = new HashMap<>();

        for (JobProgression progression : progressions) {
            if (progression == null || progression.getJob() == null) {
                continue;
            }

            Job job = progression.getJob();
            int level = progression.getLevel();

            double jobMoney = 0.0;
            double jobExperience = 0.0;
            double jobPoints = 0.0;

            for (Map.Entry<Material, Integer> entry : brokenBlocks.entrySet()) {
                Material material = entry.getKey();
                int amount = Math.max(0, entry.getValue() == null ? 0 : entry.getValue());

                if (material == null || amount <= 0) {
                    continue;
                }

                JobInfo info = findBreakInfo(job, material, level);

                if (info == null) {
                    continue;
                }

                foundAnyMatch = true;
                jobMoney += info.getIncome(level, numJobs, maxJobs) * amount;
                jobExperience += info.getExperience(level, numJobs, maxJobs) * amount;
                jobPoints += info.getPoints(level, numJobs, maxJobs) * amount;
            }

            if (jobMoney <= 0.0 && jobExperience <= 0.0 && jobPoints <= 0.0) {
                continue;
            }

            Boost boost = Jobs.getPlayerManager().getFinalBonus(jobsPlayer, job, null, null);

            if (boost != null) {
                jobMoney = boost.getFinalAmount(CurrencyType.MONEY, jobMoney);
                jobExperience = boost.getFinalAmount(CurrencyType.EXP, jobExperience);
                jobPoints = boost.getFinalAmount(CurrencyType.POINTS, jobPoints);
            }

            if (respectLimits) {
                if (jobMoney > 0.0 && !jobsPlayer.isUnderLimit(CurrencyType.MONEY, jobMoney)) {
                    jobMoney = 0.0;
                }

                if (jobExperience > 0.0 && !jobsPlayer.isUnderLimit(CurrencyType.EXP, jobExperience)) {
                    jobExperience = 0.0;
                }

                if (jobPoints > 0.0 && !jobsPlayer.isUnderLimit(CurrencyType.POINTS, jobPoints)) {
                    jobPoints = 0.0;
                }
            }

            if (giveMoney && jobMoney > 0.0) {
                totalMoney += jobMoney;
            }

            if (giveExperience && jobExperience > 0.0) {
                experienceByJob.merge(job, jobExperience, Double::sum);
                totalExperience += jobExperience;
            }

            if (givePoints && jobPoints > 0.0) {
                totalPoints += jobPoints;
            }

            if (debug) {
                plugin.getLogger().info(
                        "[Jobs] joueur=" + player.getName()
                                + " métier=" + job.getName()
                                + " blocs=" + countBlocks(brokenBlocks)
                                + " money=" + jobMoney
                                + " xp=" + jobExperience
                                + " points=" + jobPoints
                );
            }
        }

        if (applyPayout && giveMoney && totalMoney > 0.0) {
            giveMoney(player, totalMoney);
        }

        if (applyPayout && giveExperience) {
            for (Map.Entry<Job, Double> entry : experienceByJob.entrySet()) {
                if (entry.getValue() > 0.0) {
                    Jobs.getPlayerManager().addExperience(jobsPlayer, entry.getKey(), entry.getValue());
                }
            }
        }

        if (applyPayout && givePoints && totalPoints > 0.0) {
            jobsPlayer.addPoints(totalPoints);
            jobsPlayer.saveAsync();
        }

        if (applyPayout && (totalMoney > 0.0 || totalExperience > 0.0 || totalPoints > 0.0)) {
            addPendingActionBar(
                    player,
                    totalMoney,
                    totalExperience,
                    totalPoints,
                    countBlocks(brokenBlocks)
            );
        } else if (!foundAnyMatch && debug) {
            plugin.getLogger().info(
                    "[Jobs] Aucune récompense BREAK trouvée pour "
                            + brokenBlocks
                            + " (joueur=" + player.getName() + ")"
            );
        }

        return new JobsRewardResult(totalMoney, totalExperience, totalPoints);
    }

    public int getJobLevel(Player player, String jobName) {
        if (!enabled || player == null || jobName == null || jobName.isBlank()) {
            return 0;
        }

        JobsPlayer jobsPlayer = Jobs.getPlayerManager().getJobsPlayer(player);

        if (jobsPlayer == null) {
            return 0;
        }

        List<JobProgression> progressions = jobsPlayer.getJobProgression();

        if (progressions == null || progressions.isEmpty()) {
            return 0;
        }

        String wanted = normalize(jobName);

        for (JobProgression progression : progressions) {
            if (progression == null || progression.getJob() == null) {
                continue;
            }

            String currentName = progression.getJob().getName();
            String currentNormalized = normalize(currentName);

            if (currentNormalized.equals(wanted)
                    || currentNormalized.contains(wanted)
                    || wanted.contains(currentNormalized)
                    || (wanted.contains("mine") && currentNormalized.contains("mine"))
                    || areJobNamesEquivalent(wanted, currentNormalized)) {
                return Math.max(0, progression.getLevel());
            }
        }

        return 0;
    }

    private int countBlocks(Map<Material, Integer> brokenBlocks) {
        int total = 0;

        for (Integer amount : brokenBlocks.values()) {
            if (amount != null && amount > 0) {
                total += amount;
            }
        }

        return total;
    }

    private JobInfo findBreakInfo(Job job, Material material, int level) {
        if (job == null || material == null) {
            return null;
        }

        JobInfoCacheKey key = new JobInfoCacheKey(job.getName(), material, level);

        if (jobInfoCache.containsKey(key)) {
            return jobInfoCache.get(key);
        }

        if (missingJobInfoCache.contains(key)) {
            return null;
        }

        List<JobInfo> infos = job.getJobInfo(ActionType.BREAK);

        if (infos == null || infos.isEmpty()) {
            missingJobInfoCache.add(key);
            return null;
        }

        Set<String> wantedNames = getWantedJobsNames(material);
        Set<String> normalizedWantedNames = new LinkedHashSet<>();

        for (String wantedName : wantedNames) {
            normalizedWantedNames.add(normalize(wantedName));
        }

        for (JobInfo info : infos) {
            if (info == null || !info.isInLevelRange(level)) {
                continue;
            }

            if (normalizedWantedNames.contains(normalize(info.getName()))) {
                jobInfoCache.put(key, info);
                return info;
            }
        }

        missingJobInfoCache.add(key);
        return null;
    }

    private Set<String> getWantedJobsNames(Material material) {
        Set<String> names = new LinkedHashSet<>();
        names.add(material.name());

        switch (material) {
            case WHEAT -> {
                names.add("wheat");
                names.add("wheat-7");
                names.add("wheat_7");
                names.add("wheat:7");
                names.add("crops");
                names.add("crops-7");
                names.add("crops_7");
                names.add("crops:7");
            }
            case CARROTS -> {
                names.add("carrot");
                names.add("carrots");
                names.add("carrot-7");
                names.add("carrots-7");
                names.add("carrot_7");
                names.add("carrots_7");
                names.add("carrot:7");
                names.add("carrots:7");
            }
            case POTATOES -> {
                names.add("potato");
                names.add("potatoes");
                names.add("potato-7");
                names.add("potatoes-7");
                names.add("potato_7");
                names.add("potatoes_7");
                names.add("potato:7");
                names.add("potatoes:7");
            }
            case BEETROOTS -> {
                names.add("beetroot");
                names.add("beetroots");
                names.add("beetroot-3");
                names.add("beetroots-3");
                names.add("beetroot_3");
                names.add("beetroots_3");
                names.add("beetroot:3");
                names.add("beetroots:3");
            }
            case NETHER_WART -> {
                names.add("nether_wart");
                names.add("nether_warts");
                names.add("nether-wart");
                names.add("nether-warts");
                names.add("nether_wart-3");
                names.add("nether_warts-3");
                names.add("nether_wart:3");
                names.add("nether_warts:3");
            }
            case COCOA -> {
                names.add("cocoa");
                names.add("cocoa-2");
                names.add("cocoa_2");
                names.add("cocoa:2");
                names.add("cocoa_beans");
            }
            default -> {
            }
        }

        return names;
    }

    private boolean areJobNamesEquivalent(String wanted, String current) {
        if (wanted == null || current == null || wanted.isBlank() || current.isBlank()) {
            return false;
        }

        return (isFarmingJobName(wanted) && isFarmingJobName(current))
                || (isHunterJobName(wanted) && isHunterJobName(current))
            || (isMiningJobName(wanted) && isMiningJobName(current))
            || (isWoodcuttingJobName(wanted) && isWoodcuttingJobName(current));
    }

    private boolean isFarmingJobName(String value) {
        return containsAny(value, "farm", "farmer", "fermier", "agri", "cult", "crop", "recolte", "récolte");
    }

    private boolean isHunterJobName(String value) {
        return containsAny(value, "hunt", "hunter", "chasseur", "chasse", "slayer");
    }

    private boolean isMiningJobName(String value) {
        return containsAny(value, "mine", "miner", "mineur");
    }

    private boolean isWoodcuttingJobName(String value) {
        return containsAny(
                value,
                "bucheron",
                "bûcheron",
                "wood",
                "woodcut",
                "woodcutter",
                "lumber",
                "lumberjack",
                "forest"
        );
    }

    private boolean containsAny(String value, String... needles) {
        if (value == null || value.isBlank() || needles == null || needles.length == 0) {
            return false;
        }

        for (String needle : needles) {
            if (needle != null && !needle.isBlank() && value.contains(needle)) {
                return true;
            }
        }

        return false;
    }

    private String normalize(String text) {
        if (text == null) {
            return "";
        }

        String normalized = text
                .toLowerCase(Locale.ROOT)
                .replace("minecraft:", "")
                .trim()
                .replace('-', '_')
                .replace(':', '_')
                .replace(' ', '_');

        while (normalized.contains("__")) {
            normalized = normalized.replace("__", "_");
        }

        if (normalized.startsWith("_")) {
            normalized = normalized.substring(1);
        }

        if (normalized.endsWith("_")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }

        return normalized;
    }

    private void giveMoney(Player player, double money) {
        if (plugin.getEconomy() != null) {
            plugin.getEconomy().depositPlayer(player, money);
            return;
        }

        if (noVaultMoneyCommand == null || noVaultMoneyCommand.isBlank()) {
            return;
        }

        String command = noVaultMoneyCommand
                .replace("{player}", player.getName())
                .replace("{uuid}", player.getUniqueId().toString())
                .replace("{money}", formatCommandNumber(money));

        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
    }

    private void addPendingActionBar(Player player,
                                     double money,
                                     double experience,
                                     double points,
                                     int blocks) {
        if (!actionBarEnabled || player == null) {
            return;
        }

        PendingJobsReward pending = pendingActionBars.computeIfAbsent(
                player.getUniqueId(),
                ignored -> new PendingJobsReward()
        );

        pending.money += money;
        pending.experience += experience;
        pending.points += points;
        pending.blocks += Math.max(0, blocks);
        pending.lastUpdateNanos = System.nanoTime();
    }

    /**
     * N'affiche que les récompenses qui n'ont pas été complétées depuis le
     * délai configuré. Ainsi, une action étalée sur plusieurs ticks (comme un
     * arbre) reste dans le même total au lieu d'afficher seulement une partie.
     */
    private void flushReadyActionBars() {
        if (pendingActionBars.isEmpty()) {
            return;
        }

        long now = System.nanoTime();
        long quietDelayNanos = actionBarDelayTicks * 50_000_000L;
        List<UUID> ready = new ArrayList<>();

        for (Map.Entry<UUID, PendingJobsReward> entry : pendingActionBars.entrySet()) {
            PendingJobsReward reward = entry.getValue();

            if (reward != null && now - reward.lastUpdateNanos >= quietDelayNanos) {
                ready.add(entry.getKey());
            }
        }

        for (UUID uuid : ready) {
            flushActionBar(uuid);
        }
    }

    private void flushActionBar(UUID uuid) {
        PendingJobsReward reward = pendingActionBars.remove(uuid);

        if (reward == null) {
            return;
        }

        Player player = Bukkit.getPlayer(uuid);

        if (player == null || !player.isOnline()) {
            return;
        }

        if (reward.money <= 0.0 && reward.experience <= 0.0 && reward.points <= 0.0) {
            return;
        }

        MessageUtil.sendActionBar(player, buildActionBarMessage(reward));
    }

    private void flushActionBars() {
        if (pendingActionBars.isEmpty()) {
            return;
        }

        for (UUID uuid : new ArrayList<>(pendingActionBars.keySet())) {
            flushActionBar(uuid);
        }
    }

    private String buildActionBarMessage(PendingJobsReward reward) {
        return actionBarMessage
                .replace("{money}", format(reward.money, moneyDecimals))
                .replace("{experience}", format(reward.experience, experienceDecimals))
                .replace("{points}", format(reward.points, pointsDecimals))
                .replace("{blocks}", String.valueOf(reward.blocks));
    }

    private void cancelTasks() {
        if (actionBarFlushTask != null) {
            actionBarFlushTask.cancel();
            actionBarFlushTask = null;
        }
    }

    private String getBasePath() {
        if (plugin.getConfig().isConfigurationSection("settings.jobs-reborn")) {
            return "settings.jobs-reborn";
        }

        if (plugin.getConfig().isConfigurationSection("jobs-reborn")) {
            return "jobs-reborn";
        }

        return "settings.jobs-reborn";
    }

    private boolean getBoolean(String path, boolean def) {
        return plugin.getConfig().getBoolean(getBasePath() + "." + path, def);
    }

    private int getInt(String path, int def) {
        return plugin.getConfig().getInt(getBasePath() + "." + path, def);
    }

    private String getString(String path, String def) {
        return plugin.getConfig().getString(getBasePath() + "." + path, def);
    }

    private String format(double value, int decimals) {
        if (decimals <= 0) {
            return String.valueOf(Math.round(value));
        }

        return String.format(Locale.US, "%." + decimals + "f", value);
    }

    private String formatCommandNumber(double value) {
        return String.format(Locale.US, "%.2f", value);
    }

    private record JobInfoCacheKey(String jobName, Material material, int level) {
    }

    private static class PendingJobsReward {
        private double money;
        private double experience;
        private double points;
        private int blocks;
        private long lastUpdateNanos;
    }

    public static class JobsRewardResult {
        private final double money;
        private final double experience;
        private final double points;

        public JobsRewardResult(double money, double experience, double points) {
            this.money = money;
            this.experience = experience;
            this.points = points;
        }

        public static JobsRewardResult empty() {
            return new JobsRewardResult(0.0, 0.0, 0.0);
        }

        public double getMoney() {
            return money;
        }

        public double getExperience() {
            return experience;
        }

        public double getPoints() {
            return points;
        }
    }
}
