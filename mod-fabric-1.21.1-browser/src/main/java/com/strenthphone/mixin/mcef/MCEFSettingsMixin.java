package com.strenthphone.mixin.mcef;

import com.cinemamod.mcef.MCEFSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Identify as desktop Chrome, unless the player has set their own user agent. Phone layouts
 * expect finger swipes; desktop layouts answer to the mouse wheel and arrow keys.
 */
@Mixin(value = MCEFSettings.class, remap = false)
public class MCEFSettingsMixin {
    @Inject(method = "getUserAgent", at = @At("RETURN"), cancellable = true, remap = false)
    private void strenthphone$chromeUserAgent(CallbackInfoReturnable<String> cir) {
        String set = cir.getReturnValue();
        if (set == null || set.equals("null")) {
            cir.setReturnValue("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/116.0.0.0 Safari/537.36");
        }
    }
}
