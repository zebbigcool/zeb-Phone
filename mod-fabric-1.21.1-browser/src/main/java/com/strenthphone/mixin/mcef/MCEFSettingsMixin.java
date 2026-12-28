package com.strenthphone.mixin.mcef;

import com.cinemamod.mcef.MCEFSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Ask websites for their phone layouts, unless the player has set their own user agent. */
@Mixin(value = MCEFSettings.class, remap = false)
public class MCEFSettingsMixin {
    @Inject(method = "getUserAgent", at = @At("RETURN"), cancellable = true, remap = false)
    private void strenthphone$phoneUserAgent(CallbackInfoReturnable<String> cir) {
        String set = cir.getReturnValue();
        if (set == null || set.equals("null")) {
            cir.setReturnValue("Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/116.0.0.0 Mobile Safari/537.36");
        }
    }
}
