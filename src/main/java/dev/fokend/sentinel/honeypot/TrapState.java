package dev.fokend.sentinel.honeypot;

public enum TrapState {
    /** Fake ore exists only in the client of one player and the player has never been able to see it. */
    ACTIVE,
    /** The player dug right next to the trap without ever having line of sight to it: knowledge from X-Ray. */
    TRIGGERED,
    /** The trap became visible in a legitimate way (cave, opened wall) and was reverted. Neutral outcome. */
    REVEALED,
    /** Lifetime ran out or the player walked away. Neutral outcome (the player ignored the bait). */
    EXPIRED,
    /** The real block changed (explosion, other player). Not counted at all. */
    INVALIDATED
}
