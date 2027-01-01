package dev.fokend.sentinel.data;

import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// папки с делами. вышел, дело закрыли
public final class PlayerDataManager {
    private final Map<UUID, PlayerData> dataMap = new ConcurrentHashMap<>();

    // если игрок уже вышел, новую запись НЕ хранить, а то останется в памяти до конца времён
    public PlayerData getData(Player player) {
        PlayerData existing = dataMap.get(player.getUniqueId());
        if (existing != null) {
            return existing;
        }
        if (!player.isOnline()) {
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
