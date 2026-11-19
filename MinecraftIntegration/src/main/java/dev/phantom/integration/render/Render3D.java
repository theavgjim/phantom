package dev.phantom.integration.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderSetup;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

/**
 * Batched, see-through world shapes for 1.21.11's render pipeline. Two custom pipelines (lines and
 * translucent quads) with depth testing off; all modules' shapes are collected into one buffer per
 * layer and drawn once per frame. Vertices are camera relative for float precision.
 */
public final class Render3D implements AutoCloseable {
    private static final RenderPipeline LINES_PIPELINE = RenderPipeline.builder(RenderPipelines.RENDERTYPE_LINES_SNIPPET)
            .withLocation(Identifier.of("phantom", "pipeline/xray_lines"))
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .build();
    private static final RenderPipeline FILL_PIPELINE = RenderPipeline.builder(RenderPipelines.POSITION_COLOR_SNIPPET)
            .withLocation(Identifier.of("phantom", "pipeline/xray_fill"))
            .withVertexFormat(VertexFormats.POSITION_COLOR, VertexFormat.DrawMode.QUADS)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .build();
    private static final RenderLayer LINES = RenderLayer.of("phantom_xray_lines",
            RenderSetup.builder(LINES_PIPELINE).translucent().expectedBufferSize(1 << 16).build());
    private static final RenderLayer FILL = RenderLayer.of("phantom_xray_fill",
            RenderSetup.builder(FILL_PIPELINE).translucent().expectedBufferSize(1 << 16).build());

    private final BufferAllocator allocator = new BufferAllocator(1 << 18);
    private final VertexConsumerProvider.Immediate buffers = VertexConsumerProvider.immediate(allocator);
    private MatrixStack.Entry entry;
    private double cx, cy, cz;
    private float lineWidth = 1.5f;
    private boolean used;
    private boolean closed;

    public void begin(MatrixStack matrices, Vec3d camera) {
        this.entry = matrices.peek();
        this.cx = camera.x;
        this.cy = camera.y;
        this.cz = camera.z;
        this.used = false;
    }

    public void setLineWidth(float w) {
        this.lineWidth = Math.max(1f, Math.min(5f, w));
    }

    private void vertexLine(VertexConsumer v, float x1, float y1, float z1, float x2, float y2, float z2, int c1, int c2) {
        float nx = x2 - x1, ny = y2 - y1, nz = z2 - z1;
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len < 1e-6f) return;
        nx /= len;
        ny /= len;
        nz /= len;
        v.vertex(entry, x1, y1, z1).color(c1).normal(entry, nx, ny, nz).lineWidth(lineWidth);
        v.vertex(entry, x2, y2, z2).color(c2).normal(entry, nx, ny, nz).lineWidth(lineWidth);
        used = true;
    }

    public void line(double x1, double y1, double z1, double x2, double y2, double z2, int color) {
        vertexLine(buffers.getBuffer(LINES), (float) (x1 - cx), (float) (y1 - cy), (float) (z1 - cz),
                (float) (x2 - cx), (float) (y2 - cy), (float) (z2 - cz), color, color);
    }

    /** Line whose start is relative to the camera (e.g. just in front of the crosshair). */
    public void lineFromCamera(Vec3d startRelative, double x2, double y2, double z2, int startColor, int endColor) {
        vertexLine(buffers.getBuffer(LINES), (float) startRelative.x, (float) startRelative.y, (float) startRelative.z,
                (float) (x2 - cx), (float) (y2 - cy), (float) (z2 - cz), startColor, endColor);
    }

    public void box(Box box, int color) {
        double x1 = box.minX, y1 = box.minY, z1 = box.minZ, x2 = box.maxX, y2 = box.maxY, z2 = box.maxZ;
        line(x1, y1, z1, x2, y1, z1, color);
        line(x2, y1, z1, x2, y1, z2, color);
        line(x2, y1, z2, x1, y1, z2, color);
        line(x1, y1, z2, x1, y1, z1, color);
        line(x1, y2, z1, x2, y2, z1, color);
        line(x2, y2, z1, x2, y2, z2, color);
        line(x2, y2, z2, x1, y2, z2, color);
        line(x1, y2, z2, x1, y2, z1, color);
        line(x1, y1, z1, x1, y2, z1, color);
        line(x2, y1, z1, x2, y2, z1, color);
        line(x2, y1, z2, x2, y2, z2, color);
        line(x1, y1, z2, x1, y2, z2, color);
    }

    public void filledBox(Box box, int color) {
        VertexConsumer b = buffers.getBuffer(FILL);
        float x1 = (float) (box.minX - cx), y1 = (float) (box.minY - cy), z1 = (float) (box.minZ - cz);
        float x2 = (float) (box.maxX - cx), y2 = (float) (box.maxY - cy), z2 = (float) (box.maxZ - cz);
        quad(b, x1, y1, z1, x2, y1, z1, x2, y1, z2, x1, y1, z2, color);
        quad(b, x1, y2, z1, x1, y2, z2, x2, y2, z2, x2, y2, z1, color);
        quad(b, x1, y1, z1, x1, y2, z1, x2, y2, z1, x2, y1, z1, color);
        quad(b, x1, y1, z2, x2, y1, z2, x2, y2, z2, x1, y2, z2, color);
        quad(b, x1, y1, z1, x1, y1, z2, x1, y2, z2, x1, y2, z1, color);
        quad(b, x2, y1, z1, x2, y2, z1, x2, y2, z2, x2, y1, z2, color);
        used = true;
    }

    private void quad(VertexConsumer b, float ax, float ay, float az, float bx, float by, float bz,
                      float cx, float cy, float cz, float dx, float dy, float dz, int color) {
        b.vertex(entry, ax, ay, az).color(color);
        b.vertex(entry, bx, by, bz).color(color);
        b.vertex(entry, cx, cy, cz).color(color);
        b.vertex(entry, dx, dy, dz).color(color);
    }

    public void circle(double x, double y, double z, double radius, int segments, int color) {
        double step = Math.PI * 2 / segments;
        for (int i = 0; i < segments; i++) {
            double a0 = i * step, a1 = (i + 1) * step;
            line(x + Math.cos(a0) * radius, y, z + Math.sin(a0) * radius,
                    x + Math.cos(a1) * radius, y, z + Math.sin(a1) * radius, color);
        }
    }

    public void flush() {
        if (closed || !used) return;
        buffers.draw(FILL);
        buffers.draw(LINES);
        used = false;
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        allocator.close();
    }
}
