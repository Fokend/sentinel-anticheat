package dev.fokend.sentinel.data;

import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PlayerDataManager {

    private final Map<UUID, PlayerData> dataMap = new ConcurrentHashMap<>();

    public PlayerData getData(Player player) {
        PlayerData existing = dataMap.get(player.getUniqueId());
        if (existing != null) {
            return existing;
        }
        if (!player.isOnline()) {
            // Player already quit (e.g. kicked earlier in the same event): never re-create a stored entry,
            // otherwise it would stay in the map forever because PlayerQuitEvent has already fired.
            return new PlayerData(player.getUniqueId());
        }
        return dataMap.computeIfAbsent(player.getUniqueId(), PlayerData::new);
    }

    public void removeData(UUID uuid) {
        dataMap.remove(uuid);
    }

    public Collection<PlayerData> getAllData() {
        return dataMap.values();
    }

    public void clearAll() {
        dataMap.clear();
    }
}

