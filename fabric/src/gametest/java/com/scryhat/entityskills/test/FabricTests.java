package com.scryhat.entityskills.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

public class FabricTests {
    @GameTest(padding = 18)
    public void fireball(GameTestHelper helper) { Scenarios.fireball(helper); }

    @GameTest(padding = 18)
    public void sweep(GameTestHelper helper) { Scenarios.sweep(helper); }

    @GameTest(padding = 18)
    public void areas(GameTestHelper helper) { Scenarios.areas(helper); }
}
