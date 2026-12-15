package com.tofemusic.disco;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Persistence for disco regions in {@code disco.yml}. Writes happen on a
 * dedicated daemon I/O thread so command handlers never touch the disk.
 */
public final class DiscoStore {

    private final Path file;
    private final Logger logger;
    private final ExecutorService ioExecutor;

    public DiscoStore(Path dataFolder, Logger logger) {
        this.file = dataFolder.resolve("disco.yml");
        this.logger = logger;
        this.ioExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "TofeMusic-DiscoIO");
            thread.setDaemon(true);
            return thread;
        });
    }

    public List<DiscoRegion> loadAll() {
        List<DiscoRegion> regions = new ArrayList<>();
        if (!Files.isRegularFile(file)) {
            return regions;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file.toFile());
        ConfigurationSection root = yaml.getConfigurationSection("regions");
        if (root == null) {
            return regions;
        }
        for (String name : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(name);
            if (section == null) {
                continue;
            }
            String world = section.getString("world", "");
            String playlist = section.getString("playlist", "");
            boolean enabled = section.getBoolean("enabled", true);
            int minX = section.getInt("min-x");
            int minY = section.getInt("min-y");
            int minZ = section.getInt("min-z");
            int maxX = section.getInt("max-x");
            int maxY = section.getInt("max-y");
            int maxZ = section.getInt("max-z");
            regions.add(new DiscoRegion(name, world, minX, minY, minZ, maxX, maxY, maxZ, playlist, enabled));
        }
        logger.info("TofeMusic: loaded " + regions.size() + " disco region(s) from " + file);
        return regions;
    }

    public void saveAll(Collection<DiscoRegion> regions) {
        YamlConfiguration yaml = new YamlConfiguration();
        for (DiscoRegion region : regions) {
            String path = "regions." + region.name() + ".";
            yaml.set(path + "world", region.world());
            yaml.set(path + "min-x", region.minX());
            yaml.set(path + "min-y", region.minY());
            yaml.set(path + "min-z", region.minZ());
            yaml.set(path + "max-x", region.maxX());
            yaml.set(path + "max-y", region.maxY());
            yaml.set(path + "max-z", region.maxZ());
            yaml.set(path + "playlist", region.playlistName());
            yaml.set(path + "enabled", region.enabled());
        }
        String content = yaml.saveToString();
        ioExecutor.execute(() -> write(content));
    }

    public void shutdown() {
        try {
            ioExecutor.submit(() -> null).get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            logger.log(Level.WARNING, "TofeMusic: timed out flushing disco regions", e);
        }
        ioExecutor.shutdownNow();
    }

    private void write(String content) {
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.getParent().resolve(file.getFileName() + ".tmp." + System.nanoTime());
            Files.writeString(temp, content, StandardCharsets.UTF_8);
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            logger.log(Level.WARNING, "TofeMusic: failed to save disco regions to " + file, e);
        }
    }
}
