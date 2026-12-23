package eu.logophilia.embers.ui.theme

import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CrtCoverTest {

    @Test
    fun `palette colours map to themselves`() {
        for (palette in listOf(C64Palette, ZxSpectrumPalette)) {
            val paletteArgb = paletteArgb(palette)
            val quantized = quantizePixelsToPalette(paletteArgb, paletteArgb)
            assertEquals(paletteArgb.toList(), quantized.toList())
        }
    }

    @Test
    fun `quantization only emits exact palette RGB values`() {
        val inputs = intArrayOf(
            0xFF000000.toInt(),
            0xFFFFFFFF.toInt(),
            0xFF123456.toInt(),
            0xFFE44C9A.toInt(),
            0xFF00FF00.toInt(),
            0xFF808080.toInt(),
            0xFFC8B273.toInt(),
        )
        for (palette in listOf(C64Palette, ZxSpectrumPalette)) {
            val allowedRgb = palette.map { it.toArgb() and 0x00FFFFFF }.toSet()
            val output = quantizePixelsToPalette(inputs, paletteArgb(palette))
            output.forEach { pixel ->
                assertTrue((pixel and 0x00FFFFFF) in allowedRgb)
            }
        }
    }

    @Test
    fun `quantization picks the nearest palette colour`() {
        val zx = paletteArgb(ZxSpectrumPalette)
        // Exact and near-exact Spectrum colours resolve to their bright variants.
        assertEquals(
            listOf(0xFF00FF00, 0xFF0000D7, 0xFFD7D700, 0xFFFFFFFF).map { it.toInt() },
            quantizePixelsToPalette(
                intArrayOf(
                    0xFF00FF00.toInt(),
                    0xFF0000D7.toInt(),
                    0xFFD7D700.toInt(),
                    0xFFFFFFFF.toInt(),
                ),
                zx,
            ).toList(),
        )

        val c64 = paletteArgb(C64Palette)
        assertEquals(
            listOf(0xFF000000, 0xFFFFFFFF, 0xFF444444).map { it.toInt() },
            quantizePixelsToPalette(
                intArrayOf(
                    0xFF010101.toInt(),
                    0xFFFEFEFE.toInt(),
                    0xFF404040.toInt(),
                ),
                c64,
            ).toList(),
        )
    }

    @Test
    fun `quantization preserves alpha`() {
        val output = quantizePixelsToPalette(
            intArrayOf(0x80123456.toInt()),
            paletteArgb(C64Palette),
        )
        assertEquals(0x80, output.single() ushr 24)
    }

    @Test
    fun `empty palette is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            quantizePixelsToPalette(intArrayOf(0xFF000000.toInt()), IntArray(0))
        }
    }
}
