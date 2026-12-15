package com.deds.meshelium.quasar;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;

/**
 * Quasar MC lit-shadows-1: sun shadows inside the terrain shader (Quasium's "Shadow Method: Lit").
 *
 * <p>Quasium owns the shadow maps. While {@link #provider} is set, Meshelium asks it once per main-view opaque frame
 * (never for portal views or Quasium's own shadow-map draws) for this frame's inputs; when it hands them over the
 * terrain is drawn with the lit pipeline variant, whose fragment shader looks the surface up in the maps and dims only
 * the share of its light that the sun gives (block light survives, so torches stay lit in shade). Found by
 * reflection, so neither mod needs the other to build; the provider uses JDK types only.</p>
 *
 * <p>Provider: {@code Function<Object, Object[]>} called with the frame's {@code CameraRenderState}, returning null
 * (no lit shadows this frame) or {@link #FRAME_SIZE} objects in the order of the {@code F_*} indices.</p>
 */
public final class QuasarSunShadow {
    private QuasarSunShadow() {}

    public static volatile java.util.function.Function<Object, Object[]> provider;

    public static final int F_UNIFORMS = 0;       // GpuBufferSlice: Quasium's ShadowUniforms block (std140)
    public static final int F_BLOCK_SOLID = 1;    // GpuBufferSlice: 64^3 bit map, blocks sunlight
    public static final int F_BLOCK_LEAVES = 2;   // GpuBufferSlice: sky light step, low bit
    public static final int F_BLOCK_SKY_HI = 3;   // GpuBufferSlice: sky light step, high bit
    public static final int F_PLAYER_MAP = 4;     // GpuTextureView: players' sun shadow map
    public static final int F_TERRAIN = 5;        // GpuTextureView: near terrain map (lower sun step)
    public static final int F_TERRAIN2 = 6;       // GpuTextureView: near terrain map (upper sun step)
    public static final int F_FAR = 7;            // GpuTextureView: far cascade
    public static final int F_ENTITY_FAR = 8;     // GpuTextureView: far entity map
    public static final int F_SAMPLER = 9;        // GpuSampler: nearest, clamped
    public static final int FRAME_SIZE = 10;

    /** Set when the main view's terrain was drawn lit this frame; Quasium reads and clears it. */
    public static volatile boolean drewLit;

    private static boolean failed;

    /** This frame's inputs, or null (no provider, provider declined, or it failed once: logged, then off). */
    public static Object[] frame(Object camera) {
        java.util.function.Function<Object, Object[]> p = provider;
        if (p == null || failed) return null;
        try {
            Object[] f = p.apply(camera);
            if (f == null || f.length < FRAME_SIZE) return null;
            if (!(f[F_UNIFORMS] instanceof GpuBufferSlice) || !(f[F_BLOCK_SOLID] instanceof GpuBufferSlice)
                    || !(f[F_BLOCK_LEAVES] instanceof GpuBufferSlice) || !(f[F_BLOCK_SKY_HI] instanceof GpuBufferSlice)
                    || !(f[F_SAMPLER] instanceof GpuSampler)) return null;
            for (int i = F_PLAYER_MAP; i <= F_ENTITY_FAR; i++)
                if (!(f[i] instanceof GpuTextureView)) return null;
            return f;
        } catch (Throwable t) {
            failed = true;
            com.deds.meshelium.MesheliumLog.LOGGER.error("Quasar lit shadows: the shadow provider failed; terrain goes back to unlit", t);
            return null;
        }
    }
}
