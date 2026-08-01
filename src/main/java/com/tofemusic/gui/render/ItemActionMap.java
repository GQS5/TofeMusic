package com.tofemusic.gui.render;

import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.MenuSlot;

import java.util.HashMap;
import java.util.Map;

public final class ItemActionMap {

    public Map<Integer, MenuAction> build(MenuPage page) {
        Map<Integer, MenuAction> actions = new HashMap<>();
        for (MenuSlot entry : page.slots()) {
            if (entry.hasAction()) {
                actions.put(entry.slot(), entry.action());
            }
        }
        return Map.copyOf(actions);
    }
}
