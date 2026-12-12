/*
 * Copyright (C) 2026 Ded811
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package com.deds.meshelium.vk;

import java.nio.LongBuffer;
import java.util.HashMap;
import java.util.Map;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkAttachmentDescription2;
import org.lwjgl.vulkan.VkAttachmentReference2;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkRenderPassCreateInfo2;
import org.lwjgl.vulkan.VkSubpassDescription2;

/**
 * Quasar MC (Minecraft 26.4): the {@code VkRenderPass} Meshelium's raw graphics
 * pipelines are created against.
 *
 * <p>Up to 26.3 the Vulkan backend drew with dynamic rendering, and Meshelium's
 * pipelines named their attachment formats in a {@code VkPipelineRenderingCreateInfoKHR}
 * with {@code renderPass = 0}. From 26.4 the backend begins every pass with
 * {@code vkCmdBeginRenderPass2} on a {@code VkRenderPass} it builds from the pass's
 * {@code RenderPassLayout} ({@code RenderPassCache}), and a pipeline used inside it must
 * be created against a COMPATIBLE render pass.
 *
 * <p>Every pass Meshelium binds its own pipelines in is a one-subpass layout of one
 * colour attachment and one depth attachment, in that order
 * ({@code RenderPassLayouts.COLOR_DEPTH} for the main target, {@link PassLayouts} for the
 * rest). This class builds the same shape - same attachment order, formats and sample
 * count, one subpass, no dependencies or preserved attachments - which the Vulkan spec
 * makes compatible with the backend's pass whatever load/store ops and image layouts
 * either uses. Built once per format pair and device; destroyed at device close.
 */
public final class CompatRenderPass {

    private static final Map<Long, Long> PASSES = new HashMap<>();
    private static VkDevice owner;

    private CompatRenderPass() {}

    /** A render pass compatible with a one-subpass (colour, depth) pass of these formats. */
    public static synchronized long get(VkDevice device, int vkColorFormat, int vkDepthFormat) {
        if (owner != device) {
            PASSES.clear(); // a new device; the old one's passes died with it
            owner = device;
        }
        long key = ((long) vkColorFormat << 32) | (vkDepthFormat & 0xFFFFFFFFL);
        Long cached = PASSES.get(key);
        if (cached != null) {
            return cached;
        }
        long pass = create(device, vkColorFormat, vkDepthFormat);
        PASSES.put(key, pass);
        return pass;
    }

    private static long create(VkDevice device, int vkColorFormat, int vkDepthFormat) {
        boolean hasColor = vkColorFormat != VK10.VK_FORMAT_UNDEFINED;
        boolean hasDepth = vkDepthFormat != VK10.VK_FORMAT_UNDEFINED;
        int count = (hasColor ? 1 : 0) + (hasDepth ? 1 : 0);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkAttachmentDescription2.Buffer attachments = VkAttachmentDescription2.calloc(count, stack);
            VkSubpassDescription2.Buffer subpass = VkSubpassDescription2.calloc(1, stack);
            subpass.get(0).sType$Default().pipelineBindPoint(VK10.VK_PIPELINE_BIND_POINT_GRAPHICS);
            int index = 0;
            if (hasColor) {
                describe(attachments.get(index), vkColorFormat);
                VkAttachmentReference2.Buffer color = VkAttachmentReference2.calloc(1, stack);
                color.get(0).sType$Default()
                        .attachment(index)
                        .layout(VK10.VK_IMAGE_LAYOUT_GENERAL)
                        .aspectMask(VK10.VK_IMAGE_ASPECT_COLOR_BIT);
                subpass.get(0).colorAttachmentCount(1).pColorAttachments(color);
                index++;
            }
            if (hasDepth) {
                describe(attachments.get(index), vkDepthFormat);
                VkAttachmentReference2 depth = VkAttachmentReference2.calloc(stack).sType$Default()
                        .attachment(index)
                        .layout(VK10.VK_IMAGE_LAYOUT_GENERAL)
                        .aspectMask(depthAspects(vkDepthFormat));
                subpass.get(0).pDepthStencilAttachment(depth);
            }
            VkRenderPassCreateInfo2 info = VkRenderPassCreateInfo2.calloc(stack).sType$Default()
                    .pAttachments(attachments)
                    .pSubpasses(subpass);
            LongBuffer out = stack.mallocLong(1);
            int result = VK12.vkCreateRenderPass2(device, info, null, out);
            if (result != VK10.VK_SUCCESS) {
                throw new IllegalStateException("vkCreateRenderPass2(meshelium compat pass) failed: " + result);
            }
            return out.get(0);
        }
    }

    private static void describe(VkAttachmentDescription2 attachment, int vkFormat) {
        // Load/store ops and layouts do not affect render pass compatibility; these
        // match the backend's "load and store" permutation.
        attachment.sType$Default()
                .format(vkFormat)
                .samples(VK10.VK_SAMPLE_COUNT_1_BIT)
                .loadOp(VK10.VK_ATTACHMENT_LOAD_OP_LOAD)
                .storeOp(VK10.VK_ATTACHMENT_STORE_OP_STORE)
                .stencilLoadOp(VK10.VK_ATTACHMENT_LOAD_OP_LOAD)
                .stencilStoreOp(VK10.VK_ATTACHMENT_STORE_OP_STORE)
                .initialLayout(VK10.VK_IMAGE_LAYOUT_GENERAL)
                .finalLayout(VK10.VK_IMAGE_LAYOUT_GENERAL);
    }

    private static int depthAspects(int vkFormat) {
        return switch (vkFormat) {
            case VK10.VK_FORMAT_D16_UNORM_S8_UINT, VK10.VK_FORMAT_D24_UNORM_S8_UINT,
                    VK10.VK_FORMAT_D32_SFLOAT_S8_UINT ->
                    VK10.VK_IMAGE_ASPECT_DEPTH_BIT | VK10.VK_IMAGE_ASPECT_STENCIL_BIT;
            case VK10.VK_FORMAT_S8_UINT -> VK10.VK_IMAGE_ASPECT_STENCIL_BIT;
            default -> VK10.VK_IMAGE_ASPECT_DEPTH_BIT;
        };
    }

    /** Device close: destroys every pass made for {@code device}. */
    public static synchronized void destroyDeviceObjects(VkDevice device) {
        if (owner == device) {
            for (long pass : PASSES.values()) {
                VK10.vkDestroyRenderPass(device, pass, null);
            }
        }
        PASSES.clear();
        owner = null;
    }
}
