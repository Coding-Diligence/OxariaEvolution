package fr.codingdiligence.oxariaEvolutifs;

import fr.codingdiligence.oxariaEvolutifs.commands.OxariaEvolutifsCommand;
import fr.codingdiligence.oxariaEvolutifs.listener.EvolvingItemListener;
import fr.codingdiligence.oxariaEvolutifs.manager.EvolvingItemManager;
import fr.codingdiligence.oxariaEvolutifs.manager.JobsRebornManager;
import fr.codingdiligence.oxariaEvolutifs.manager.SellManager;
import fr.codingdiligence.oxariaEvolutifs.manager.protection.ProtectionManager;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

public final class OxariaEvolutifs extends JavaPlugin {

    private EvolvingItemManager itemManager;
    private SellManager sellManager;
    private JobsRebornManager jobsRebornManager;
    private ProtectionManager protectionManager;
    private Economy economy;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        setupEconomy();

        this.itemManager = new EvolvingItemManager(this);
        this.itemManager.reload();

        this.sellManager = new SellManager(this);

        this.jobsRebornManager = new JobsRebornManager(this);
        this.jobsRebornManager.reload();

        this.protectionManager = new ProtectionManager(this);
        this.protectionManager.reload();

        getServer().getPluginManager().registerEvents(new EvolvingItemListener(this), this);

        OxariaEvolutifsCommand command = new OxariaEvolutifsCommand(this);
        PluginCommand pluginCommand = getCommand("oxariaevolutifs");

        if (pluginCommand != null) {
            pluginCommand.setExecutor(command);
            pluginCommand.setTabCompleter(command);
        }

        getLogger().info("OxariaEvolutifs actif.");
    }

    @Override
    public void onDisable() {
        if (sellManager != null) {
            sellManager.shutdown();
        }

        if (jobsRebornManager != null) {
            jobsRebornManager.shutdown();
        }

        getLogger().info("OxariaEvolutifs désactivé.");
    }

    public void reloadPlugin() {
        reloadConfig();

        itemManager.reload();

        if (sellManager != null) {
            sellManager.reload();
        }

        if (jobsRebornManager != null) {
            jobsRebornManager.reload();
        }

        if (protectionManager != null) {
            protectionManager.reload();
        }
    }

    private void setupEconomy() {
        if (getServer().getPluginManager().getPlugin("Vault") == null) {
            getLogger().warning("Vault non trouvé. L'auto-sell utilisera no-vault-command si configuré.");
            return;
        }

        RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);

        if (rsp == null) {
            getLogger().warning("Aucun provider Economy trouvé via Vault.");
            return;
        }

        this.economy = rsp.getProvider();
    }

    public EvolvingItemManager getItemManager() {
        return itemManager;
    }

    public SellManager getSellManager() {
        return sellManager;
    }

    public JobsRebornManager getJobsRebornManager() {
        return jobsRebornManager;
    }

    public ProtectionManager getProtectionManager() {
        return protectionManager;
    }

    public Economy getEconomy() {
        return economy;
    }
}