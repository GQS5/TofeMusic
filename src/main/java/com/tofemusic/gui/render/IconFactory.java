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

/**
 * Turns a symbolic {@link Icon} into a real item. The material map is the one
 * place that decides how the GUI looks: every icon is a recognizable vanilla
 * item, and empty slots stay empty (no glass filler anywhere).
 */
public final class IconFactory {

    private static final Material FALLBACK = Material.PAPER;

    public IconFactory() {
    }

    Material materialFor(Icon icon) {
        return switch (icon.key()) {
            case "empty", "filler" -> Material.AIR;
            case "header" -> Material.NETHER_STAR;
            case "back" -> Material.ARROW;
            case "page" -> Material.PAPER;
            case "songs" -> Material.MUSIC_DISC_CAT;
            case "favorites", "favorite" -> Material.POPPY;
            case "statistics" -> Material.WRITTEN_BOOK;
            case "settings" -> Material.COMPARATOR;
            case "now-playing" -> Material.JUKEBOX;
            case "queue" -> Material.HOPPER;
            case "progress" -> Material.EXPERIENCE_BOTTLE;
            case "artist" -> Material.PAINTING;
            case "clock", "timer", "recent" -> Material.CLOCK;
            case "note" -> Material.NOTE_BLOCK;
            case "info" -> Material.BOOK;
            case "warning" -> Material.BELL;
            case "refresh" -> Material.AMETHYST_SHARD;
            case "repeat" -> Material.REPEATER;
            case "prev" -> Material.ARROW;
            case "next" -> Material.SPECTRAL_ARROW;
            case "audio" -> Material.JUKEBOX;
            case "playback" -> Material.REPEATER;
            case "appearance" -> Material.PAINTING;
            case "advanced" -> Material.REDSTONE;
            case "volume" -> Material.BELL;
            case "speed" -> Material.SUGAR;
            case "shuffle" -> Material.ENDER_PEARL;
            case "overlay" -> Material.ITEM_FRAME;
            case "overlay-style" -> Material.SPYGLASS;
            case "auto-resume" -> Material.COMPASS;
            case "auto-play" -> Material.HOPPER;
            case "actionbar" -> Material.OAK_SIGN;
            case "disco" -> Material.GLOWSTONE;
            case "unavailable" -> Material.BARRIER;
            case "pause" -> Material.GRAY_DYE;
            case "resume", "start" -> Material.LIME_DYE;
            case "stop" -> Material.RED_DYE;
            case "clear" -> Material.BUCKET;
            case "admin" -> Material.COMMAND_BLOCK;
            case "region" -> Material.GLOWSTONE;
            case "participants" -> Material.PLAYER_HEAD;
            case "playlist" -> Material.CHISELED_BOOKSHELF;
            case "mode" -> Material.OBSERVER;
            case "silent" -> Material.WHITE_WOOL;
            case "delete" -> Material.TNT;
            case "cancel" -> Material.ARROW;
            case "world" -> Material.GRASS_BLOCK;
            case "global" -> Material.FILLED_MAP;
            case "fade" -> Material.FEATHER;
            case "selection" -> Material.BLAZE_ROD;
            case "pos1" -> Material.LIGHT_WEIGHTED_PRESSURE_PLATE;
            case "pos2" -> Material.HEAVY_WEIGHTED_PRESSURE_PLATE;
            case "create" -> Material.EMERALD;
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
            default -> FALLBACK;
        };
    }

    public ItemStack create(MenuItem item) {
        Material material = materialFor(item.icon());
        ItemStack stack = new ItemStack(material, 1);
        if (material == Material.AIR) {
            return stack;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            String name = item.name() == null ? "" : item.name();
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
}
