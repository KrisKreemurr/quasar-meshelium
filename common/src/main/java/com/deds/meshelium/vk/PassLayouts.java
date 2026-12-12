/*
 * Copyright (C) 2026 Ded811
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package com.deds.meshelium.vk;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.Nullable;

/**
 * Quasar MC (Minecraft 26.4): every render pass names a {@link RenderPassLayout} - its
 * attachments' formats and subpasses. Meshelium's own passes are all one subpass of a
 * colour attachment and (usually) a depth attachment, so the layout follows from the
 * views drawn into: colour first, then depth - the shape {@link CompatRenderPass} builds
 * its raw pipelines against. One layout per format pair.
 */
public final class PassLayouts {
    private static final Map<List<GpuFormat>, RenderPassLayout> LAYOUTS = new ConcurrentHashMap<>();

    private PassLayouts() {}

    public static RenderPassLayout of(GpuTextureView color, @Nullable GpuTextureView depth) {
        GpuFormat colorFormat = color.texture().getFormat();
        List<GpuFormat> key = depth == null
                ? List.of(colorFormat)
                : List.of(colorFormat, depth.texture().getFormat());
        return LAYOUTS.computeIfAbsent(key, formats -> formats.size() == 1
                ? RenderPassLayout.simple("Meshelium " + formats, formats.get(0))
                : RenderPassLayout.simple("Meshelium " + formats, formats.get(0), formats.get(1)));
    }
}
