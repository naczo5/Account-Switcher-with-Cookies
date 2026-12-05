package the_fireplace.ias.mixin;

import net.minecraft.client.gui.screen.menu.TitleScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import the_fireplace.ias.utils.MenuIntegration;

/**
 * Title-screen hooks: the account-switcher widgets and their clicks. Matches
 * the Forge GUI-event hooks of the 1.8.9 build.
 *
 * <p>The signed-in account line is drawn by {@code ScreenMixin}'s
 * {@code render} hook, which {@code TitleScreen.render} reaches through
 * {@code super.render}.</p>
 */
@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin {

    @Inject(method = "init()V", at = @At("TAIL"))
    private void ias$addButtons(CallbackInfo ci) {
        MenuIntegration.addButtons((TitleScreen) (Object) this);
    }

    @Inject(method = "buttonClicked", at = @At("HEAD"), cancellable = true)
    private void ias$onButtonClicked(ButtonWidget button, CallbackInfo ci) {
        if (MenuIntegration.handleClick((TitleScreen) (Object) this, button)) {
            ci.cancel();
        }
    }
}
