package com.framewall.app.engine.animation

import com.framewall.app.core.model.TransitionPreset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class TransitionDrawerRegistryTest {

    @Test
    fun `every TransitionPreset maps cleanly to its expected reusable drawer class`() {
        val registry = TransitionDrawerRegistry()

        val expectedClasses: Map<TransitionPreset, Class<*>> = mapOf(
            TransitionPreset.SILK_CROSSFADE to SilkCrossfadeDrawer::class.java,
            TransitionPreset.PARALLAX_GLIDE to ParallaxGlideDrawer::class.java,
            TransitionPreset.CARD_FLIP_3D to CardFlip3DDrawer::class.java,
            TransitionPreset.ORGANIC_DISSOLVE to OrganicDissolveDrawer::class.java,
            TransitionPreset.LIQUID_GLASS_RIPPLE to LiquidGlassRippleDrawer::class.java,
            TransitionPreset.SOFT_BLUR_MORPH to SoftBlurMorphDrawer::class.java,
        )

        assertEquals(TransitionPreset.entries.size, expectedClasses.size)

        for (preset in TransitionPreset.entries) {
            val first = registry.drawerFor(preset)
            val second = registry.drawerFor(preset)
            assertEquals(expectedClasses[preset], first.javaClass)
            assertSame(first, second, "Registry should reuse pre-allocated drawer for $preset")
        }
        registry.resetAll()
    }
}
