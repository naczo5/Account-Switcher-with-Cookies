package the_fireplace.ias.mixin;

import net.minecraft.client.gui.screen.menu.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import the_fireplace.ias.utils.MenuIntegration;

/**
 * Multiplayer-screen hooks: the account-switcher widget and its click. Matches
 * the Forge GUI-event hooks of the 1.8.9 build.
 *
 * <p>The offline-mode warning is drawn by {@code ScreenMixin}'s {@code render}
 * hook, which {@code MultiplayerScreen.render} reaches through
 * {@code super.render}.</p>
 */
@Mixin(MultiplayerScreen.class)
public abstract class MultiplayerScreenMixin {

    @Inject(method = "init()V", at = @At("TAIL"))
    private void ias$addButtons(CallbackInfo ci) {
        MenuIntegration.addButtons((MultiplayerScreen) (Object) this);
    }

    @Inject(method = "buttonClicked", at = @At("HEAD"), cancellable = true)
    private void ias$onButtonClicked(ButtonWidget button, CallbackInfo ci) {
        if (MenuIntegration.handleClick((MultiplayerScreen) (Object) this, button)) {
            ci.cancel();
        }
    }
}
