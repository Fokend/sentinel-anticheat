[Русский](../README.md) | **English** | [Қазақша](README.kk.md) | [Español](README.es.md)

# SentinelAC

![Paper 1.21.4](https://img.shields.io/badge/Paper-1.21.4-blue)
![Java 21](https://img.shields.io/badge/Java-21-orange)
![All Rights Reserved](https://img.shields.io/badge/License-All%20Rights%20Reserved-red)

A lightweight, dependency-free server-side anti-cheat plugin for **Paper 1.21.4** (Java 21) covering combat, movement, and block-placement exploits with tick-accurate grace handling.

---

## Checks

| Category | Check | Punish VL | Description |
|---|---|---|---|
| **Combat** | `Reach` | 6.0 | Exceeded maximum attack reach distance |
| **Combat** | `HitBoxes` | 5.0 | Attack outside the target's server-side hitbox |
| **Combat** | `AutoSwap` | 4.0 | Instant weapon-swap macro/cheat on hit |
| **Combat** | `Killaura/Multi` | 3.0 | Attacking multiple targets within the same tick |
| **Movement** | `Fly` | 8.0 | Invalid gravity or mid-air hovering |
| **Movement** | `Speed` | 8.0 | Exceeded horizontal movement speed limit |
| **Movement** | `NoSlow` | 6.0 | Missing slowdown while using an item |
| **World / Packets** | `AirPlace` | 4.0 | Placing a block without a supporting face |
| **World / Packets** | `BadPackets` | 2.0 | Impossible rotation angles or action frequency |
| **World / Packets** | `Scaffold` | 6.0 | Anomalous high-speed block placement beneath the player |

> Movement grace counters are tick-based and decrement at most once per server tick, even if `PlayerMoveEvent` fires multiple times in the same tick.

---

## Requirements & Installation

- **Platform:** Paper `1.21.4` (`api-version: 1.21`)
- **Java:** 21
- **Release JAR:** [GitHub Releases](https://github.com/Fokend/sentinel-anticheat/releases/latest)

1. Copy the JAR from [Releases](https://github.com/Fokend/sentinel-anticheat/releases/latest) into your server's `plugins/` folder.
2. Restart the server.

---

## Commands & Permissions

| Command | Permission | Description |
|---|---|---|
| `/sentinel alerts` | `sentinel.alerts` | Toggle anti-cheat alert notifications |
| `/sentinel profile <player>` | `sentinel.alerts` | View a player's ping and accumulated violation levels (VL) |

**Permissions:**
- `sentinel.alerts` (default: `op`) — receive alerts and use `/sentinel`.
- `sentinel.bypass` (default: `op`) — bypass all anti-cheat checks.

---

## Building from Source

```bash
./gradlew build
```

On Windows, run `gradlew.bat build`. The output JAR is created in `build/libs/`.

---

## License & Author

© 2026 Fokend. [All Rights Reserved](../LICENSE). Use, copying, modification and distribution require written permission from the author.  
Author: **Fokend**.
