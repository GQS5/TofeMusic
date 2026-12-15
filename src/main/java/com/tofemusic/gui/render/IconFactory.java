package com.tofemusic.gui.render;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.messages.Messages;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class IconFactory {

    private final String frameMaterial;

    public IconFactory() {
        this("accent");
    }

    public IconFactory(String frameMaterial) {
        this.frameMaterial = frameMaterial == null || frameMaterial.isBlank() ? "black_stained_glass_pane" : frameMaterial;
    }

    private static final int[] ACCENT_GLASS = {
            0xFF_55FFFF, 0xFF_55FF55, 0xFFFF_5555, 0xFFFF_55FF,
            0xFFFF_FF55, 0xFFFF_AA00, 0xFF_AA_00FF, 0xFF_55_FF_AA,
            0xFFFF_AA_AA, 0xFF_AA_AA_FF, 0xFF_AA_FF_AA, 0xFFFF_D700,
            0xFF_00_AAAA, 0xFF_AA_00AA, 0xFF_5555_FF, 0xFF_00_AA_00
    };

    private static final Material[] ACCENT_MATERIALS = {
            Material.CYAN_STAINED_GLASS_PANE,  Material.LIME_STAINED_GLASS_PANE,
            Material.RED_STAINED_GLASS_PANE,   Material.PINK_STAINED_GLASS_PANE,
            Material.YELLOW_STAINED_GLASS_PANE, Material.ORANGE_STAINED_GLASS_PANE,
            Material.PURPLE_STAINED_GLASS_PANE, Material.LIGHT_BLUE_STAINED_GLASS_PANE,
            Material.MAGENTA_STAINED_GLASS_PANE, Material.BLUE_STAINED_GLASS_PANE,
            Material.LIGHT_GRAY_STAINED_GLASS_PANE, Material.LIGHT_GRAY_STAINED_GLASS_PANE,
            Material.LIGHT_BLUE_STAINED_GLASS_PANE, Material.PURPLE_STAINED_GLASS_PANE,
            Material.LIGHT_BLUE_STAINED_GLASS_PANE, Material.GREEN_STAINED_GLASS_PANE
    };

    Material materialFor(Icon icon, int accent) {
        return switch (icon.key()) {
            case "filler" -> frameMaterialFor(accent);
            case "header" -> frameMaterialFor(accent);
            case "back" -> Material.ARROW;
            case "close" -> Material.BARRIER;
            case "songs" -> Material.MUSIC_DISC_CAT;
            case "favorites" -> Material.POPPY;
            case "playlists" -> Material.CHEST;
            case "playlist" -> Material.CHEST;
            case "create" -> Material.CRAFTING_TABLE;
            case "play" -> Material.EMERALD;
            case "stop" -> Material.REDSTONE_BLOCK;
            case "edit" -> Material.ANVIL;
            case "rename" -> Material.NAME_TAG;
            case "delete" -> Material.BARRIER;
            case "confirm" -> Material.EMERALD;
            case "cancel" -> Material.REDSTONE;
            case "check" -> Material.LIME_DYE;
            case "status" -> Material.LANTERN;
            case "queue" -> Material.HOPPER;
            case "lyrics" -> Material.LECTERN;
            case "warning" -> Material.TNT;
            case "statistics" -> Material.BOOK;
            case "settings" -> Material.COMPARATOR;
            case "volume" -> Material.JUKEBOX;
            case "audio" -> Material.JUKEBOX;
            case "playback" -> Material.REPEATER;
            case "appearance" -> Material.SPYGLASS;
            case "accessibility" -> Material.FEATHER;
            case "notifications" -> Material.BELL;
            case "advanced" -> Material.COMPARATOR;
            case "developer" -> Material.ANVIL;
            case "speed" -> Material.FEATHER;
            case "overlay" -> Material.CLOCK;
            case "overlay-style" -> Material.SPYGLASS;
            case "auto-resume" -> Material.PLAYER_HEAD;
            case "auto-play" -> Material.MUSIC_DISC_11;
            case "clock" -> Material.CLOCK;
            case "timer" -> Material.CLOCK;
            case "artist" -> Material.PAINTING;
            case "progress" -> Material.NOTE_BLOCK;
            case "info" -> Material.BOOK;
            case "note" -> Material.NOTE_BLOCK;
            case "disc" -> Material.MUSIC_DISC_13;
            case "page" -> Material.PAPER;
            case "arrow" -> Material.ARROW;
            case "prev" -> Material.ARROW;
            case "next" -> Material.ARROW;
            case "preferences" -> Material.WRITABLE_BOOK;
            case "repeat" -> Material.REPEATER;
            case "shuffle" -> Material.ENDER_PEARL;
            case "search" -> Material.COMPASS;
            case "clear" -> Material.REDSTONE_TORCH;
            case "refresh" -> Material.END_CRYSTAL;
            case "favorite" -> Material.POPPY;
            case "select-all" -> Material.LIME_DYE;
            case "clear-all" -> Material.REDSTONE_TORCH;
            case "now-playing" -> Material.MUSIC_DISC_CAT;
            case "recent" -> Material.CLOCK;
            case "section" -> Material.ORANGE_DYE;
            case "disc-0" -> Material.MUSIC_DISC_13;
            case "disc-1" -> Material.MUSIC_DISC_CAT;
            case "disc-2" -> Material.MUSIC_DISC_BLOCKS;
            case "disc-3" -> Material.MUSIC_DISC_CHIRP;
            case "disc-4" -> Material.MUSIC_DISC_FAR;
            case "disc-5" -> Material.MUSIC_DISC_MALL;
            case "disc-6" -> Material.MUSIC_DISC_MELLOHI;
            case "disc-7" -> Material.MUSIC_DISC_STAL;
            case "disc-8" -> Material.MUSIC_DISC_STRAD;
            case "disc-9" -> Material.MUSIC_DISC_WARD;
            case "disc-10" -> Material.MUSIC_DISC_11;
            case "disc-11" -> Material.MUSIC_DISC_WAIT;
            default -> frameMaterialFor(accent);
        };
    }

    /**
     * The shared GUI frame material: {@code "accent"} resolves to the stained
     * glass nearest the accent color; any other value is treated as a Bukkit
     * material name. Unknown values fall back to the accent glass so a bad
     * config never produces an empty frame.
     */
    Material frameMaterialFor(int accent) {
        if (!"accent".equalsIgnoreCase(frameMaterial)) {
            try {
                Material pinned = Material.matchMaterial(frameMaterial.toUpperCase(Locale.ROOT));
                if (pinned != null && pinned != Material.AIR) {
                    return pinned;
                }
            } catch (Exception ignored) {
                // fall through to the accent glass
            }
        }
        return accentGlass(accent);
    }

    public ItemStack create(MenuItem item, int accent) {
        Material material = materialFor(item.icon(), accent);
        ItemStack stack = new ItemStack(material, 1);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            String rawName = item.name();
            String name = rawName == null ? "" : rawName;
            meta.displayName(Messages.toComponent(name));
            if (!item.lore().isEmpty()) {
                List<Component> colored = new ArrayList<>(item.lore().size());
                for (String line : item.lore()) {
                    colored.add(Messages.toComponent(line));
                }
                meta.lore(colored);
            }
            if (item.icon().glowing()) {
                meta.addEnchant(Enchantment.UNBREAKING, 1, true);
                meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public static String color(String text) {
        return Messages.colorize(text);
    }

    Material accentGlass(int accent) {
        int nearest = 0;
        int nearestDist = Integer.MAX_VALUE;
        for (int i = 0; i < ACCENT_GLASS.length; i++) {
            int dist = colorDistance(accent, ACCENT_GLASS[i]);
            if (dist < nearestDist) {
                nearestDist = dist;
                nearest = i;
            }
        }
        return ACCENT_MATERIALS[nearest];
    }

    private static int colorDistance(int a, int b) {
        int dr = ((a >> 16) & 0xFF) - ((b >> 16) & 0xFF);
        int dg = ((a >> 8) & 0xFF) - ((b >> 8) & 0xFF);
        int db = (a & 0xFF) - (b & 0xFF);
        return dr * dr + dg * dg + db * db;
    }
}
