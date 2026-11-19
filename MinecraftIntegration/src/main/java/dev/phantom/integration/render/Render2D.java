package dev.phantom.integration.render;

import dev.phantom.integration.util.Colors;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.ScreenRect;
import net.minecraft.client.gui.render.state.SimpleGuiElementRenderState;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.texture.TextureSetup;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;

/**
 * GUI-space primitives with float precision: rounded rectangles, circles and gradients.
 *
 * <p>Minecraft 1.21.6+ collects GUI draws as render states. Each shape here becomes one
 * {@link SimpleGuiElementRenderState} built from quads (triangles are degenerate quads) on the
 * vanilla GUI pipeline, so it batches and layers exactly like vanilla fills.</p>
 */
public final class Render2D {
    private Render2D() {
    }

    // ------------------------------------------------------------------ shape submission

    /** Accumulates quads (4 vertices each) for a single render state. */
    private static final class Shape {
        float[] xy = new float[64];
        int[] col = new int[32];
        int quads;
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;

        void quad(float x0, float y0, int c0, float x1, float y1, int c1, float x2, float y2, int c2, float x3, float y3, int c3) {
            if ((quads + 1) * 8 > xy.length) {
                xy = java.util.Arrays.copyOf(xy, xy.length * 2);
                col = java.util.Arrays.copyOf(col, col.length * 2);
            }
            int i = quads * 8, j = quads * 4;
            xy[i] = x0; xy[i + 1] = y0; xy[i + 2] = x1; xy[i + 3] = y1;
            xy[i + 4] = x2; xy[i + 5] = y2; xy[i + 6] = x3; xy[i + 7] = y3;
            col[j] = c0; col[j + 1] = c1; col[j + 2] = c2; col[j + 3] = c3;
            quads++;
            for (int k = 0; k < 8; k += 2) {
                minX = Math.min(minX, xy[i + k]);
                maxX = Math.max(maxX, xy[i + k]);
                minY = Math.min(minY, xy[i + k + 1]);
                maxY = Math.max(maxY, xy[i + k + 1]);
            }
        }

        /** Any winding: the GUI pipeline culls back faces, so triangles are emitted in vanilla's (CCW) order. */
        void triangle(float x0, float y0, int c0, float x1, float y1, int c1, float x2, float y2, int c2) {
            float cross = (x1 - x0) * (y2 - y0) - (y1 - y0) * (x2 - x0);
            if (cross > 0) quad(x0, y0, c0, x2, y2, c2, x1, y1, c1, x1, y1, c1);
            else quad(x0, y0, c0, x1, y1, c1, x2, y2, c2, x2, y2, c2);
        }

        void submit(DrawContext ctx) {
            if (quads == 0) return;
            Matrix3x2f pose = new Matrix3x2f(ctx.getMatrices());
            ScreenRect scissor = ctx.scissorStack.peekLast();
            Vector2f a = pose.transformPosition(minX, minY, new Vector2f());
            Vector2f b = pose.transformPosition(maxX, maxY, new Vector2f());
            int bx = (int) Math.floor(Math.min(a.x, b.x)), by = (int) Math.floor(Math.min(a.y, b.y));
            ScreenRect bounds = new ScreenRect(bx, by, (int) Math.ceil(Math.max(a.x, b.x)) - bx + 1, (int) Math.ceil(Math.max(a.y, b.y)) - by + 1);
            if (scissor != null) bounds = bounds.intersection(scissor);
            if (bounds == null) return;
            ctx.state.addSimpleElement(new State(pose, xy, col, quads, scissor, bounds));
        }
    }

    private record State(Matrix3x2f pose, float[] xy, int[] col, int quads, ScreenRect scissorArea, ScreenRect bounds)
            implements SimpleGuiElementRenderState {
        @Override
        public void setupVertices(VertexConsumer v) {
            for (int q = 0; q < quads; q++) {
                int i = q * 8, j = q * 4;
                for (int k = 0; k < 4; k++) v.vertex(pose, xy[i + k * 2], xy[i + k * 2 + 1]).color(col[j + k]);
            }
        }

        @Override
        public com.mojang.blaze3d.pipeline.RenderPipeline pipeline() {
            return RenderPipelines.GUI;
        }

        @Override
        public TextureSetup textureSetup() {
            return TextureSetup.empty();
        }
    }

    /** No-op kept for call-site compatibility: 1.21.11 orders GUI draws itself. */
    public static void flush(DrawContext ctx) {
    }

    /** Starts a new GUI layer so later shapes (popups, tooltips) draw above earlier text. */
    public static void newLayer(DrawContext ctx) {
        ctx.state.goUpLayer();
    }

    // ------------------------------------------------------------------ primitives

    public static void rect(DrawContext ctx, float x, float y, float w, float h, int color) {
        gradientH(ctx, x, y, w, h, color, color);
    }

    public static void gradientH(DrawContext ctx, float x, float y, float w, float h, int left, int right) {
        if (w <= 0 || h <= 0 || (Colors.alpha(left) == 0 && Colors.alpha(right) == 0)) return;
        Shape s = new Shape();
        s.quad(x, y, left, x, y + h, left, x + w, y + h, right, x + w, y, right);
        s.submit(ctx);
    }

    public static void roundedRect(DrawContext ctx, float x, float y, float w, float h, float r, int color) {
        roundedRect(ctx, x, y, w, h, r, color, color);
    }

    /** Rounded rectangle with a horizontal colour gradient (triangle fan around the centre). */
    public static void roundedRect(DrawContext ctx, float x, float y, float w, float h, float r, int left, int right) {
        if (w <= 0 || h <= 0 || (Colors.alpha(left) == 0 && Colors.alpha(right) == 0)) return;
        r = Math.max(0, Math.min(r, Math.min(w, h) / 2f));
        if (r < 0.5f) {
            gradientH(ctx, x, y, w, h, left, right);
            return;
        }
        int seg = Math.max(4, Math.min(16, (int) (r * 1.5f)));
        int n = (seg + 1) * 4;
        float[] px = new float[n], py = new float[n];
        int k = 0;
        float[][] corners = {{x + w - r, y + r, -90}, {x + w - r, y + h - r, 0}, {x + r, y + h - r, 90}, {x + r, y + r, 180}};
        for (float[] c : corners) {
            for (int i = 0; i <= seg; i++) {
                double a = Math.toRadians(c[2] + 90.0 * i / seg);
                px[k] = c[0] + (float) Math.cos(a) * r;
                py[k] = c[1] + (float) Math.sin(a) * r;
                k++;
            }
        }
        float cx = x + w / 2f, cy = y + h / 2f;
        int cc = Colors.lerp(left, right, 0.5f);
        Shape s = new Shape();
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            s.triangle(cx, cy, cc, px[i], py[i], Colors.lerp(left, right, (px[i] - x) / w),
                    px[j], py[j], Colors.lerp(left, right, (px[j] - x) / w));
        }
        s.submit(ctx);
    }

    /** Outline drawn as a slightly larger rounded rect behind the fill; call before the fill. */
    public static void roundedOutline(DrawContext ctx, float x, float y, float w, float h, float r, float thickness, int color) {
        roundedRect(ctx, x - thickness, y - thickness, w + thickness * 2, h + thickness * 2, r + thickness, color);
    }

    public static void circle(DrawContext ctx, float cx, float cy, float radius, int color) {
        if (Colors.alpha(color) == 0 || radius <= 0) return;
        int seg = Math.max(8, Math.min(32, (int) (radius * 3)));
        Shape s = new Shape();
        for (int i = 0; i < seg; i++) {
            double a0 = Math.PI * 2 * i / seg, a1 = Math.PI * 2 * (i + 1) / seg;
            s.triangle(cx, cy, color, cx + (float) Math.cos(a0) * radius, cy + (float) Math.sin(a0) * radius, color,
                    cx + (float) Math.cos(a1) * radius, cy + (float) Math.sin(a1) * radius, color);
        }
        s.submit(ctx);
    }

    // ------------------------------------------------------------------ text

    public static TextRenderer font() {
        return MinecraftClient.getInstance().textRenderer;
    }

    public static int width(String s) {
        return font().getWidth(s);
    }

    public static void text(DrawContext ctx, String s, float x, float y, int color, boolean shadow) {
        if (Colors.alpha(color) < 8 || s.isEmpty()) return;
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        float fx = x - ix, fy = y - iy;
        if (fx != 0 || fy != 0) {
            ctx.getMatrices().pushMatrix();
            ctx.getMatrices().translate(fx, fy);
            ctx.drawText(font(), s, ix, iy, color, shadow);
            ctx.getMatrices().popMatrix();
        } else {
            ctx.drawText(font(), s, ix, iy, color, shadow);
        }
    }

    public static void text(DrawContext ctx, String s, float x, float y, int color, boolean shadow, float scale) {
        if (scale == 1f) {
            text(ctx, s, x, y, color, shadow);
            return;
        }
        ctx.getMatrices().pushMatrix();
        ctx.getMatrices().translate(x, y);
        ctx.getMatrices().scale(scale, scale);
        text(ctx, s, 0, 0, color, shadow);
        ctx.getMatrices().popMatrix();
    }

    public static void centeredText(DrawContext ctx, String s, float cx, float y, int color, boolean shadow) {
        text(ctx, s, cx - width(s) / 2f, y, color, shadow);
    }

    public static String trim(String s, int maxWidth) {
        if (width(s) <= maxWidth) return s;
        String ell = "...";
        return font().trimToWidth(s, Math.max(0, maxWidth - width(ell))) + ell;
    }
}
