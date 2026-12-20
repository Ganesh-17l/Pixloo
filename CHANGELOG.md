# Changelog

All notable milestones in **Pixloo** (`com.framewall.app`) are documented below.

---

## [2.2.0] — Release Hardening, Battery & Frame-Pacing Optimization
- **Adaptive Frame-Pacing Engine:** Added pure-Kotlin `FramePacingPolicy` (`STOP`, `THROTTLED_30_FPS`, `FULL_RATE`), dropping Choreographer completely at idle-static or hidden states, throttling idle Ken Burns drift to 30 FPS (`>= 33.33 ms`, ~50–75% fewer GPU submissions on 60–120 Hz panels) with `Surface.setFrameRate(30f / 0f)`, and resetting `setOffsetNotificationsEnabled(false)`.
- **Battery Saver Awareness:** Subscribed cleanly to `PowerManager.ACTION_POWER_SAVE_MODE_CHANGED` (`RECEIVER_NOT_EXPORTED` on API 33+), pausing ambient Ken Burns drift while keeping timed transitions and tap-to-skip active.
- **Foreground Lifecycle & Concurrency Polish:** Gated `MotionTab` GPU stage rendering and `AnimatedPresetGlyph` transitions on `Lifecycle.State.RESUMED` + active tab state, and bounded `ThumbnailLoader` decode parallelism (`Dispatchers.IO.limitedParallelism(3)`).
- **Production Release Pipeline:** Configured signed R8/ProGuard shrinking (`isMinifyEnabled = true`, `isShrinkResources = true`), debug-log stripping, `network_security_config.xml`, and automatic release APK selection in `scripts/serve_local_update.py` (reducing APK size from 33.92 MB debug to **4.49 MB** signed release).
- **Tests:** Added `FramePacingPolicyTest` (**94 JVM tests across 18 suites passing**).

## [2.1.0] — Final Light Studio Visual Polish
- Replaced pill sliders and switches with precision `PixlooRulerDial` (Vernier tick scale with 1:1 drag, haptics, and ±1 steppers), `PixlooHairlineSlider`, and `PixlooMiniSwitch`.
- Replaced full-width bottom apply banners with centered `40 dp` `PixlooFloatingApplyPill` and floating frosted `PixlooFloatingNavDock`.
- Rebuilt `FrameFitTab` into a zero-scroll split studio (`54%` live `6:13` stage with `1×`/`2×` zoom + `46%` mode deck) and added `14 dp` top scroll fade edges in `PhotosTab` and `MotionTab`.
- Added `RulerDialMath` and `RulerDialMathTest`.

## [2.0.0] — Visual Overhaul, Uniform Crop Studio & 2.4s Lottie Intro
- Bundled static `Plus Jakarta Sans` weights and Warm Porcelain (`#FAF3EE`) / Sunset Coral (`#E86A4A`) design tokens (`PixlooDesignSystem`) + bespoke vector icon library (`PixlooIcons`, `AnimatedPresetGlyphs`).
- Fixed aspect-stretching previews mathematically with `CropViewportMath` (strict uniform scaling + native canvas matrix transform + bidirectional `NormalizedCropRect` mapping) and `CropViewportMathTest`.
- Added `windowDisablePreview` MIUI dark-mode launch splash fix and 4-act 60 FPS Lottie intro choreography (`pixloo_intro.json`) with Polaroid cache preload.

## [1.1.0] — Seamless Light Studio, Pinned Previews & Cropper
- Locked always-on Warm Porcelain theme across XML splash themes and Compose, preventing MIUI Force Dark inversion.
- Rebuilt Photos (`select/deselect`, batch framing, non-destructive `0°/90°/180°/270°` rotation), Frame Fit, and Motion tabs around independent section drafts (`StudioDraftState`).

## [0.5.0 – 0.6.0] — Tap-to-Skip, Seamless Embedded Frame & MIUI Reliability Fixes
- Added `FrameTapGestureRecognizer` (supporting MIUI/HyperOS stationary `ACTION_CANCEL` interception, `COMMAND_TAP` deduplication, swipe/multi-touch rejection) and optical `TapFeedbackAnimator`.
- Added seamless flat-edge defaults (`0 dp` corners, `4-edge` `widthDeltaPx` / `heightDeltaPx` fit tuning), collection toggle/crop anchors, monotonic `SystemClock.elapsedRealtime()` clock unification, interrupt-safe transition settling, DataStore echo guard, and permanent local storage copy (`UriAccessManager`) for fragile photo picker URIs.

## [0.3.0 – 0.4.0] — GPU Wallpaper Engine, AGSL Shaders & Adaptive Icon Pipeline
- Implemented `PixlooWallpaperService` (`HardwareRenderer` + `RenderNode`), `FramePlaybackScheduler`, and 6 smooth transition drawers including AGSL `RuntimeShader` (`ORGANIC_DISSOLVE`, `LIQUID_GLASS_RIPPLE`), `RenderEffect` blur morph, and bleed-safe `KenBurnsMotionCalculator`.
- Added Pixloo mascot adaptive icon generation (`scripts/generate_pixloo_icons.py`) and local Wi-Fi OTA self-updater (`AppUpdateManager`, `scripts/serve_local_update.py`).

## [0.1.0 – 0.2.0] — Foundation, Exact Geometry & Two-Slot Preloader
- Established clean package architecture (`core.geometry`, `core.model`, `data.settings`, `data.media`), Jetpack DataStore persistence, pixel-exact `FrameGeometryCalculator`, single-pass `ImageDecoderBitmapDecoder`, and lock-free `TwoSlotMediaPipeline`.
