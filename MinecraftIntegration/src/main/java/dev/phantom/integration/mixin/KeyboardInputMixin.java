package dev.phantom.integration.mixin;

import dev.phantom.integration.Hooks;
import net.minecraft.client.input.Input;
import net.minecraft.client.input.KeyboardInput;
import net.minecraft.util.PlayerInput;
import net.minecraft.util.math.Vec2f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin extends Input {
    /** Freecam: movement keys steer the camera, so the player body stands still. */
    @Inject(method = "tick", at = @At("TAIL"))
    private void phantom$freezeInput(CallbackInfo ci) {
        if (Hooks.activeFreecam() == null) return;
        this.playerInput = PlayerInput.DEFAULT;
        this.movementVector = Vec2f.ZERO;
    }
}
