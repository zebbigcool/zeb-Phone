package com.strenthphone.mixin.rinku;

import de.keksuccino.rinku.RinkuSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Rinku switches Chromium's web security off by default, which would let any page read other
 * sites' data, including signed-in accounts; keep it on. Also identify as desktop Chrome so
 * sites answer to the mouse wheel and arrow keys, unless the player chose a user agent.
 */
@Mixin(value = RinkuSettings.class, remap = false)
public class RinkuSettingsMixin {
    @Inject(method = "isDisableWebSecurity", at = @At("HEAD"), cancellable = true, remap = false)
    private void strenthphone$keepWebSecurity(CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(false);
    }

    @Inject(method = "getUserAgent", at = @At("RETURN"), cancellable = true, remap = false)
    private void strenthphone$chromeUserAgent(CallbackInfoReturnable<String> cir) {
        String set = cir.getReturnValue();
        if (set == null || set.isBlank() || set.equals("null")) {
            cir.setReturnValue("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/151.0.0.0 Safari/537.36");
        }
    }
}
