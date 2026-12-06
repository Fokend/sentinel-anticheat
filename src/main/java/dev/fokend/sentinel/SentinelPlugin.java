package dev.fokend.sentinel;

import dev.fokend.sentinel.command.SentinelCommand;
import dev.fokend.sentinel.data.PlayerData;
import dev.fokend.sentinel.data.PlayerDataManager;
import dev.fokend.sentinel.honeypot.HoneypotService;
import dev.fokend.sentinel.honeypot.HoneypotSettings;
import dev.fokend.sentinel.listener.CombatCheckListener;
import dev.fokend.sentinel.listener.MovementCheckListener;
import dev.fokend.sentinel.listener.WorldCheckListener;
import dev.fokend.sentinel.service.AlertService;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class SentinelPlugin extends JavaPlugin {

    private PlayerDataManager dataManager;
    private BukkitTask decayTask;
    private HoneypotService honeypotService;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.dataManager = new PlayerDataManager();
        AlertService alertService = new AlertService(this.dataManager);

        PluginManager pm = Bukkit.getPluginManager();
        pm.registerEvents(new CombatCheckListener(this.dataManager, alertService), this);
        pm.registerEvents(new MovementCheckListener(this.dataManager, alertService), this);
        pm.registerEvents(new WorldCheckListener(this.dataManager, alertService), this);

        // X-Ray ловушки: фейковые руды, существующие только на клиенте одного игрока
        ConfigurationSection honeypot = getConfig().getConfigurationSection("honeypot");
        if (honeypot != null && honeypot.getBoolean("enabled", true)) {
            this.honeypotService = new HoneypotService(this, alertService, readHoneypotSettings(honeypot),
                    honeypot.getBoolean("debug", false));
            pm.registerEvents(this.honeypotService, this);
            this.honeypotService.start();
        }

        // Регистрация Brigadier-команды /sentinel через современный Paper Lifecycle API
        this.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, commands -> {
            commands.registrar().register("sentinel", "Управление античитом Sentinel", new SentinelCommand(this.dataManager, this.honeypotService));
        });

        // Задача плавного снижения накопленных VL каждые 30 секунд (600 тиков), чтобы случайный лаг не привел к кику спустя час игры
        this.decayTask = Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (PlayerData data : this.dataManager.getAllData()) {
                data.decayViolations(0.85);
            }
        }, 600L, 600L);

        getLogger().info("Sentinel AntiCheat успешно запущен.");
    }

    @Override
    public void onDisable() {
        if (this.honeypotService != null) {
            this.honeypotService.stop();
        }
        if (this.decayTask != null) {
            this.decayTask.cancel();
        }
        if (this.dataManager != null) {
            this.dataManager.clearAll();
        }
    }

    private static HoneypotSettings readHoneypotSettings(ConfigurationSection c) {
        HoneypotSettings d = HoneypotSettings.defaults();
        return new HoneypotSettings(
                c.getInt("max-active-traps", d.maxActiveTraps()),
                c.getInt("plant-interval-ticks", d.plantIntervalTicks()),
                c.getDouble("min-radius", d.minRadius()),
                c.getDouble("max-radius", d.maxRadius()),
                c.getDouble("min-spacing", d.minSpacing()),
                c.getDouble("exposed-ratio", d.exposedRatio()),
                c.getInt("lifetime-ticks", d.lifetimeTicks()),
                c.getDouble("max-track-distance", d.maxTrackDistance()),
                c.getInt("max-y", d.maxY()),
                c.getInt("window", d.window()),
                c.getInt("min-triggers", d.minTriggers()),
                c.getDouble("min-hit-ratio", d.minHitRatio()));
    }
}
