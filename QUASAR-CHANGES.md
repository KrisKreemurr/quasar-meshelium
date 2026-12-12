# Quasar Meshelium

This is a modified version of [Meshelium](https://github.com/ajz811/Meshelium) by Ded811, made for the
Quasar MC modpack. It is licensed under the same **GNU LGPL-3.0-only** as the original (see `LICENSE`);
all original copyright notices, including the Nvidium attributions in shader headers, are kept.

The mod id stays `meshelium` so existing settings carry over; the display name is
"Meshelium (Quasar MC)" so it is clear this is not the upstream build.

## Changes from upstream

- 2026-11-23: forked from upstream `main` (Meshelium 1.6.2). Added a GitHub Actions build for the
  26.3 NeoForge jar, changed the display name/authors line, jar named QuasarMeshelium-neoforge-*.jar. No code changes yet.

- 2026-11-23: smooth moving lights. New `com.deds.meshelium.quasar.QuasarLights` (filled each frame by
  Quasar MC's Quasium mod, reflectively); `TerrainDrawer.uploadScene` appends the light list to the scene
  UBO (208 -> 784 bytes, non-Sodium variants); `terrain.mesh` (`quasarDynamicLight`) slides a corner's
  baked block light from the baked block position to the exact light position when the baked value
  matches that light's open-space falloff. CI compiles the touched shader variants with glslc/spirv-val.

- 2026-11-23: the "Meshelium Settings..." row in Video Settings is skipped when Quasar MC's Quasium sidebar
  is active (system property `quasarmc.quasium.videoSidebar`); Quasium opens the same screen from its own
  "Meshelium" sidebar tab.

- 2026-11-23: block-light color, step 1 (plumbing): new storage buffer at binding 12 (mesh stage) in every
  non-Sodium terrain pipeline (`TerrainDrawPipeline`, pushed in both `TerrainDrawer` descriptor pushes;
  descriptor budget constants in `MesheliumScaling` +1). `quasar/QuasarColorLight` owns the host-mapped
  buffer (header + world-anchored RGBA8 ring, 128x64x128). `terrain.mesh` tints only the block-light part
  of the lightmap (sky light stays white). Step 1 ships a test pattern (all block light red) to prove it.

Planned: block-light color in the terrain shader.

- Colored light: pages of sections beyond render distance are freed (swept a few per frame), and a full pool
  gives up its farthest page. Before, unloaded sections kept their pages forever, the pool filled while exploring,
  and new sections near the player stayed white. Pool raised to 4096 pages (64 MB).

- Colored light buffer moved to device-local memory. The CPU keeps the section table; changed pages and table
  entries go through a small host staging buffer (FREE_FRAME_LAG + 1 slots) and are copied once per frame from
  `MesheliumTerrainGpu.endFrame`. The header carries a magic value so the dummy bound before the first upload
  never tints.

- 2026-11-25: portal views into other dimensions. `QuasarPortalHook` gains a foreign-compile thread mark
  (`markForeignCompileThread`) and a foreign-level registry (`registerForeignLevel`/`unregisterForeignLevel`).
  The section-compile tap skips foreign compile threads (Quasar Immersive Portals meshes a background world's
  sections with vanilla's compiler; even an empty compile would otherwise clear a retained section at the same
  coordinates), and the far-field chunk/light/block/unload/view hooks skip chunk events of registered background
  worlds the player is not in.
- 2026-11-25: the compile tap's foreign check also compares the build's block copy (`RenderSectionRegion.level`)
  with the main LevelRenderer's level (`QuasarPortalHook.isForeignRegion`), so another world's sections are skipped
  whatever thread or route they come from; the first catch is logged with the thread name.

- 2026-11-25: fixed the region-level foreign-world check (`QuasarPortalHook.isForeignRegion`). On 26.3
  `LevelRenderer` has no `ClientLevel` field, so the lookup threw on first use and the check switched
  itself off (black/Nether-coloured Overworld chunks near cross-dimension portals kept happening). It now
  compares the block copy's world with the player's own world (`player.level()`), which Immersive
  Portals does not swap while handling another world's packets. The region's world field is found by
  name or, failing that, by type.
- 2026-11-26: `QuasarPortalHook.fireAfterOpaque` also fires at the TAIL of the opaque `renderGroup` when vanilla drew
  it (26.3, with `MainPassSuspension` like the HEAD path). Right after a portal crossing Meshelium has nothing
  resident and hands the frame to vanilla, so portal views and the crossing stand-in were skipped: a flash.

- 2026-12-12: ported to Minecraft 26.4 (NeoForge 26.4.0.21-beta, Sodium 0.9.4). The canonical target on
  `quasar/26.4` is `versions/mc26.4`.
  - 26.4's Vulkan backend begins passes with real `VkRenderPass` objects (`vkCmdBeginRenderPass2`, one per
    `RenderPassLayout`) instead of dynamic rendering. Meshelium's raw pipelines are now created against
    `vk/CompatRenderPass`: its own one-subpass (colour, depth) render pass per format pair, built in the same
    shape as the backend's, which Vulkan's compatibility rules accept inside the backend's passes. Its own
    passes name a layout from `vk/PassLayouts`.
  - The main-pass suspension reads 26.4's `FrontendRenderPass` (layout + attachment views) and reopens the
    pass with the same `COLOR_DEPTH` layout, both attachments loaded.
  - `VanillaMeshDecoder` reads 26.4's section mesh: a 32-byte face record per quad (packed block offset, tint
    with NeoForge's alpha byte first, per-corner shade, 8-bit block/sky light pairs, baked-quad index) plus a
    table of 128-byte baked quads (float position/UV and baked colour per corner), decoded like vanilla's
    `terrain.vsh` and repacked into the old vertex shape.
  - Far-field tints read per-block biomes (26.4 dropped the biome zoom and `BiomeManager`); water and lava
    are single fluids (no `isSame`).
  - Vanilla's OIT terrain is skipped at `ChunkSectionsToRender.renderLayers` (stage non-null) when Meshelium
    drew translucent terrain; Sodium 0.9.4's `ChunkRenderer.render` reads the terrain sampler itself.
  - Untested on a GPU: compiles, mixins/accessors resolve against 26.4 + Sodium 0.9.4, dedicated server boots.
