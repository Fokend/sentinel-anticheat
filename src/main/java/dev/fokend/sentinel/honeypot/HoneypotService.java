package dev.fokend.sentinel.honeypot;

import dev.fokend.sentinel.data.CheckType;
import dev.fokend.sentinel.service.AlertService;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.SplittableRandom;
import java.util.logging.Logger;

/**
 * Bukkit side of the X-Ray honeypot: sends fake ores with {@link Player#sendBlockChange}, which changes only the
 * client of that one player and never touches the real world.
 */
public final class HoneypotService implements Listener {

    private final Plugin plugin;
    private final AlertService alertService;
    private final HoneypotEngine engine;
    private final boolean debug;
    private final Logger logger;
    private final Map<UUID, HoneypotSession> sessions = new ConcurrentHashMap<>();
    private BukkitTask task;

    public HoneypotService(Plugin plugin, AlertService alertService, HoneypotSettings settings, boolean debug) {
        this.plugin = plugin;
        this.alertService = alertService;
        this.engine = new HoneypotEngine(settings, new SplittableRandom());
        this.debug = debug;
        this.logger = plugin.getLogger();
    }

    public void start() {
        this.task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            dropSession(player);
        }
        sessions.clear();
    }

    public HoneypotSession getSession(UUID playerId) {
        return sessions.get(playerId);
    }

    public HoneypotSettings settings() {
        return engine.settings();
    }

    private void tick() {
        long now = Bukkit.getCurrentTick();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!isEligible(player)) {
                dropSession(player);
                continue;
            }
            HoneypotSession session = sessionFor(player);
            VoxelView view = new BukkitVoxelView(player.getWorld());
            Location eye = player.getEyeLocation();
            handle(player, engine.sweep(session, view, eye.getX(), eye.getY(), eye.getZ(), now));
            Trap planted = engine.tryPlant(session, view, eye.getX(), eye.getY(), eye.getZ(), now);
            if (planted != null) {
                Material fake = Material.valueOf(planted.fakeMaterial());
                player.sendBlockChange(toLocation(player.getWorld(), planted.pos()), fake.createBlockData());
                if (debug) {
                    logger.info("[honeypot] planted " + planted + " exposed=" + planted.exposedToAir() + " for " + player.getName());
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        HoneypotSession session = sessions.get(player.getUniqueId());
        if (session == null || !session.worldId().equals(player.getWorld().getUID())) {
            return;
        }
        Block block = event.getBlock();
        Location eye = player.getEyeLocation();
        // MONITOR still runs before the block is removed, so line of sight is computed on the old world state.
        handle(player, engine.onBlockBreak(session, new BukkitVoxelView(player.getWorld()),
                eye.getX(), eye.getY(), eye.getZ(),
                new BlockPos(block.getX(), block.getY(), block.getZ()), Bukkit.getCurrentTick()));
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        sessions.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        sessions.remove(event.getPlayer().getUniqueId());
    }

    private void handle(Player player, List<HoneypotEngine.Resolution> resolutions) {
        for (HoneypotEngine.Resolution r : resolutions) {
            // Always put the real block back on the client: honest players must never keep a fake ore.
            revert(player, r.trap());
            if (debug) {
                logger.info("[honeypot] " + player.getName() + " " + r.trap() + " -> " + r.state());
            }
            if (r.state() == TrapState.TRIGGERED && r.suspicious()) {
                HoneypotSession s = sessions.get(player.getUniqueId());
                alertService.flag(player, CheckType.XRAY, 1.0, String.format(Locale.US,
                        "traps=%d/%d hit=%.0f%% ore=%s", s.windowTriggers(), s.windowSize(),
                        s.windowHitRatio() * 100.0, r.trap().fakeMaterial()), false);
            }
        }
    }

    private void revert(Player player, Trap trap) {
        World world = player.getWorld();
        BlockPos p = trap.pos();
        if (world.isChunkLoaded(p.x() >> 4, p.z() >> 4)) {
            player.sendBlockChange(toLocation(world, p), world.getBlockAt(p.x(), p.y(), p.z()).getBlockData());
        }
    }

    private void dropSession(Player player) {
        HoneypotSession session = sessions.remove(player.getUniqueId());
        if (session != null && session.worldId().equals(player.getWorld().getUID())) {
            for (Trap trap : session.activeTraps()) {
                revert(player, trap);
            }
        }
    }

    private HoneypotSession sessionFor(Player player) {
        UUID worldId = player.getWorld().getUID();
        HoneypotSession session = sessions.get(player.getUniqueId());
        if (session == null || !session.worldId().equals(worldId)) {
            session = new HoneypotSession(worldId);
            sessions.put(player.getUniqueId(), session);
        }
        return session;
    }

    private boolean isEligible(Player player) {
        if (player.hasPermission("sentinel.bypass")) return false;
        GameMode mode = player.getGameMode();
        if (mode != GameMode.SURVIVAL && mode != GameMode.ADVENTURE) return false;
        return switch (player.getWorld().getEnvironment()) {
            case NORMAL -> player.getEyeLocation().getY() < engine.settings().maxY();
            case NETHER -> player.getEyeLocation().getY() < 120;
            default -> false;
        };
    }

    private static Location toLocation(World world, BlockPos p) {
        return new Location(world, p.x(), p.y(), p.z());
    }
}
