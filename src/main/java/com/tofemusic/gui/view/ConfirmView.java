package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.IconRegistry;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.menu.TransportBar;
import com.tofemusic.messages.Messages;

import java.util.List;

/**
 * The generic confirmation screen reused for every destructive or commit action
 * (delete playlist, clear playlist, editor save/overwrite). Renders only what
 * the controller puts in {@link ConfirmData}: a title, a lore line, and
 * Confirm/Cancel labels. Confirm fires the pending action; Cancel (or Back)
 * abandons it without an API call.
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
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), messages.format("gui.confirm.breadcrumb"));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.CONFIRM)
                .breadcrumb(messages.format("gui.confirm.breadcrumb"))
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()))
                .content(List.of(illustration))
                .header(header)
                .slot(Slots.BACK, cancel, new MenuAction.Cancel())
                .primary(ok, new MenuAction.Confirm())
                .build();
    }
}
