package com.tofemusic.gui.render;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.MenuItem;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class IconFactoryTest {

    private final IconFactory factory = new IconFactory();

    @Test
    void materialForKnownKeysReturnNonNullNonAirMaterial() {
        String[] knownKeys = {
                "filler", "header", "back", "close", "songs", "favorites",
                "playlists", "statistics", "settings", "info", "note", "disc",
                "page", "arrow", "prev", "next", "preferences",
                "repeat", "shuffle", "search", "clear", "refresh",
                "playlist", "create", "play", "stop", "edit", "rename",
                "delete", "confirm", "cancel", "check", "status", "warning",
                "volume", "speed", "overlay", "overlay-style", "auto-resume",
                "auto-play", "clock", "timer", "artist", "progress",
                "favorite", "select-all", "clear-all", "now-playing", "recent",
                "section",
                "disc-0", "disc-1", "disc-2", "disc-3", "disc-4", "disc-5",
                "disc-6", "disc-7", "disc-8", "disc-9", "disc-10", "disc-11"
        };
        for (String key : knownKeys) {
            Material material = factory.materialFor(Icon.of(key), 0xFF55FFFF);
            assertNotNull(material, "key: " + key);
            assertNotEquals(Material.AIR, material, "key: " + key);
        }
    }

    @Test
    void materialForUnknownKeyReturnsAccentGlass() {
        Material material = factory.materialFor(Icon.of("nonexistent"), 0xFF55FFFF);
        assertNotNull(material);
        assertNotEquals(Material.AIR, material);
    }

    @Test
    void glowingIconCreatesGlowingItemStack() {
        assumeTrue(hasBukkit(), "org.bukkit server runtime required for ItemStack creation");

        MenuItem item = new MenuItem(Icon.glowing("disc"), "Test", List.of());
        ItemStack stack = factory.create(item, 0xFF55FFFF);
        assertNotNull(stack);
        ItemMeta meta = stack.getItemMeta();
        assertNotNull(meta);
        assertTrue(meta.hasEnchant(Enchantment.UNBREAKING), "glowing icon should have enchant");
        assertTrue(meta.getItemFlags().contains(ItemFlag.HIDE_ENCHANTS), "glowing icon should have HIDE_ENCHANTS flag");
    }

    @Test
    void nonGlowingIconCreatesNonGlowingItemStack() {
        assumeTrue(hasBukkit(), "org.bukkit server runtime required for ItemStack creation");

        MenuItem item = new MenuItem(Icon.of("disc"), "Test", List.of());
        ItemStack stack = factory.create(item, 0xFF55FFFF);
        assertNotNull(stack);
        ItemMeta meta = stack.getItemMeta();
        assertNotNull(meta);
        assertFalse(meta.hasEnchant(Enchantment.UNBREAKING), "non-glowing icon should not have enchant");
    }

    @Test
    void colorTranslatesAmpersandToSectionSymbols() {
        String result = IconFactory.color("&aGreen &bBlue");
        assertEquals("\u00A7aGreen \u00A7bBlue", result);
        assertFalse(result.contains("&"), "ampersand codes should be replaced");
    }

    @Test
    void fillerKeyReturnsGlassMaterial() {
        Material material = factory.materialFor(Icon.of("filler"), 0xFF55FFFF);
        assertTrue(material.name().contains("GLASS"), "filler should be a glass material: " + material);
    }

    @Test
    void fillerWithDifferentAccentsMapsToMaterial() {
        int[] accents = {0xFF55FFFF, 0xFFFF5500, 0xFF55FF55, 0xFFFF55FF};
        for (int accent : accents) {
            Material material = factory.materialFor(Icon.of("filler"), accent);
            assertNotNull(material);
            assertNotEquals(Material.AIR, material);
        }
    }

    @SuppressWarnings("removal")
    private static boolean hasBukkit() {
        try {
            new ItemStack(Material.STONE);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
