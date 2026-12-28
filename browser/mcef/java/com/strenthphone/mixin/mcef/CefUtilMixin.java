package com.strenthphone.mixin.mcef;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * MCEF starts Chromium with web security switched off, which would let any page read other
 * sites' data, including signed-in accounts. Swap that switch for a harmless one.
 */
@Mixin(targets = "com.cinemamod.mcef.CefUtil", remap = false)
public class CefUtilMixin {
    @ModifyConstant(method = "init", constant = @Constant(stringValue = "--disable-web-security"), remap = false)
    private static String strenthphone$keepWebSecurity(String original) {
        return "--no-first-run";
    }
}
