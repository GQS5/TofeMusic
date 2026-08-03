package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.IconRegistry;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Paging;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.menu.TransportBar;
import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.settings.SettingKey;
import com.tofemusic.messages.Messages;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Settings menu: the player's per-player control center. Every row is a
 * setting with its current value; left-click advances to the next value,
 * right-click moves to the previous value (booleans toggle either way), and
 * the change is applied, persisted and the menu re-rendered by the controller
 * — there is no Apply button. Section headers (Playback / Overlay / Player /
 * GUI) are informational and have no action. The grid is a fixed 12 per page,
 * so the old page-size row is gone.
 */
public final class SettingsView implements MenuView {

    private static final String ID = "settings";
    private static final String PARENT_ID = "main";

    private record SettingEntry(MenuItem item, SettingKey key) {
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String parentId() {
        return PARENT_ID;
    }

    @Override
    public MenuPage render(Messages messages, ViewRequest request) {
        SettingsData data = request.settings() == null ? SettingsData.empty() : request.settings();
        if (data.hasError()) {
            return errorPage(messages, request, data.error());
        }
        if (data.isLoading()) {
            return loadingPage(messages, request);
        }
        return contentPage(messages, request, data);
    }

    private MenuPage contentPage(Messages messages, ViewRequest request, SettingsData data) {
        PlayerSettings s = data.settings();
        List<SettingEntry> entries = new ArrayList<>();

        entries.add(new SettingEntry(section(messages, "gui.settings.section.audio", IconRegistry.AUDIO,
                "gui.settings.section.audio.lore"), null));
        addSetting(entries, messages, "gui.settings.volume", percentValue(messages, s.volume()),
                "gui.settings.volume.lore", SettingKey.VOLUME);

        entries.add(new SettingEntry(section(messages, "gui.settings.section.playback", IconRegistry.PLAYBACK,
                "gui.settings.section.playback.lore"), null));
        addSetting(entries, messages, "gui.settings.speed", speedValue(messages, s),
                "gui.settings.speed.lore", SettingKey.SPEED);
        addSetting(entries, messages, "gui.settings.repeat", repeatValue(messages, s),
                "gui.settings.repeat.lore", SettingKey.REPEAT);
        addSetting(entries, messages, "gui.settings.shuffle", onOff(messages, s.shuffle()),
                "gui.settings.shuffle.lore", SettingKey.SHUFFLE);

        entries.add(new SettingEntry(section(messages, "gui.settings.section.appearance", IconRegistry.APPEARANCE,
                "gui.settings.section.appearance.lore"), null));
        addSetting(entries, messages, "gui.settings.overlay-enabled",
                onOff(messages, s.overlayEnabled()), "gui.settings.overlay-enabled.lore",
                SettingKey.OVERLAY_ENABLED);
        addSetting(entries, messages, "gui.settings.overlay-style", styleValue(messages, s),
                "gui.settings.overlay-style.lore", SettingKey.OVERLAY_STYLE);

        entries.add(new SettingEntry(section(messages, "gui.settings.section.accessibility", IconRegistry.ACCESSIBILITY,
                "gui.settings.section.accessibility.lore"), null));
        addSetting(entries, messages, "gui.settings.auto-resume",
                onOff(messages, s.autoResume()), "gui.settings.auto-resume.lore", SettingKey.AUTO_RESUME);

        entries.add(new SettingEntry(section(messages, "gui.settings.section.notifications", IconRegistry.NOTIFICATIONS,
                "gui.settings.section.notifications.lore"), null));
        addSetting(entries, messages, "gui.settings.action-bar",
                onOff(messages, s.actionBarEnabled()), "gui.settings.action-bar.lore",
                SettingKey.ACTION_BAR);

        entries.add(new SettingEntry(section(messages, "gui.settings.section.advanced", IconRegistry.ADVANCED,
                "gui.settings.section.advanced.lore"), null));
        addSetting(entries, messages, "gui.settings.auto-play-next",
                onOff(messages, s.autoPlayNext()), "gui.settings.auto-play-next.lore",
                SettingKey.AUTO_PLAY_NEXT);

        entries.add(new SettingEntry(section(messages, "gui.settings.section.developer", IconRegistry.DEVELOPER,
                "gui.settings.section.developer.lore"), null));
        addSetting(entries, messages, "gui.settings.page-size", String.valueOf(s.pageSize()),
                "gui.settings.page-size.lore", SettingKey.PAGE_SIZE);

        Paging.PageSlice<SettingEntry> slice = Paging.slice(entries, request.page(), Slots.PAGE_SIZE);

        MenuItem back = new MenuItem(Icon.of(IconRegistry.BACK), messages.format("gui.nav.back"),
                List.of(messages.format("gui.nav.back.lore")));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), messages.format("gui.settings.breadcrumb"));
        MenuItem hint = new MenuItem(Icon.of(IconRegistry.INFO), messages.format("gui.settings.hint"),
                List.of(messages.format("gui.settings.hint.lore")));
        MenuItem prev = MenuItem.of(Icon.of(IconRegistry.PREV), messages.format("gui.nav.prev-page"));
        MenuItem indicator = MenuItem.of(Icon.of(IconRegistry.PAGE), messages.format("gui.nav.page", "page",
                String.valueOf(slice.page()), "pages", String.valueOf(slice.pages())));
        MenuItem next = MenuItem.of(Icon.of(IconRegistry.NEXT), messages.format("gui.nav.next-page"));

        MenuPage.Builder builder = new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.CONTENT)
                .breadcrumb(messages.format("gui.settings.breadcrumb"))
                .accent(request.accentArgb())
                .page(slice.page())
                .pages(slice.pages())
                .bar(TransportBar.build(messages, request.transport()))
                .header(header)
                .back(back)
                .paging(prev, indicator, next)
                .context(0, hint);
        for (int i = 0; i < slice.items().size(); i++) {
            SettingEntry entry = slice.items().get(i);
            int slot = Slots.cardSlot(i);
            if (entry.key() == null) {
                builder.slot(slot, entry.item());
            } else {
                builder.slot(slot, entry.item(), new MenuAction.NextSetting(entry.key().name()));
            }
        }
        return builder.build();
    }

    private MenuPage loadingPage(Messages messages, ViewRequest request) {
        MenuItem loading = new MenuItem(Icon.of(IconRegistry.NOTE), messages.format("gui.loading"),
                List.of(messages.format("gui.settings.loading.lore")));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), messages.format("gui.settings.breadcrumb"));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.LOADING)
                .breadcrumb(messages.format("gui.settings.breadcrumb"))
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()))
                .content(List.of(loading))
                .header(header)
                .back(backItem(messages))
                .build();
    }

    private MenuPage errorPage(Messages messages, ViewRequest request, String reason) {
        MenuItem error = new MenuItem(Icon.of(IconRegistry.CLOSE), messages.format("gui.settings.error"),
                List.of(messages.format("gui.settings.error.lore", "reason", reason)));
        MenuItem retry = MenuItem.of(Icon.of(IconRegistry.REFRESH), messages.format("gui.error.retry"));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), messages.format("gui.settings.breadcrumb"));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.ERROR)
                .breadcrumb(messages.format("gui.settings.breadcrumb"))
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()))
                .content(List.of(error))
                .header(header)
                .back(backItem(messages))
                .primary(retry, new MenuAction.Refresh())
                .build();
    }

    private static void addSetting(List<SettingEntry> entries, Messages messages,
                                   String labelKey, String value, String loreKey, SettingKey key) {
        entries.add(new SettingEntry(settingRow(messages, labelKey, value, loreKey, key), key));
    }

    private static MenuItem section(Messages messages, String sectionKey, String iconKey, String loreKey) {
        return new MenuItem(Icon.of(iconKey), messages.format(sectionKey),
                List.of(messages.format(loreKey)));
    }

    private static MenuItem settingRow(Messages messages, String labelKey, String value, String loreKey,
                                       SettingKey key) {
        List<String> lore = new ArrayList<>();
        lore.add(messages.format(loreKey));
        return new MenuItem(Icon.of(iconFor(key)), messages.format(labelKey) + " "
                + messages.format("gui.value.highlight", "value", value), lore);
    }

    private static String percentValue(Messages messages, int value) {
        return messages.format("gui.value.percent", "value", String.valueOf(value));
    }

    private static String speedValue(Messages messages, PlayerSettings s) {
        return messages.format("gui.value.speed", "value", String.valueOf(s.playbackSpeed()));
    }

    private static String repeatValue(Messages messages, PlayerSettings s) {
        String key = "gui.settings.repeat.mode." + s.repeatMode().name().toLowerCase(Locale.ROOT);
        return messages.format(key);
    }

    private static String styleValue(Messages messages, PlayerSettings s) {
        return switch (s.overlayStyle()) {
            case ACTIONBAR -> messages.format("gui.value.actionbar");
            case BOSSBAR -> messages.format("gui.value.bossbar");
            case OFF -> messages.format("gui.value.off");
        };
    }

    private static String onOff(Messages messages, boolean value) {
        return messages.format(value ? "gui.value.on" : "gui.value.off");
    }

    private static String iconFor(SettingKey key) {
        return switch (key) {
            case VOLUME -> IconRegistry.VOLUME;
            case SPEED -> IconRegistry.SPEED;
            case REPEAT -> IconRegistry.REPEAT;
            case SHUFFLE -> IconRegistry.SHUFFLE;
            case OVERLAY_ENABLED -> IconRegistry.OVERLAY;
            case OVERLAY_STYLE -> IconRegistry.OVERLAY_STYLE;
            case AUTO_RESUME -> IconRegistry.AUTO_RESUME;
            case AUTO_PLAY_NEXT -> IconRegistry.AUTO_PLAY;
            case PAGE_SIZE -> IconRegistry.PAGE;
            case ACTION_BAR -> IconRegistry.ACTION_BAR;
        };
    }

    private static MenuItem backItem(Messages messages) {
        return new MenuItem(Icon.of(IconRegistry.BACK), messages.format("gui.nav.back"),
                List.of(messages.format("gui.nav.back.lore")));
    }

}
