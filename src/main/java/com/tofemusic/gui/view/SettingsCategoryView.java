package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.IconRegistry;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.messages.Messages;
import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.settings.SettingKey;

import java.util.ArrayList;
import java.util.List;

/**
 * One settings category: a row per setting with its current value.
 * Left-click advances, right-click reverses; there is no apply step.
 */
public final class SettingsCategoryView implements MenuView {

    private static final String ID = "settings-category";
    private static final String PARENT_ID = "settings";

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
        SettingsCategory category = data.category() == null ? SettingsCategory.AUDIO : data.category();
        String title = messages.format("gui.settings.category.breadcrumb",
                "category", messages.format(category.titleKey()));
        PlayerSettings settings = data.settings();

        MenuPage.Builder builder = MenuFrame.titled(messages, request, ID, PARENT_ID, title)
                .state(PageState.CONTENT)
                .back(MenuFrame.backItem(messages));
        List<SettingKey> keys = new ArrayList<>(category.keys());
        for (int i = 0; i < keys.size(); i++) {
            SettingKey key = keys.get(i);
            builder.slot(Slots.cardSlot(i), SettingsFormat.row(messages, settings, key),
                    new MenuAction.NextSetting(key.name()));
        }
        return builder.build();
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
