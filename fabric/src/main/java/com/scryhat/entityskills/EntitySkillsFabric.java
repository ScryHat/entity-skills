package com.scryhat.entityskills;

import net.fabricmc.api.ModInitializer;

public final class EntitySkillsFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        EntitySkills.initialize();
    }
}
