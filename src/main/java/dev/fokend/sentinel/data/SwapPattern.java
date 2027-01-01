package dev.fokend.sentinel.data;

// ловим макросы за то что они слишком ровные. идея моя, МОЯ, я лежал в кровати
// смена слота в тик удара это НЕ чит, так все нормальные мейсеры делают. палит только длинная одинаковая серия
public final class SwapPattern {
    private static final int MAX_BACK_TICKS = 20;

    private int returnSlot = -1;
    private int attackTick;
    private int lastDelay = -1;
    private int streak;

    public void onAttack(int tick, int switchTick, int slotBefore) {
        if (returnSlot != -1 && tick - attackTick <= MAX_BACK_TICKS) {
            return;
        }
        returnSlot = -1;
        if (switchTick == tick && slotBefore >= 0) {
            returnSlot = slotBefore;
            attackTick = tick;
        }
    }

    // возвращает сколько одинаковых подряд. у человека руки дрожат, у макроса нет
    public int onSwitch(int tick, int newSlot) {
        if (returnSlot == -1) {
            return 0;
        }
        int delay = tick - attackTick;
        boolean returned = newSlot == returnSlot && delay <= MAX_BACK_TICKS;
        returnSlot = -1;
        if (!returned || delay == 0) {
            return 0;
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
