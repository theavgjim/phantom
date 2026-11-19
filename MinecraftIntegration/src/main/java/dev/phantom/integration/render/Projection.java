package dev.phantom.integration.render;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector4f;

/**
 * World -> GUI projection for 2D overlays (nametags, distance labels), rebuilt each frame from the
 * camera rotation and the current field of view (captured by GameRendererMixin).
 */
public final class Projection {
    private final Matrix4f view = new Matrix4f();
    private final Matrix4f proj = new Matrix4f();
    private final Vector4f tmp = new Vector4f();
    private double cx, cy, cz;
    private boolean valid;

    public void capture(Camera camera, float fov) {
        var mc = MinecraftClient.getInstance();
        view.identity().rotation(camera.getRotation().conjugate(new Quaternionf()));
        proj.set(mc.gameRenderer.getBasicProjectionMatrix(fov));
        var pos = camera.getCameraPos();
        cx = pos.x;
        cy = pos.y;
        cz = pos.z;
        valid = true;
    }

    public void invalidate() {
        valid = false;
    }

    public boolean isValid() {
        return valid;
    }

    /** Projects a world position into scaled GUI coordinates. Returns false if behind the camera. */
    public boolean project(double x, double y, double z, float[] out) {
        if (!valid) return false;
        tmp.set((float) (x - cx), (float) (y - cy), (float) (z - cz), 1f);
        tmp.mul(view);
        tmp.mul(proj);
        boolean inFront = tmp.w > 0.0001f;
        float w = Math.abs(tmp.w) < 0.0001f ? 0.0001f : Math.abs(tmp.w);
        var window = MinecraftClient.getInstance().getWindow();
        out[0] = (tmp.x / w * 0.5f + 0.5f) * window.getScaledWidth();
        out[1] = (1f - (tmp.y / w * 0.5f + 0.5f)) * window.getScaledHeight();
        return inFront;
    }

    public double distanceToCamera(double x, double y, double z) {
        double dx = x - cx, dy = y - cy, dz = z - cz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
