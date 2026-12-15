package kr.toxicity.hud.animation

import kr.toxicity.hud.api.yaml.YamlObject
import kr.toxicity.hud.equation.EquationTriple
import kr.toxicity.hud.location.PixelLocation
import kr.toxicity.hud.util.getAsAnimationType

data class AnimationLocation(
    val type: AnimationType,
    val location: List<PixelLocation>
) {
    internal data class Sample(val x: Double, val y: Double, val opacity: Double)

    private var equation: EquationTriple? = null

    /** Fractional positions avoid a stationary frame every other tick on a half-pixel slope. */
    internal fun samples(): List<Sample> {
        val curve = equation
        return location.mapIndexed { i, point ->
            if (curve == null || i == location.lastIndex) Sample(point.x.toDouble(), point.y.toDouble(), point.opacity)
            else Sample(curve.x evaluate i.toDouble(), curve.y evaluate i.toDouble(), point.opacity)
        }
    }

    companion object {
        val zero = AnimationLocation(AnimationType.LOOP, listOf(PixelLocation.zero))
    }
    constructor(
        type: AnimationType,
        duration: Int,
        imageEquation: EquationTriple
    ): this(
        type,
        (0..<duration).map {
            val d = it.toDouble()
            PixelLocation(
                imageEquation.x evaluateToInt d,
                imageEquation.y evaluateToInt d,
                imageEquation.opacity evaluate d
            )
        }
    ) {
        equation = imageEquation
    }

    constructor(section: YamlObject): this(
        section.getAsAnimationType("type"),
        section.getAsInt("duration", 20).coerceAtLeast(1),
        EquationTriple(section)
    )
}