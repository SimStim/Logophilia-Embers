package eu.logophilia.embers.ui.theme

import android.graphics.Bitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp

/**
 * Converts a cover to monochrome luminance tinted with the active phosphor
 * colour. The transform runs on the GPU at draw time; the cached bitmap is
 * never modified.
 */
internal fun phosphorCoverFilter(phosphor: Color): ColorFilter {
    val r = phosphor.red
    val g = phosphor.green
    val b = phosphor.blue
    // Rec. 709 luminance coefficients, split into the tinted output channels.
    val lumR = 0.2126f
    val lumG = 0.7152f
    val lumB = 0.0722f
    return ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                lumR * r, lumG * r, lumB * r, 0f, 0f,
                lumR * g, lumG * g, lumB * g, 0f, 0f,
                lumR * b, lumG * b, lumB * b, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            ),
        ),
    )
}

/**
 * Maps every pixel to the nearest colour in [paletteArgb] using squared sRGB
 * distance. Only palette RGB values can appear in the result; the source
 * alpha channel is preserved. Kept as a pure int-array function so the
 * quantizer is covered by JVM unit tests.
 */
internal fun quantizePixelsToPalette(pixels: IntArray, paletteArgb: IntArray): IntArray {
    require(paletteArgb.isNotEmpty()) { "Palette must not be empty" }
    val count = paletteArgb.size
    val paletteR = IntArray(count) { (paletteArgb[it] shr 16) and 0xFF }
    val paletteG = IntArray(count) { (paletteArgb[it] shr 8) and 0xFF }
    val paletteB = IntArray(count) { paletteArgb[it] and 0xFF }
    val paletteRgb = IntArray(count) { paletteArgb[it] and 0x00FFFFFF }
    return IntArray(pixels.size) { index ->
        val argb = pixels[index]
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        var best = 0
        var bestDistance = Int.MAX_VALUE
        for (candidate in 0 until count) {
            val dr = r - paletteR[candidate]
            val dg = g - paletteG[candidate]
            val db = b - paletteB[candidate]
            val distance = dr * dr + dg * dg + db * db
            if (distance < bestDistance) {
                bestDistance = distance
                best = candidate
                if (distance == 0) break
            }
        }
        (argb and 0xFF000000.toInt()) or paletteRgb[best]
    }
}

/** Reads [palette] into packed ARGB ints for [quantizePixelsToPalette]. */
internal fun paletteArgb(palette: List<Color>): IntArray =
    IntArray(palette.size) { palette[it].toArgb() }

/**
 * Produces an in-memory, palette-quantized copy of [source]. The decoded
 * source bitmap and the cover file on disk are left unchanged; the caller
 * caches the returned bitmap per palette.
 */
internal fun quantizeImageToPalette(source: ImageBitmap, palette: List<Color>): ImageBitmap {
    val sourceBitmap = source.asAndroidBitmap()
    val width = sourceBitmap.width
    val height = sourceBitmap.height
    val pixels = IntArray(width * height)
    sourceBitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    val quantized = quantizePixelsToPalette(pixels, paletteArgb(palette))
    val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    output.setPixels(quantized, 0, width, 0, 0, width, height)
    return output.asImageBitmap()
}

/**
 * Draws subtle horizontal CRT scanlines over an image after its normal content.
 * Spacing is kept in dp so the lines stay similar at thumbnail and full-screen
 * sizes without affecting the cached cover image.
 */
internal fun Modifier.crtScanlines(alpha: Float = 0.25f): Modifier = drawWithContent {
    drawContent()
    val step = 2.5.dp.toPx()
    if (step <= 0f) return@drawWithContent
    val thickness = 0.5.dp.toPx().coerceAtLeast(1f)
    val color = Color.Black.copy(alpha = alpha)
    var y = 0f
    while (y <= size.height) {
        drawLine(
            color = color,
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = thickness,
        )
        y += step
    }
}
