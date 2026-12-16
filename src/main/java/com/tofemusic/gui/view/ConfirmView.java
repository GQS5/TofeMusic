package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.IconRegistry;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.messages.Messages;

import java.util.List;

/**
 * The generic confirmation screen reused for every destructive or commit action
 * (delete playlist, clear playlist, editor save/overwrite). Confirm fires the
 * pending action; Cancel (or Back) abandons it without an API call.
 */
public final class ConfirmView implements MenuView {

    private static final String ID = "confirm";
    private static final String PARENT_ID = "playlist";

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
        ConfirmData confirm = request.confirm();
        String title = confirm == null
                ? messages.format("gui.confirm.breadcrumb")
                : confirm.title();
        String confirmLabel = confirm == null
                ? messages.format("gui.confirm.confirm")
                : confirm.confirmLabel();
        String cancelLabel = confirm == null
                ? messages.format("gui.confirm.cancel")
                : confirm.cancelLabel();
        List<String> lore = confirm == null
                ? List.of(messages.format("gui.confirm.confirm.lore"))
                : confirm.lore();

        MenuItem illustration = new MenuItem(Icon.of(IconRegistry.WARNING), title, lore);
        MenuItem cancel = new MenuItem(Icon.of(IconRegistry.CANCEL), cancelLabel,
                List.of(messages.format("gui.confirm.cancel.lore")));
        MenuItem ok = new MenuItem(Icon.of(IconRegistry.CONFIRM), confirmLabel,
                List.of(messages.format("gui.confirm.confirm.lore")));

        return MenuFrame.titled(messages, request, ID, PARENT_ID, messages.format("gui.confirm.breadcrumb"))
                .state(PageState.CONFIRM)
                .center(illustration)
                .back(cancel, new MenuAction.Cancel())
                .primary(ok, new MenuAction.Confirm())
                .build();
    }
}
