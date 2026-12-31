[Русский](../README.md) | [English](README.en.md) | [Қазақша](README.kk.md) | **Español**

# SentinelAC

![Paper 1.21.4](https://img.shields.io/badge/Paper-1.21.4-blue)
![Java 21](https://img.shields.io/badge/Java-21-orange)
![All Rights Reserved](https://img.shields.io/badge/License-All%20Rights%20Reserved-red)

Anticheat ligero del lado del servidor para **Paper 1.21.4** (Java 21) sin dependencias externas. Detecta exploits de combate, movimiento y colocación de bloques con contadores de gracia basados en ticks.

---

## Comprobaciones

| Categoría | Comprobación | Umbral VL | Qué detecta |
|---|---|---|---|
| **Combate** | `Reach` | 6.0 | Distancia de ataque superior al límite permitido |
| **Combate** | `HitBoxes` | 5.0 | Golpe fuera de la hitbox del objetivo en el servidor |
| **Combate** | `AutoSwap` | 4.0 | Macro o cheat de cambio instantáneo de arma al golpear |
| **Combate** | `Killaura/Multi` | 3.0 | Ataque a múltiples objetivos en el mismo tick |
| **Movimiento** | `Fly` | 8.0 | Gravedad inválida o suspensión en el aire |
| **Movimiento** | `Speed` | 8.0 | Velocidad horizontal por encima del límite |
| **Movimiento** | `NoSlow` | 6.0 | Ausencia de ralentización al usar un objeto |
| **Mundo / Paquetes** | `AirPlace` | 4.0 | Intento de colocar un bloque sin cara de apoyo |
| **Mundo / Paquetes** | `BadPackets` | 2.0 | Ángulos de rotación imposibles o frecuencia anómala |
| **Mundo / Paquetes** | `Scaffold` | 6.0 | Colocación anómala de bloques bajo el jugador a alta velocidad |

> Los contadores de gracia de movimiento se basan en ticks y se decrementan como máximo una vez por tick del servidor, aunque `PlayerMoveEvent` se dispare varias veces en el mismo tick.

---

## Requisitos e instalación

- **Plataforma:** Paper `1.21.4` (`api-version: 1.21`)
- **Java:** 21
- **Versión compilada:** [GitHub Releases](https://github.com/Fokend/sentinel-anticheat/releases/latest)

1. Copia el archivo `.jar` desde [Releases](https://github.com/Fokend/sentinel-anticheat/releases/latest) a la carpeta `plugins/`.
2. Reinicia el servidor.

---

## Comandos y permisos

| Comando | Permiso | Descripción |
|---|---|---|
| `/sentinel alerts` | `sentinel.alerts` | Activar o desactivar notificaciones de alertas |
| `/sentinel profile <jugador>` | `sentinel.alerts` | Ver el ping y las infracciones acumuladas (VL) del jugador |

**Permisos:**
- `sentinel.alerts` (por defecto: `op`) — recibir alertas y usar `/sentinel`.
- `sentinel.bypass` (por defecto: `op`) — omitir las comprobaciones del anticheat.

---

## Compilación desde el código fuente

```bash
./gradlew build
```

En Windows ejecuta `gradlew.bat build`. El `.jar` compilado se crea en `build/libs/`.

---

## Licencia y autor

© 2026 Fokend. [Todos los derechos reservados](../LICENSE). El uso, la copia, la modificación y la distribución requieren permiso escrito del autor.  
Autor: **Fokend**.
