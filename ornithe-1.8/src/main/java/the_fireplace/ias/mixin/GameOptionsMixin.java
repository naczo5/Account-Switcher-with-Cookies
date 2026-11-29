package the_fireplace.ias.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.options.GameOptions;
import net.minecraft.client.options.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import the_fireplace.ias.input.IASKeyBindings;

import java.io.File;
import java.util.Arrays;

/**
 * Registers the account-switcher keybind in the option key list. 1.8.9
 * {@code GameOptions} only saves and restores {@code key_<name>} options for
 * bindings inside {@code keyBindings}, so the binding has to be appended here,
 * before the saved options are loaded.
 */
@Mixin(GameOptions.class)
public abstract class GameOptionsMixin {

    @Inject(
            method = "<init>(Lnet/minecraft/client/Minecraft;Ljava/io/File;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/options/GameOptions;load()V", shift = At.Shift.BEFORE)
    )
    private void ias$registerKeyBinding(Minecraft minecraft, File file, CallbackInfo ci) {
        GameOptions options = (GameOptions) (Object) this;
        KeyBinding[] keys = options.keyBindings;
        if (keys == null) {
            return;
        }
        for (KeyBinding key : keys) {
            if (key == IASKeyBindings.OPEN) {
                return;
            }
        }
        KeyBinding[] withIas = Arrays.copyOf(keys, keys.length + 1);
        withIas[keys.length] = IASKeyBindings.OPEN;
        options.keyBindings = withIas;
    }
}
