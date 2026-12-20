package com.framewall.app.engine.animation

import com.framewall.app.core.model.TransitionPreset
import com.framewall.app.engine.FrameTransitionDrawer
import java.util.EnumMap

/**
 * Registry mapping every [TransitionPreset] to its pre-allocated, reusable [FrameTransitionDrawer].
 */
class TransitionDrawerRegistry {

    private val drawers: EnumMap<TransitionPreset, FrameTransitionDrawer> =
        EnumMap(TransitionPreset::class.java)

    init {
        drawers[TransitionPreset.SILK_CROSSFADE] = SilkCrossfadeDrawer()
        drawers[TransitionPreset.PARALLAX_GLIDE] = ParallaxGlideDrawer()
        drawers[TransitionPreset.CARD_FLIP_3D] = CardFlip3DDrawer()
        drawers[TransitionPreset.ORGANIC_DISSOLVE] = OrganicDissolveDrawer()
        drawers[TransitionPreset.LIQUID_GLASS_RIPPLE] = LiquidGlassRippleDrawer()
        drawers[TransitionPreset.SOFT_BLUR_MORPH] = SoftBlurMorphDrawer()
    }

    fun drawerFor(preset: TransitionPreset): FrameTransitionDrawer =
        drawers[preset] ?: error("Missing FrameTransitionDrawer for preset $preset")

    fun resetAll() {
        drawers.values.forEach { it.reset() }
    }
}
