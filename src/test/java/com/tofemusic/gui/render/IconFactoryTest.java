package com.tofemusic.gui.render;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.IconRegistry;
import com.tofemusic.gui.menu.MenuItem;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class IconFactoryTest {

    private final IconFactory factory = new IconFactory();

    private static List<String> registryKeys() {
        List<String> keys = new ArrayList<>();
        for (Field field : IconRegistry.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getType() == String.class) {
                try {
                    keys.add((String) field.get(null));
                } catch (IllegalAccessException e) {
                    throw new AssertionError(e);
                }
            }
        }
        return keys;
    }

    @Test
    void everyRegisteredIconMapsToARealMaterial() {
        for (String key : registryKeys()) {
            Material material = factory.materialFor(Icon.of(key));
            assertNotNull(material, "key: " + key);
            assertNotEquals(Material.AIR, material, "key: " + key);
        }
    }

    @Test
    void noIconUsesGlassOrBlack() {
        for (String key : registryKeys()) {
            Material material = factory.materialFor(Icon.of(key));
            assertFalse(material.name().contains("GLASS_PANE") || material == Material.GLASS,
                    "glass is not used as GUI filler or icon: " + key + " -> " + material);
            assertFalse(material.name().contains("BLACK"),
                    "black is not a prominent GUI color: " + key + " -> " + material);
        }
    }

    @Test
    void emptyFillerRendersNothing() {
        assertEquals(Material.AIR, factory.materialFor(Icon.of("filler")));
        assertEquals(Material.AIR, factory.materialFor(Icon.of("empty")));
    }

    @Test
    void materialForUnknownKeyReturnsAPaperFallback() {
        Material material = factory.materialFor(Icon.of("nonexistent"));
        assertNotNull(material);
        assertNotEquals(Material.AIR, material);
    }

    @Test
    void discKeysUseDistinctMusicDiscs() {
        Material first = factory.materialFor(Icon.of("disc-0"));
        Material second = factory.materialFor(Icon.of("disc-1"));
        assertNotEquals(first, second);
    }

    @Test
    void glowingIconCreatesGlowingItemStack() {
        assumeTrue(hasBukkit(), "org.bukkit server runtime required for ItemStack creation");

        MenuItem item = new MenuItem(Icon.glowing("songs"), "Test", List.of());
        ItemStack stack = factory.create(item);
        assertNotNull(stack);
        ItemMeta meta = stack.getItemMeta();
        assertNotNull(meta);
        assertTrue(meta.hasEnchant(Enchantment.UNBREAKING), "glowing icon should have enchant");
        assertTrue(meta.getItemFlags().contains(ItemFlag.HIDE_ENCHANTS),
                "glowing icon should have HIDE_ENCHANTS flag");
    }

    @Test
    void nonGlowingIconCreatesNonGlowingItemStack() {
        assumeTrue(hasBukkit(), "org.bukkit server runtime required for ItemStack creation");

        MenuItem item = new MenuItem(Icon.of("songs"), "Test", List.of());
        ItemStack stack = factory.create(item);
        assertNotNull(stack);
        ItemMeta meta = stack.getItemMeta();
        assertNotNull(meta);
        assertFalse(meta.hasEnchant(Enchantment.UNBREAKING), "non-glowing icon should not have enchant");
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
