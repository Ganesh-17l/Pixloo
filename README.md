<div align="center">

<img src="docs/assets/pixloo-banner.svg" alt="Pixloo — Pixel images in a smooth loop" width="100%" />

<br /><br />

# Pixloo

**Pixel images in a smooth loop** — *Hardware-accelerated Android Live Wallpaper Studio built with Kotlin, Jetpack Compose, and AGSL Shaders.*

<p>
  <img src="https://img.shields.io/badge/Kotlin-2.2.21-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin 2.2" />
  <img src="https://img.shields.io/badge/Jetpack_Compose-Studio_UI-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Android-12%2B_(API_31--36)-3DDC84?style=for-the-badge&logo=android&logoColor=black" alt="Android 12+" />
  <img src="https://img.shields.io/badge/AGSL-RuntimeShader-E86A4A?style=for-the-badge&logo=opengl&logoColor=white" alt="AGSL RuntimeShader" />
  <img src="https://img.shields.io/badge/Lottie-60_FPS_Intro-00DDB3?style=for-the-badge" alt="Lottie 60 FPS" />
  <img src="https://img.shields.io/badge/JVM_Tests-94_Passing-1F8A56?style=for-the-badge&logo=gradle&logoColor=white" alt="94 Unit Tests Passing" />
  <img src="https://img.shields.io/badge/License-MIT-1E1715?style=for-the-badge" alt="MIT License" />
</p>

</div>

---

## Overview

**Pixloo** transforms a static Polaroid-collage home-screen wallpaper into a living, touch-responsive frame. It keeps your full-screen static backdrop razor-sharp while rendering a single, pixel-locked photo frame powered by hardware-accelerated transitions, smooth Ken Burns motion, and instant tap-to-skip interaction — while sleeping at **0 FPS** whenever the home screen is hidden or static.

<details>
<summary><strong>Preview Showcase (Screenshots Slot — Ready for Sanitized Captures)</strong></summary>

<br />

<table>
  <tr>
    <th align="center">Photos &amp; Crop Studio</th>
    <th align="center">Zero-Scroll Frame Fit</th>
    <th align="center">Live AGSL Motion</th>
  </tr>
  <tr>
    <td align="center" width="33%">
      <!-- Drop sanitized screenshot at docs/assets/preview_photos.png -->
      <img src="docs/assets/preview_photos.png" alt="Pixloo Photos Tab" width="240" /><br />
      <sub><b>Photos Tab</b><br />Custom backdrop banner, curated grid, and stretch-proof Crop &amp; Rotate studio.</sub>
    </td>
    <td align="center" width="33%">
      <!-- Drop sanitized screenshot at docs/assets/preview_fit.png -->
      <img src="docs/assets/preview_fit.png" alt="Pixloo Frame Fit Studio" width="240" /><br />
      <sub><b>Frame Fit Studio</b><br />Drag-to-align 6:13 live mockup with 1×/2× zoom and Vernier ruler dial.</sub>
    </td>
    <td align="center" width="33%">
      <!-- Drop sanitized screenshot at docs/assets/preview_motion.png -->
      <img src="docs/assets/preview_motion.png" alt="Pixloo Motion Studio" width="240" /><br />
      <sub><b>Motion &amp; Shaders</b><br />Tap-to-preview AGSL stage, animated glyphs, and hairline speed controls.</sub>
    </td>
  </tr>
</table>

> **Note:** Replace or add `docs/assets/preview_photos.png`, `docs/assets/preview_fit.png`, and `docs/assets/preview_motion.png` with privacy-safe sample screenshots before publishing visuals.

</details>

---

## Key Engineering Highlights

### GPU-Native Transition Engine (`6 Presets`)
Rendered in frame-local coordinates inside `HardwareRenderer` + `RenderNode` with pre-allocated `Paint`, `Matrix`, `Path`, `Camera`, and `Shader` objects — **zero per-frame heap allocations**:
- **Silk Crossfade** — Smooth optical zoom-in fade keeping all 4 frame edges sealed against collage borders.
- **Parallax Glide** — Dual-depth slide with velocity offset between outgoing and incoming frames.
- **3D Card Flip** — Perspective camera Y-axis turn with natural dimming at the edge crossing.
- **Organic Dissolve** — Custom **AGSL `RuntimeShader`** procedural noise mask on Android 13+ (API 33+), with smooth fallback on Android 12 (API 31–32).
- **Liquid Glass Ripple** — Custom **AGSL `RuntimeShader`** refractive wave radiating directly from the user's `(originNormX, originNormY)` finger tap coordinates.
- **Soft Blur Morph** — Hardware `RenderNode` + `RenderEffect.createBlurEffect` cross-dissolve on Android 12+.

### Zero-Drain Engine & Adaptive Frame Pacing
Driven by pure-Kotlin [`FramePacingPolicy`](app/src/main/java/com/framewall/app/engine/FramePacingPolicy.kt) and [`FramePlaybackScheduler`](app/src/main/java/com/framewall/app/engine/FramePlaybackScheduler.kt):
- **True 0 FPS Sleep:** Detaches `Choreographer` and stops `HardwareRenderer` completely when the launcher is hidden, the frame is static, or Battery Saver pauses Ken Burns drift.
- **Throttled 30 FPS Ambient Drift:** Skips intermediate vsync draws on idle Ken Burns zoom (`>= 33.33 ms`) and hints `Surface.setFrameRate(30f)`, reducing GPU/CPU submissions by **50–75%** on 60–120 Hz displays.
- **Full 60/120 FPS Transitions:** Steps smoothly up to `setFrameRate(0f)` on every vsync during transitions and tap feedback, even while Battery Saver is enabled.
- **Lifecycle & IPC Discipline:** Calls `setOffsetNotificationsEnabled(false)` to prevent launcher scroll wakeups, gates Compose stage & glyph animations on `Lifecycle.State.RESUMED`, and honors `PowerManager.ACTION_POWER_SAVE_MODE_CHANGED`.

### MIUI / HyperOS Touch Engineering
Built specifically around Xiaomi `com.miui.home` gesture interception behavior via [`FrameTapGestureRecognizer`](app/src/main/java/com/framewall/app/engine/interaction/FrameTapGestureRecognizer.kt) and [`TapFeedbackAnimator`](app/src/main/java/com/framewall/app/engine/interaction/TapFeedbackAnimator.kt):
- Recovers stationary short taps when the launcher injects `ACTION_CANCEL` instead of `ACTION_UP`, while rejecting app-drawer swipes, multi-touch pinches, and `400 ms+` launcher long-presses.
- Deduplicates raw touch channels against `WallpaperManager.COMMAND_TAP` over a unified `SystemClock.elapsedRealtime()` monotonic clock so deep sleep never desynchronizes gesture cooldowns.
- Pairs confirmed skips with an optical center-sealed press zoom and a radial touch glint originating at the tap location.

### Light Studio Companion UI
- **Always-On Warm Porcelain Theme:** `#FAF3EE` canvas with `#E86A4A` Sunset Coral accents, bundled `Plus Jakarta Sans` typography, dark system bar icons, `forceDarkAllowed = false`, and `windowDisablePreview` splash handling for MIUI Dark Mode compatibility.
- **Custom Studio Controls:** Apple Photos / Lightroom-style [`PixlooRulerDial`](app/src/main/java/com/framewall/app/ui/components/PixlooControls.kt) Vernier tick scale with 1:1 drag & haptics, [`PixlooHairlineSlider`](app/src/main/java/com/framewall/app/ui/components/PixlooControls.kt), floating `40 dp` [`PixlooFloatingApplyPill`](app/src/main/java/com/framewall/app/ui/components/PixlooControls.kt), and a bespoke dual-tone vector icon set.
- **Stretch-Proof Crop & Rotate Studio:** [`CropViewportMath`](app/src/main/java/com/framewall/app/ui/crop/CropViewportMath.kt) enforces strict uniform scaling (`scaleX == scaleY`) over native `Canvas` matrix transforms with non-destructive `0°/90°/180°/270°` rotation and exact bidirectional `NormalizedCropRect` sync.
- **2.4s 60 FPS Lottie Intro:** Pure-vector Lottie choreography (`res/raw/pixloo_intro.json`) synced with Polaroid card previews and activity-scoped replay (`PixlooWallpaperService` stays resident across launches).

### Durable Two-Slot Media Pipeline
- [`TwoSlotMediaPipeline`](app/src/main/java/com/framewall/app/data/media/TwoSlotMediaPipeline.kt) maintains atomic lock-free `currentFrame` and preloaded `nextFrame` slots with a DataStore echo guard and self-healing preload triggers.
- [`ImageDecoderBitmapDecoder`](app/src/main/java/com/framewall/app/data/media/BitmapDecoder.kt) performs single-pass native downsampling + center/custom-crop sizing with `1.12f` Ken Burns bleed margin (~1.1 MB ARGB_8888 per slot) and bounded IO thumbnail concurrency (`Dispatchers.IO.limitedParallelism(3)`).
- [`UriAccessManager`](app/src/main/java/com/framewall/app/data/media/UriAccessManager.kt) automatically copies fragile Android Photo Picker URIs (`media/picker/...`) into app-private storage and prunes orphaned files.

---

## Architecture & Project Structure

<div align="center">
  <img src="docs/assets/pixloo-architecture.svg" alt="Pixloo 4-Layer Architecture Diagram" width="100%" />
</div>

```text
app/src/main/java/com/framewall/app/
├── core/
│   ├── geometry/               # Pure-Kotlin reference bounds, aspect lock & 4-edge offset math
│   └── model/                  # FrameSettings, FramePhotoItem, NormalizedCropRect, TransitionPreset, CropAnchor
├── data/
│   ├── media/                  # ImageCropCalculator, BitmapDecoder, UriAccessManager, TwoSlotMediaPipeline, ThumbnailLoader
│   ├── settings/               # DataStore Preferences repository, backward-compatible photo JSON codec
│   └── updater/                # AppUpdateManager (SHA-256 verified HTTP/LAN APK OTA installer)
├── engine/
│   ├── animation/              # 6 GPU transition drawers, AGSL RuntimeShaders, EasingCurves, KenBurnsMotionCalculator
│   ├── interaction/            # FrameTapGestureRecognizer (MIUI ACTION_CANCEL safe), TapFeedbackAnimator
│   ├── FramePacingPolicy.kt    # Pure-Kotlin 0 / 30 / 60+ FPS battery & Battery Saver pacing rules
│   ├── FramePlaybackScheduler.kt
│   └── PixlooWallpaperService.kt
└── ui/
    ├── components/             # PixlooRulerDial, PixlooHairlineSlider, PixlooMiniSwitch, Floating Apply Pill & Nav Dock
    ├── crop/                   # Uniform-scale CropViewportMath & native Matrix PhotoCropDialog
    ├── icons/                  # Custom dual-tone Canvas icons & AnimatedPresetGlyphs
    ├── intro/                  # 2.4s 4-act Lottie + Polaroid intro overlay
    ├── sheets/                 # Updates & Xiaomi/Redmi battery/autostart reliability sheet
    ├── state/                  # Per-section drafts (StudioDraftState) & RulerDialMath
    ├── tabs/                   # PhotosTab, FrameFitTab (zero-scroll Pro Studio), MotionTab
    └── theme/                  # Always-on Warm Porcelain design system & Plus Jakarta Sans typography
```

---

## Tech Stack

| Layer | Technology | Notes |
| --- | --- | --- |
| **Language & Build** | Kotlin `2.2.21`, AGP `9.5.3`, Gradle KTS | `minSdk 31` (Android 12) • `targetSdk 36` (Android 16) |
| **UI Framework** | Jetpack Compose (Material 3 BOM `2026.06.01`) | Bundled `Plus Jakarta Sans`, custom Canvas studio controls |
| **Launch Animation** | `lottie-compose 6.7.1`, `core-splashscreen 1.2.0` | Pure-vector 60 FPS intro (`res/raw/pixloo_intro.json`) |
| **Wallpaper Rendering** | `WallpaperService`, `HardwareRenderer`, `RenderNode` | AGSL `RuntimeShader` (API 33+), `RenderEffect` blur, `Surface.setFrameRate` |
| **Persistence & Media** | `datastore-preferences 1.3.0`, `ImageDecoder` | Single-pass subsampled decode + fragile-URI local vault |
| **Release & Tooling** | R8 Shrinking, APK Signature Scheme v2, Python 3 | `33.92 MB` debug → `4.49 MB` signed release (`86.77%` smaller) |

---

## Build, Test & Signing Setup

### Prerequisites
- Android Studio / JDK 17+ (`JAVA_HOME` configured; Android SDK Platform 36 installed)
- Optional for local Wi-Fi OTA updates or icon/Lottie asset regeneration: Python 3.10+ with Pillow (`pip install pillow`)

### Run Pure-JVM Unit Tests & Assemble Debug APK
```powershell
# Run all 94 pure JVM unit tests across 18 test suites
.\gradlew.bat testDebugUnitTest --console=plain

# Build debug APK
.\gradlew.bat assembleDebug --console=plain
```

### Signed Production Release Build (R8 Enabled)
1. Generate or place your local PKCS12/JKS keystore under `keystore/` (git-ignored).
2. Copy the template properties file and fill in your credentials:
   ```powershell
   copy keystore.properties.example keystore.properties
   ```
3. Build the minified, shrunk, signed release APK (`app/build/outputs/apk/release/app-release.apk`):
   ```powershell
   .\gradlew.bat assembleRelease --console=plain
   ```

### Optional Local Wi-Fi OTA Update Helper
```powershell
# Automatically serves app-release.apk (or pass --debug for app-debug.apk) with SHA-256 manifest
python scripts/serve_local_update.py --port 8080
```
Paste the printed URL (`http://YOUR_PC_IP:8080/version.json`) into **Settings → Live App Updates** inside Pixloo.

### Unit Test Coverage Summary
`.\gradlew.bat testDebugUnitTest` executes **94 unit tests across 18 suites** without requiring an emulator:
- Geometry & aspect-ratio clamping (`FrameGeometryCalculatorTest`)
- Image bleed crop & rotation calculations (`ImageCropCalculatorTest`, `CropViewportMathTest`)
- Two-slot pipeline, loop shuffle & URI fragility classification (`TwoSlotMediaPipelineTest`, `LoopOrderStrategyTest`, `UriFragilityClassifierTest`)
- GPU curves, Ken Burns clamping & drawer coverage (`EasingCurvesTest`, `KenBurnsMotionCalculatorTest`, `TransitionDrawerRegistryTest`)
- Engine frame pacing, playback scheduling, tap recognition & feedback (`FramePacingPolicyTest`, `FramePlaybackSchedulerTest`, `FrameTapGestureRecognizerTest`, `TapFeedbackAnimatorTest`)
- DataStore serialization, OTA parser, ruler math & section drafts (`SettingsSerializationTest`, `UpdateManifestParserTest`, `RulerDialMathTest`, `StudioDraftStateTest`, `PixlooIntroLottieValidationTest`)

---

## Current Edition & Upcoming Universal Release Roadmap

- **Current Build (`v2.2.0`):** Optimized reference showcase calibrated for `1080×2340` (`6:13`) single-page Polaroid collage layouts and tested deeply on Xiaomi MIUI/HyperOS.
- **Upcoming Universal Update (`v3.0` — Planned):**
  - [ ] **Free-Editable Widget Placement:** Full-screen normalized (`0.0–1.0`) drag-and-drop positioning anywhere on the display.
  - [ ] **Custom Frame Shapes & Aspect Presets:** Free resize handles + instant `1:1 Square`, `4:5 Portrait`, `3:4 Polaroid`, and `16:9 Wide` presets.
  - [ ] **Dynamic Multi-Device Optimization:** Runtime `WindowMetrics` display adaptation across `20:9`, `19.5:9`, `21:9`, and foldable screens (Pixel, Samsung One UI, OnePlus OxygenOS, Xiaomi HyperOS).
  - [ ] **Multi-Page Home Screen Pinning:** Optional `onOffsetsChanged` parallax or home-page-only anchoring.
  - [ ] **Play Store Distribution Mode:** Brand-aware setup guidance and clean release distribution without self-update permissions.

---

## License

Licensed under the [MIT License](LICENSE) — Copyright © 2026 **Ganesh M**.
