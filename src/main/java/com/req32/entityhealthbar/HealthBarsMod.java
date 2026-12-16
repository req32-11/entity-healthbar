package com.req32.entityhealthbar;

import net.neoforged.fml.common.Mod;

@Mod(HealthBarsMod.MODID)
public final class HealthBarsMod {

    public static final String MODID = "entityhealthbar";

    public HealthBarsMod() {
        // Rendering is handled entirely in HealthBarRenderer on the client only.
    }
}
