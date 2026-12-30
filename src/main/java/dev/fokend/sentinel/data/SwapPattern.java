package dev.fokend.sentinel.data;

/**
 * Почерк автосвапа: сменил слот, ударил, вернул слот. У макроса задержка возврата задана в настройках,
 * поэтому она одна и та же каждый раз, без единого промаха. У человека она гуляет.
 *
 * <p>Считаем в тиках клиента, а не сервера: пинг и лаги их не размазывают. Смена слота в один тик с ударом
 * сама по себе не улика, это обычная техника (attribute swap, D-Tap). Улика только длинная серия без разброса.
 */
public final class SwapPattern {

    /** Возврат позже этого уже не часть свапа, а обычная смена оружия. */
    private static final int MAX_BACK_TICKS = 20;

    private int returnSlot = -1;
    private int attackTick;
    private int lastDelay = -1;
    private int streak;

    /** Вызывается на удар. switchTick и slotBefore описывают последнюю смену слота перед ним. */
    public void onAttack(int tick, int switchTick, int slotBefore) {
        if (returnSlot != -1 && tick - attackTick <= MAX_BACK_TICKS) {
            return; // ждём возврата после первого удара, повторные клики его не сбивают
        }
        returnSlot = -1;
        if (switchTick == tick && slotBefore >= 0) {
            returnSlot = slotBefore;
            attackTick = tick;
        }
    }

    /**
     * Вызывается на смену слота.
     *
     * @return сколько свапов подряд прошло с одной и той же задержкой, или 0, если это был не возврат
     */
    public int onSwitch(int tick, int newSlot) {
        if (returnSlot == -1) {
            return 0;
        }
        int delay = tick - attackTick;
        boolean returned = newSlot == returnSlot && delay <= MAX_BACK_TICKS;
        returnSlot = -1;
        if (!returned || delay == 0) {
            return 0; // возврат в тот же тик ловит отдельная проверка
        }
        streak = delay == lastDelay ? streak + 1 : 1;
        lastDelay = delay;
        return streak;
    }

    public int getLastDelay() {
        return lastDelay;
    }

    public void reset() {
        streak = 0;
        lastDelay = -1;
    }
}
