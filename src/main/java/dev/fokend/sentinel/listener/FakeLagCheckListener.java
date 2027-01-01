package dev.fokend.sentinel.listener;

import dev.fokend.sentinel.data.CheckType;
import dev.fokend.sentinel.data.PlayerData;
import dev.fokend.sentinel.data.PlayerDataManager;
import dev.fokend.sentinel.service.AlertService;
import io.papermc.paper.event.packet.ClientTickEndEvent;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

// фейк лаг. настоящий лаг тормозит ВСЁ, а чит только ходьбу. вот и попался
// если задерживают вообще все пакеты то не видим, но и хрен с ним
public final class FakeLagCheckListener implements Listener {
    private static final int MIN_MOVES = 3;

    private final PlayerDataManager dataManager;
    private final AlertService alertService;

    public FakeLagCheckListener(PlayerDataManager dataManager, AlertService alertService) {
        this.dataManager = dataManager;
        this.alertService = alertService;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onMove(PlayerMoveEvent event) {
        if (event instanceof PlayerTeleportEvent) {
            return;
        }
        dataManager.getData(event.getPlayer()).countMoveInClientTick();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onTeleport(PlayerTeleportEvent event) {
        dataManager.getData(event.getPlayer()).forgetClientTick();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClientTickEnd(ClientTickEndEvent event) {
        Player player = event.getPlayer();
        PlayerData data = dataManager.getData(player);
        int moves = data.finishClientTick();
        if (moves < MIN_MOVES) {
            if (moves > 0) {
                data.decayBuffer(CheckType.FAKE_LAG, 0.02);
            }
            return;
        }
        if (player.hasPermission("sentinel.bypass")) {
            return;
        }
        if (data.incrementBuffer(CheckType.FAKE_LAG, 1.0) >= 3.0) {
            alertService.flag(player, CheckType.FAKE_LAG, 1.0, moves + " moves in 1 client tick", false);
        }
    }
}
