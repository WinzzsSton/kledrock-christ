package ru.xmas;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.HeightMap;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Snowable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/** Делает мир зимним: биом снежных равнин, снег на поверхности, лёд на воде, постоянный снегопад. */
public final class WinterManager implements Listener {

    private final XmasPlugin plugin;
    private final NamespacedKey doneKey;
    private final ArrayDeque<Chunk> queue = new ArrayDeque<>();
    private final Set<Long> queued = new HashSet<>();

    public WinterManager(XmasPlugin plugin) {
        this.plugin = plugin;
        this.doneKey = new NamespacedKey(plugin, "winter_done");
    }

    public void start() {
        if (!plugin.getConfig().getBoolean("winter.enabled", true)) return;
        Bukkit.getPluginManager().registerEvents(this, plugin);

        World w = plugin.world();
        if (w != null) for (Chunk c : w.getLoadedChunks()) enqueue(c);

        int perTick = Math.max(1, plugin.getConfig().getInt("winter.chunks-per-tick", 1));
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (int i = 0; i < perTick && !queue.isEmpty(); i++) {
                Chunk c = queue.poll();
                queued.remove(c.getChunkKey());
                if (c.isLoaded()) process(c);
            }
        }, 20L, 1L);

        if (plugin.getConfig().getBoolean("winter.permanent-snowfall", true)) {
            Bukkit.getScheduler().runTaskTimer(plugin, () -> {
                World world = plugin.world();
                if (world == null) return;
                world.setClearWeatherDuration(0);
                world.setStorm(true);
                world.setThundering(false);
                world.setWeatherDuration(12000);
            }, 20L, 6000L);
        }
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent e) {
        if (e.getWorld().getName().equals(plugin.getConfig().getString("world", "world"))) {
            enqueue(e.getChunk());
        }
    }

    private void enqueue(Chunk c) {
        if (c.getPersistentDataContainer().has(doneKey, PersistentDataType.BYTE)) return;
        if (queued.add(c.getChunkKey())) queue.add(c);
    }

    @SuppressWarnings("deprecation")
    private void process(Chunk c) {
        World w = c.getWorld();
        int bx = c.getX() << 4, bz = c.getZ() << 4;
        int minY = w.getMinHeight(), maxY = w.getMaxHeight();

        // 1. биом (клетки 4x4x4)
        for (int x = 0; x < 16; x += 4)
            for (int z = 0; z < 16; z += 4)
                for (int y = minY; y < maxY; y += 4)
                    w.setBiome(bx + x, y, bz + z, Biome.SNOWY_PLAINS);

        // 2. снег и лёд на поверхности
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                freeze(w.getHighestBlockAt(bx + x, bz + z, HeightMap.MOTION_BLOCKING));
            }
        }

        c.getPersistentDataContainer().set(doneKey, PersistentDataType.BYTE, (byte) 1);
        w.refreshChunk(c.getX(), c.getZ());
    }

    private void freeze(Block top) {
        Material t = top.getType();
        if (t == Material.WATER) {
            top.setType(Material.ICE, false);
            return;
        }
        if (t == Material.LAVA || t == Material.ICE || t == Material.PACKED_ICE || t == Material.BLUE_ICE
                || t == Material.SNOW || t == Material.SNOW_BLOCK || t == Material.POWDER_SNOW) return;

        Block above = top.getRelative(BlockFace.UP);
        Material a = above.getType();
        if (!(a.isAir() || a == Material.SHORT_GRASS || a == Material.FERN)) return;
        if (!(t.isOccluding() || Tag.LEAVES.isTagged(t))) return;

        above.setType(Material.SNOW, false);
        if (top.getBlockData() instanceof Snowable s) {
            s.setSnowy(true);
            top.setBlockData(s, false);
        }
    }
}
