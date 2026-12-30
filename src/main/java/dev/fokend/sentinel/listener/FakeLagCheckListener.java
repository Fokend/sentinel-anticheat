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

/**
 * Фейк лаг и блинк: чит придерживает пакеты движения и отпускает их пачкой.
 *
 * <p>Клиент 1.21.2+ после каждого своего тика шлёт отдельный пакет «тик закончен», а движение за тик бывает одно.
 * При настоящем лаге застревает всё сразу, и порядок сохраняется: шаг, тик, шаг, тик. Чит держит только движение,
 * поэтому несколько шагов приходят подряд без тиков между ними. Пинг и потери тут ни на что не влияют.
 *
 * <p>Не видит читы, которые задерживают вообще все пакеты: для сервера это обычный высокий пинг.
 */
public final class FakeLagCheckListener implements Listener {

    /** Два шага за тик изредка бывают после телепортов, три и больше уже нет. */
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
