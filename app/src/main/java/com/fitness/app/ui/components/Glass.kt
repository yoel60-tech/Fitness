package com.fitness.app.ui.components

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.random.Random

/**
 * The grain that makes a translucent panel read as *frosted* glass rather than
 * as a flat wash of white.
 *
 * Real frosting scatters light, and scattering is visible as texture. Without
 * it a 10%-white rectangle on a gradient is just a lighter rectangle — which
 * is exactly what the first attempt looked like.
 *
 * Generated once and tiled: a 128px square of noise costs 64KB and repeats
 * without a visible seam at the alpha it is drawn with.
 */
@Composable
fun rememberFrostBrush(): ShaderBrush {
    val noise = remember { frostTile() }
    return remember(noise) {
        ShaderBrush(ImageShader(noise, TileMode.Repeated, TileMode.Repeated))
    }
}

private fun frostTile(size: Int = 128): ImageBitmap {
    // A fixed seed so the texture is identical on every launch and every
    // device — grain that reshuffles between frames reads as a rendering bug.
    val random = Random(20260823)
    val pixels = IntArray(size * size) {
        val value = 150 + random.nextInt(106)
        (0xFF shl 24) or (value shl 16) or (value shl 8) or value
    }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/**
 * The light a pane catches along its edge.
 *
 * A single flat border draws a rectangle; glass catches light on the edge
 * facing the source and almost nothing on the one facing away, which is the
 * cheapest and strongest cue that a panel has thickness.
 */
fun glassEdge(tint: Color): Brush = Brush.linearGradient(
    0.0f to tint.copy(alpha = 0.55f),
    0.35f to tint.copy(alpha = 0.18f),
    1.0f to tint.copy(alpha = 0.07f),
)

/**
 * The body of the pane: brighter where the light lands, falling off across it.
 * A flat fill has no direction and so no surface.
 */
fun glassBody(tint: Color, strong: Float, weak: Float): Brush = Brush.linearGradient(
    colors = listOf(tint.copy(alpha = strong), tint.copy(alpha = weak)),
    start = Offset.Zero,
    end = Offset.Infinite,
)
