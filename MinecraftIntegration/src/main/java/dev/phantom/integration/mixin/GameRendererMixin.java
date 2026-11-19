package dev.phantom.integration.mixin;

import dev.phantom.integration.Hooks;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void phantom$zoom(Camera camera, float tickDelta, boolean changingFov, CallbackInfoReturnable<Float> cir) {
        float fov = cir.getReturnValueF();
        float out = (float) Hooks.modifyFov(fov);
        if (changingFov) Hooks.lastFov = out; // the world FOV, used to project 2D overlays
        if (out != fov) cir.setReturnValue(out);
    }
}
