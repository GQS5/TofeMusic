package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.messages.Messages;

public interface MenuView {
    String id();
    String parentId();
    MenuPage render(Messages messages, ViewRequest request);
}
