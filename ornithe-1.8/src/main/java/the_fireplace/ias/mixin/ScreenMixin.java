package the_fireplace.ias.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import the_fireplace.ias.utils.MenuIntegration;

/**
 * Adds the account-switcher widgets to menus and intercepts their clicks. This
 * replaces the Forge {@code GuiScreenEvent.InitGuiEvent.Post} and
 * {@code ActionPerformedEvent} hooks.
 *
 * <p>Clicks are intercepted at {@code mouseClicked} (in addition to
 * {@code buttonClicked}) so custom title screens that override
 * {@code buttonClicked} without calling {@code super} still open IAS when our
 * injected buttons are clicked.</p>
 *
 * <p>The account status line is drawn at the tail of {@code render}. Vanilla
 * {@code TitleScreen} and {@code MultiplayerScreen} both call
 * {@code Screen.render} via {@code invokespecial}, so this single hook covers
 * them and custom main menus that call {@code super.render} as well.</p>
 */
@Mixin(Screen.class)
public abstract class ScreenMixin {

    /** Called when a screen is opened or resized: clears the widget list, then runs {@code init()}. */
    @Inject(method = "init(Lnet/minecraft/client/Minecraft;II)V", at = @At("TAIL"))
    private void ias$addButtonsOnOpen(Minecraft minecraft, int width, int height, CallbackInfo ci) {
        MenuIntegration.addButtons((Screen) (Object) this);
    }

    /** Fallback hook for screens that call {@code init()} directly. */
    @Inject(method = "init()V", at = @At("TAIL"))
    private void ias$addButtonsOnInit(CallbackInfo ci) {
        MenuIntegration.addButtons((Screen) (Object) this);
    }

    /** Draws the account status line / offline notice on main-menu screens. */
    @Inject(method = "render(IIF)V", at = @At("TAIL"))
    private void ias$renderOverlay(int mouseX, int mouseY, float delta, CallbackInfo ci) {
        MenuIntegration.renderOverlay((Screen) (Object) this);
    }

    @Inject(method = "mouseClicked(III)V", at = @At("HEAD"), cancellable = true)
    private void ias$onMouseClicked(int mouseX, int mouseY, int mouseButton, CallbackInfo ci) {
        if (MenuIntegration.handleMouseClick((Screen) (Object) this, mouseX, mouseY, mouseButton)) {
            ci.cancel();
        }
    }

    @Inject(method = "buttonClicked", at = @At("HEAD"), cancellable = true)
    private void ias$onButtonClicked(ButtonWidget button, CallbackInfo ci) {
        if (MenuIntegration.handleClick((Screen) (Object) this, button)) {
            ci.cancel();
        }
    }
}
