package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.IconRegistry;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.messages.Messages;
import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.settings.SettingKey;

import java.util.ArrayList;
import java.util.List;

/**
 * The Settings hub: one card per category with a live summary of its values.
 * Opening a card leads to {@link SettingsCategoryView}; every setting lives on
 * exactly one category page.
 */
public final class SettingsView implements MenuView {

    private static final String ID = "settings";
    private static final String PARENT_ID = "main";
    private static final int COLUMNS = 4;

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
        MenuPage.Builder builder = MenuFrame.titled(messages, request, ID, PARENT_ID,
                        messages.format("gui.settings.breadcrumb"))
                .state(PageState.CONTENT)
                .back(MenuFrame.backItem(messages));

        PlayerSettings settings = data.settings();
        List<SettingsCategory> categories = List.of(SettingsCategory.values());
        List<Integer> slots = MenuFrame.centeredGrid(categories.size(), COLUMNS);
        for (int i = 0; i < categories.size(); i++) {
            SettingsCategory category = categories.get(i);
            builder.slot(com.tofemusic.gui.menu.Slots.cardSlot(slots.get(i)),
                    categoryCard(messages, settings, category),
                    new MenuAction.OpenSettingsCategory(category.id()));
        }
        return builder.build();
    }

    private static MenuItem categoryCard(Messages messages, PlayerSettings settings,
                                         SettingsCategory category) {
        List<String> lore = new ArrayList<>();
        lore.add(messages.format(category.loreKey()));
        for (SettingKey key : category.keys()) {
            lore.add(messages.format("gui.settings.category.value",
                    "setting", SettingsFormat.label(messages, key),
                    "value", SettingsFormat.value(messages, settings, key)));
        }
        lore.add(messages.format("gui.settings.category.open"));
        return new MenuItem(Icon.of(category.iconKey()), messages.format(category.titleKey()), lore);
    }

    private MenuPage loadingPage(Messages messages, ViewRequest request) {
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.LOADING,
                messages.format("gui.settings.breadcrumb"),
                MenuFrame.loadingCard(messages, "gui.settings.loading.lore"),
                MenuFrame.backItem(messages), new MenuAction.Back(), null, null);
    }

    private MenuPage errorPage(Messages messages, ViewRequest request, String reason) {
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.ERROR,
                messages.format("gui.settings.breadcrumb"),
                MenuFrame.errorCard(messages, "gui.settings.error", reason),
                MenuFrame.backItem(messages), new MenuAction.Back(),
                MenuFrame.retryItem(messages), new MenuAction.Refresh());
    }
}
