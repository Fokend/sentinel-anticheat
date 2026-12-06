package dev.fokend.sentinel.command;

import dev.fokend.sentinel.data.CheckType;
import dev.fokend.sentinel.data.PlayerData;
import dev.fokend.sentinel.data.PlayerDataManager;
import dev.fokend.sentinel.honeypot.HoneypotService;
import dev.fokend.sentinel.honeypot.HoneypotSession;
import dev.fokend.sentinel.honeypot.Trap;
import dev.fokend.sentinel.honeypot.TrapState;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

public final class SentinelCommand implements BasicCommand {

    private final PlayerDataManager dataManager;
    private final HoneypotService honeypotService;

    public SentinelCommand(PlayerDataManager dataManager, HoneypotService honeypotService) {
        this.dataManager = dataManager;
        this.honeypotService = honeypotService;
    }

    @Override
    public void execute(CommandSourceStack stack, String[] args) {
        CommandSender sender = stack.getSender();
        if (!sender.hasPermission("sentinel.alerts")) {
            sender.sendMessage(Component.text("Недостаточно прав.", NamedTextColor.RED));
            return;
        }

        if (args.length == 0) {
            sender.sendMessage(Component.text("Использование: /sentinel <alerts|profile|honeypot> [игрок]", NamedTextColor.YELLOW));
            return;
        }

        if (args[0].equalsIgnoreCase("alerts")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(Component.text("Только для игроков.", NamedTextColor.RED));
                return;
            }
            PlayerData data = dataManager.getData(player);
            boolean nextState = !data.isAlertsEnabled();
            data.setAlertsEnabled(nextState);
            player.sendMessage(Component.text(
                    "Уведомления Sentinel: " + (nextState ? "ВКЛЮЧЕНЫ" : "ВЫКЛЮЧЕНЫ"),
                    nextState ? NamedTextColor.GREEN : NamedTextColor.RED
            ));
            return;
        }

        if (args[0].equalsIgnoreCase("honeypot") && args.length >= 2) {
            showHoneypot(sender, args[1]);
            return;
        }

        if (args[0].equalsIgnoreCase("profile") && args.length >= 2) {
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(Component.text("Игрок не найден.", NamedTextColor.RED));
                return;
            }
            PlayerData data = dataManager.getData(target);
            sender.sendMessage(Component.text("=== Профиль " + target.getName() + " (Пинг: " + target.getPing() + " мс) ===", NamedTextColor.GOLD));
            for (CheckType type : CheckType.values()) {
                double vl = data.getViolation(type);
                if (vl > 0.0) {
                    sender.sendMessage(Component.text(
                            " - " + type.getDisplayName() + ": " + String.format(Locale.US, "%.2f", vl),
                            NamedTextColor.RED
                    ));
                }
            }
        }
    }

    private void showHoneypot(CommandSender sender, String name) {
        if (honeypotService == null) {
            sender.sendMessage(Component.text("Ловушки X-Ray выключены в config.yml.", NamedTextColor.RED));
            return;
        }
        Player target = Bukkit.getPlayerExact(name);
        if (target == null) {
            sender.sendMessage(Component.text("Игрок не найден.", NamedTextColor.RED));
            return;
        }
        HoneypotSession s = honeypotService.getSession(target.getUniqueId());
        if (s == null) {
            sender.sendMessage(Component.text("У " + target.getName() + " нет активной сессии ловушек.", NamedTextColor.GRAY));
            return;
        }
        sender.sendMessage(Component.text("=== Ловушки X-Ray: " + target.getName() + " ===", NamedTextColor.GOLD));
        sender.sendMessage(Component.text(String.format(Locale.US,
                " Поставлено: %d | Сработало: %d | Замечено честно: %d | Истекло: %d",
                s.placed(), s.total(TrapState.TRIGGERED), s.total(TrapState.REVEALED), s.total(TrapState.EXPIRED)),
                NamedTextColor.YELLOW));
        sender.sendMessage(Component.text(String.format(Locale.US,
                " Окно: %d/%d сработало (%.0f%%), подозрение: %s",
                s.windowTriggers(), s.windowSize(), s.windowHitRatio() * 100.0,
                s.isSuspicious(honeypotService.settings()) ? "ДА" : "нет"),
                s.isSuspicious(honeypotService.settings()) ? NamedTextColor.RED : NamedTextColor.GREEN));
        for (Trap trap : s.activeTraps()) {
            sender.sendMessage(Component.text(String.format(Locale.US, " - %s (%d, %d, %d)%s",
                    trap.fakeMaterial(), trap.pos().x(), trap.pos().y(), trap.pos().z(),
                    trap.exposedToAir() ? " касается воздуха" : " в толще"), NamedTextColor.GRAY));
        }
    }

    @Override
    public Collection<String> suggest(CommandSourceStack commandSourceStack, String[] args) {
        if (args.length <= 1) {
            return List.of("alerts", "profile", "honeypot");
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("profile") || args[0].equalsIgnoreCase("honeypot"))) {
            return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
        }
        return List.of();
    }
}

