package the_fireplace.ias.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import the_fireplace.ias.IAS;
import the_fireplace.ias.input.OpenKeyInput;

/**
 * Client tick and initialization hooks. Replaces the Forge
 * {@code TickEvent.ClientTickEvent} listener and the {@code postInit} skin cache
 * warm-up of the 1.8.9 build.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {

    @Inject(method = "tick()V", at = @At("TAIL"))
    private void ias$handleOpenKey(CallbackInfo ci) {
        OpenKeyInput.tick((Minecraft) (Object) this);
    }

    @Inject(method = "init()V", at = @At("TAIL"))
    private void ias$cacheSkins(CallbackInfo ci) {
        IAS.ensureInitialized((Minecraft) (Object) this);
        IAS.cacheSkins();
    }
}
