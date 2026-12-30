package dev.fokend.sentinel.data;

import java.util.ArrayDeque;

/**
 * Почерк автосвапа: сменил слот, ударил, вернул слот. У макроса задержка возврата задана в настройках,
 * поэтому она каждый раз одна и та же, а смена слота всегда приходит в одном тике с ударом.
 * У человека между кнопкой слота, кликом и возвратом есть разброс.
 */
public final class SwapPattern {

    private static final int WINDOW = 12;
    private static final int MIN_SAME_DELAY = 10;
    private static final int MIN_SAME_TICK = 11;
    /** Возврат позже этого уже не часть свапа, а обычная смена оружия. */
    private static final int MAX_BACK_TICKS = 20;
    /** Слот сменили настолько раньше удара, что это не свап под удар. */
    private static final int MAX_LEAD_TICKS = 6;

    private record Swap(int backDelay, boolean sameTick) {
    }

    private final ArrayDeque<Swap> swaps = new ArrayDeque<>();
    private int returnSlot = -1;
    private int attackTick;
    private boolean swappedInAttackTick;

    /** Вызывается на удар. switchTick и slotBefore описывают последнюю смену слота перед ним. */
    public void onAttack(int tick, int switchTick, int slotBefore) {
        if (returnSlot != -1 && tick - attackTick <= MAX_BACK_TICKS) {
            return; // ждём возврата после первого удара, повторные клики его не сбивают
        }
        returnSlot = -1;
        if (switchTick < 0 || slotBefore < 0 || tick - switchTick > MAX_LEAD_TICKS) {
            return;
        }
        returnSlot = slotBefore;
        attackTick = tick;
        swappedInAttackTick = switchTick == tick;
    }

    /**
     * Вызывается на смену слота.
     *
     * @return задержка возврата в тиках, если последние свапы выглядят как макрос, иначе -1
     */
    public int onSwitch(int tick, int newSlot) {
        if (returnSlot == -1) {
            return -1;
        }
        int delay = tick - attackTick;
        boolean returned = newSlot == returnSlot && delay <= MAX_BACK_TICKS;
        returnSlot = -1;
        if (!returned || delay == 0) {
            return -1; // возврат в тот же тик ловит отдельная проверка
        }

        swaps.addLast(new Swap(delay, swappedInAttackTick));
        if (swaps.size() > WINDOW) {
            swaps.removeFirst();
        }
        if (swaps.size() < WINDOW) {
            return -1;
        }

        int[] byDelay = new int[MAX_BACK_TICKS + 1];
        int sameTick = 0;
        int common = 0;
        for (Swap swap : swaps) {
            if (++byDelay[swap.backDelay()] > byDelay[common]) {
                common = swap.backDelay();
            }
            if (swap.sameTick()) {
                sameTick++;
            }
        }
        if (byDelay[common] < MIN_SAME_DELAY || sameTick < MIN_SAME_TICK) {
            return -1;
        }
        // Половину окна забываем: следующее срабатывание только после новых свапов
        for (int i = 0; i < WINDOW / 2; i++) {
            swaps.removeFirst();
        }
        return common;
    }
}
