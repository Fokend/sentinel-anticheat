package dev.fokend.sentinel.listener;

import dev.fokend.sentinel.data.CheckType;
import dev.fokend.sentinel.data.PlayerData;
import dev.fokend.sentinel.data.PlayerDataManager;
import dev.fokend.sentinel.service.AlertService;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.entity.ComplexLivingEntity;
import org.bukkit.entity.ComplexEntityPart;
import java.util.UUID;
import java.util.Map;
import java.util.List;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.ArrayDeque;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.Locale;

public final class CombatCheckListener implements Listener {

    /** Одинаковых свапов подряд: у ровных рук 30 бывает крайне редко, 60 практически никогда. */
    private static final int SWAP_STREAK_ALERT = 30;
    private static final int SWAP_STREAK_PUNISH = 60;

    /** Сколько последних тиков помним хитбоксы игроков. */
    private static final int HISTORY_TICKS = 20;

    private final Plugin plugin;
    private final PlayerDataManager dataManager;
    private final AlertService alertService;
    private final Map<UUID, ArrayDeque<BoundingBox>> boxHistory = new HashMap<>();

    public CombatCheckListener(Plugin plugin, PlayerDataManager dataManager, AlertService alertService) {
        this.plugin = plugin;
        this.dataManager = dataManager;
        this.alertService = alertService;
        Bukkit.getScheduler().runTaskTimer(plugin, this::recordHitboxes, 1L, 1L);
    }

    private void recordHitboxes() {
        boxHistory.keySet().removeIf(uuid -> Bukkit.getPlayer(uuid) == null);
        for (Player player : Bukkit.getOnlinePlayers()) {
            ArrayDeque<BoundingBox> history = boxHistory.computeIfAbsent(player.getUniqueId(), k -> new ArrayDeque<>());
            history.addFirst(player.getBoundingBox());
            if (history.size() > HISTORY_TICKS) {
                history.removeLast();
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHotbarSwitch(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        if (player.hasPermission("sentinel.bypass")) {
            return;
        }
        PlayerData data = dataManager.getData(player);
        int currentTick = data.actionTick(Bukkit.getCurrentTick());
        data.recordSlotSwitch(event.getPreviousSlot(), currentTick);

        // По тикам сервера пинг смазывает задержку, поэтому старые клиенты тут не проверяем
        int streak = data.sendsClientTicks() ? data.getSwapPattern().onSwitch(currentTick, event.getNewSlot()) : 0;
        if (streak == SWAP_STREAK_ALERT || streak >= SWAP_STREAK_PUNISH) {
            String info = "Constant swap back (" + streak + " in a row, delay=" + data.getSwapPattern().getLastDelay() + " ticks)";
            boolean punish = streak >= SWAP_STREAK_PUNISH;
            if (punish) {
                data.getSwapPattern().reset();
                alertService.banForMacro(player, CheckType.AUTO_ATTRIBUTE_SWAP, info);
            }
            // Если бан выключен, игрока кикнет обычный порог
            alertService.flag(
                    player,
                    CheckType.AUTO_ATTRIBUTE_SWAP,
                    punish ? CheckType.AUTO_ATTRIBUTE_SWAP.getPunishThreshold() : 0.5,
                    info,
                    false
            );
        }

        // Макрос: сменил слот, ударил и вернул ТОТ ЖЕ слот за один тик. Просто быстрая прокрутка перед ударом
        // законна, а один такой тик бывает и от лага, поэтому ждём повторений.
        if (data.getLastAttackTick() == currentTick
                && data.getSwitchesInCurrentTick() >= 2
                && event.getNewSlot() == data.getSlotBeforeSwitches()
                && data.incrementBuffer(CheckType.AUTO_ATTRIBUTE_SWAP, 1.25) >= 3.0) {
            alertService.flag(
                    player,
                    CheckType.AUTO_ATTRIBUTE_SWAP,
                    1.5,
                    "Post-Hit Tick Swap (switches=" + data.getSwitchesInCurrentTick() + ")",
                    false
            );
        }
    }

    /**
     * Событие приходит только на настоящий клик по цели. Урон способностей других плагинов
     * (target.damage(x, player)) сюда не попадает, хотя для EntityDamageByEntityEvent выглядит как удар рукой.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityAttack(PrePlayerAttackEntityEvent event) {
        Player attacker = event.getPlayer();
        if (attacker.hasPermission("sentinel.bypass")) {
            return;
        }

        Entity target = event.getAttacked();
        PlayerData data = dataManager.getData(attacker);
        int currentTick = data.actionTick(Bukkit.getCurrentTick());

        // 1. Проверка BadPackets (невозможный Pitch при ударе)
        float pitch = attacker.getLocation().getPitch();
        if (Math.abs(pitch) > 90.01f) {
            event.setCancelled(true);
            alertService.flag(attacker, CheckType.BAD_PACKETS, 2.0, "pitch=" + pitch, false);
            return;
        }

        data.getSwapPattern().onAttack(currentTick, data.getLastSwitchTick(), data.getSlotBeforeSwitches());

        // Копьё (1.21.11) пробивает несколько целей сразу и бьёт дальше меча
        if (attacker.getInventory().getItemInMainHand().getType().name().endsWith("_SPEAR")) {
            return;
        }

        // 2. Проверка MultiAura (разные цели в один серверный тик). После лага так бывает и у честного игрока,
        // поэтому считаем не больше одного раза за тик и ждём повторений.
        if (data.getLastAttackTick() == currentTick
                && data.getLastTargetUuid() != null
                && !data.getLastTargetUuid().equals(target.getUniqueId())) {
            if (data.markMultiTick(currentTick) && data.incrementBuffer(CheckType.MULTI_AURA, 1.0) >= 3.0) {
                event.setCancelled(true);
                alertService.flag(attacker, CheckType.MULTI_AURA, 1.5, "2 targets in 1 tick", false);
            }
            return;
        }
        if (data.getLastAttackTick() != currentTick) {
            data.decayBuffer(CheckType.MULTI_AURA, 0.25);
            data.decayBuffer(CheckType.AUTO_ATTRIBUTE_SWAP, 0.25);
        }
        data.setLastAttackTick(currentTick);
        data.setLastTargetUuid(target.getUniqueId());

        // Дракон состоит из частей, общий хитбокс для расчётов не годится
        if (target instanceof ComplexLivingEntity || target instanceof ComplexEntityPart) {
            return;
        }

        // 3. Проверка Reach. Клиент видел цель с задержкой, поэтому берём все места, где она была за это время.
        List<BoundingBox> boxes = possibleBoxes(attacker, target);
        Vector eyePos = attacker.getEyeLocation().toVector();
        double distanceToBox = Double.MAX_VALUE;
        for (BoundingBox box : boxes) {
            distanceToBox = Math.min(distanceToBox, calculateDistanceToBox(eyePos, box));
        }
        // Удар приходит раньше пакета движения того же тика: атакующий уже на шаг ближе, чем знает сервер
        double allowedReach = getMaxReach(attacker) + 0.15 + Math.min(0.6, data.getLastDeltaXZ());

        if (distanceToBox > allowedReach) {
            double buffer = data.incrementBuffer(CheckType.REACH, 1.0);
            if (buffer >= 2.0 || distanceToBox > allowedReach + 0.75) {
                event.setCancelled(true);
                alertService.flag(
                        attacker,
                        CheckType.REACH,
                        1.0,
                        String.format(Locale.US, "dist=%.2f > max=%.2f", distanceToBox, allowedReach),
                        false
                );
                return;
            }
        } else {
            data.decayBuffer(CheckType.REACH, 0.2);
        }

        // 4. Проверка HitBox. Поворот мыши этого же тика придёт сразу после удара, поэтому при промахе
        // перепроверяем взгляд ещё два тика и только потом считаем нарушением.
        if (!looksAt(attacker, boxes)) {
            if (data.getViolation(CheckType.HITBOX) >= 2.0) {
                event.setCancelled(true);
            }
            recheckHitbox(attacker, attacker.getLocation(), boxes, 2);
        } else {
            data.decayBuffer(CheckType.HITBOX, 0.25);
        }
    }

    private void recheckHitbox(Player attacker, Location attackedFrom, List<BoundingBox> boxes, int triesLeft) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!attacker.isOnline() || attacker.isDead()) {
                return;
            }
            PlayerData data = dataManager.getData(attacker);
            // За эти тики игрока могло телепортировать, тогда взгляд сравнивать не с чем
            boolean teleported = !attacker.getWorld().equals(attackedFrom.getWorld())
                    || attacker.getLocation().distanceSquared(attackedFrom) > 25.0;
            if (teleported || looksAt(attacker, boxes)) {
                return;
            }
            if (triesLeft > 1) {
                recheckHitbox(attacker, attackedFrom, boxes, triesLeft - 1);
                return;
            }
            if (data.incrementBuffer(CheckType.HITBOX, 1.0) >= 3.0) {
                Location eye = attacker.getEyeLocation();
                double angleMiss = calculateAngleToBoxCenter(eye.toVector(), eye.getDirection(), boxes.getFirst());
                alertService.flag(
                        attacker,
                        CheckType.HITBOX,
                        1.0,
                        String.format(Locale.US, "rayMiss, angleRad=%.2f", angleMiss),
                        false
                );
            }
        }, 1L);
    }

    private boolean looksAt(Player attacker, List<BoundingBox> boxes) {
        Location eye = attacker.getEyeLocation();
        Vector eyePos = eye.toVector();
        Vector direction = eye.getDirection();
        // 0.1 запас ванильного клиента, остальное на движение внутри тика
        double margin = 0.3 + Math.min(0.4, dataManager.getData(attacker).getLastDeltaXZ());
        for (BoundingBox box : boxes) {
            BoundingBox expanded = box.clone().expand(margin);
            if (expanded.contains(eyePos) || expanded.rayTrace(eyePos, direction, 8.0) != null) {
                return true;
            }
        }
        return false;
    }

    /** Хитбоксы, которые атакующий мог видеть у себя на экране: пинг плюс сглаживание движения клиентом. */
    private List<BoundingBox> possibleBoxes(Player attacker, Entity target) {
        int delayTicks = Math.min(HISTORY_TICKS, attacker.getPing() / 50 + 5);
        List<BoundingBox> boxes = new ArrayList<>();
        boxes.add(target.getBoundingBox());
        ArrayDeque<BoundingBox> history = boxHistory.get(target.getUniqueId());
        if (history != null) {
            for (BoundingBox box : history) {
                if (boxes.size() > delayTicks) {
                    break;
                }
                boxes.add(box);
            }
        } else {
            // Для мобов историю не храним: отматываем назад по их текущей скорости, но не дальше блока.
            // Сразу после отбрасывания скорость большая, и без предела хитбокс «доезжал» бы до самого игрока.
            Vector step = target.getVelocity().setY(0);
            double speed = step.length();
            if (speed > 0.001) {
                for (int i = 1; i <= delayTicks; i++) {
                    boxes.add(target.getBoundingBox().shift(step.clone().multiply(-Math.min(i, 1.0 / speed))));
                }
            }
        }
        return boxes;
    }

    private double getMaxReach(Player player) {
        // Атрибут уже учитывает и творческий режим
        // В Paper 1.20.5+ / 1.21 поддерживается атрибут ENTITY_INTERACTION_RANGE
        AttributeInstance rangeAttr = player.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
        if (rangeAttr != null) {
            return rangeAttr.getValue();
        }
        return 3.0;
    }

    private double calculateDistanceToBox(Vector point, BoundingBox box) {
        double clampedX = Math.max(box.getMinX(), Math.min(point.getX(), box.getMaxX()));
        double clampedY = Math.max(box.getMinY(), Math.min(point.getY(), box.getMaxY()));
        double clampedZ = Math.max(box.getMinZ(), Math.min(point.getZ(), box.getMaxZ()));

        double dx = point.getX() - clampedX;
        double dy = point.getY() - clampedY;
        double dz = point.getZ() - clampedZ;

        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private double calculateAngleToBoxCenter(Vector eyePos, Vector lookDir, BoundingBox box) {
        Vector toCenter = box.getCenter().subtract(eyePos).normalize();
        return lookDir.angle(toCenter);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onVelocityReceive(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player) {
            // Даем окну движения знать, что игрок получил легитимный Knockback
            dataManager.getData(player).setVelocityGraceTicks(25);
        }
    }
}

