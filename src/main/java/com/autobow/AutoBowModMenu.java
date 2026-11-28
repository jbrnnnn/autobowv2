package com.autobow;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/** Tombol "Configure" di Mod Menu membuka GUI Auto Bow. */
public class AutoBowModMenu implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return AutoBowScreen::new;
    }
}
