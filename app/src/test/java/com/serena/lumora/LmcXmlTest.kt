package com.serena.lumora

import com.serena.lumora.data.config.LmcProfile
import com.serena.lumora.data.config.LmcXml
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The LMC8.4 profile bridge: values Lumora can honour must be parsed and clamped,
 * and anything it cannot honour must be recorded rather than silently dropped.
 */
class LmcXmlTest {

    private val lmcXml = """
        <?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
        <LMC_Config>
          <profile_name>Kanpur Night</profile_name>
          <device_hint>Redmi Note 10 Pro</device_hint>
          <frame_count>7</frame_count>
          <hdr_mode>hdr1</hdr_mode>
          <exposure_compensation>-0.4</exposure_compensation>
          <contrast>0.35</contrast>
          <saturation>0.2</saturation>
          <sharpness>1.4</sharpness>
          <denoise_luma>0.8</denoise_luma>
          <denoise_chroma>1.2</denoise_chroma>
          <awb_gain_r>1.08</awb_gain_r>
          <awb_gain_g>1.0</awb_gain_g>
          <awb_gain_b>0.94</awb_gain_b>
          <sabre_motion_detection>1</sabre_motion_detection>
          <rangefinder_model>pixel6</rangefinder_model>
        </LMC_Config>
    """.trimIndent()

    @Test
    fun `parses the values Lumora can honour`() {
        val p = LmcXml.parse(lmcXml, "fallback")
        assertEquals("Kanpur Night", p.name)
        assertEquals(7, p.frames)
        assertEquals("hdr1", p.hdr)
        assertEquals(-0.4f, p.exposure, 0.001f)
        assertEquals(0.35f, p.contrast, 0.001f)
        assertEquals(1.08f, p.awbR, 0.001f)
        assertEquals(0.94f, p.awbB, 0.001f)
        assertTrue("sharpness 1.4/2 should parse as 0.7", (p.sharpen - 0.7f) < 0.01f)
        assertEquals("lmc-xml", p.source)
    }

    @Test
    fun `out of range values are clamped instead of trusted`() {
        val hostile = lmcXml
            .replace("<sharpness>1.4</sharpness>", "<sharpness>99</sharpness>")
            .replace("<awb_gain_r>1.08</awb_gain_r>", "<awb_gain_r>8.0</awb_gain_r>")
            .replace("<frame_count>7</frame_count>", "<frame_count>400</frame_count>")
        val p = LmcXml.parse(hostile, "fallback")
        assertTrue("sharpen out of range: ${p.sharpen}", p.sharpen in 0f..1f)
        assertTrue("awbR out of range: ${p.awbR}", p.awbR in 0.5f..2f)
        assertTrue("frames out of range: ${p.frames}", p.frames in 1..9)
    }

    @Test
    fun `unmapped engine parameters are reported, not dropped`() {
        val p = LmcXml.parse(lmcXml, "fallback")
        assertTrue("expected sabre/rangefinder to be listed as unmapped: ${p.unmapped}",
            p.unmapped.any { it.contains("sabre") } && p.unmapped.any { it.contains("rangefinder") })
    }

    @Test
    fun `missing document falls back safely`() {
        val p = LmcXml.parse("<LMC_Config></LMC_Config>", "Empty")
        assertEquals("Empty", p.name)
        assertEquals(5, p.frames)
        assertEquals("hdr2", p.hdr)
    }

    @Test
    fun `lumora json profile round trips every tuning value`() {
        val original = LmcProfile(
            name = "Street", frames = 7, hdr = "hdr1", exposure = 0.25f, contrast = 0.4f,
            awbR = 1.05f, awbB = 0.92f, sharpen = 0.6f, denoiseLuma = 0.2f,
            denoiseChroma = 0.75f, noiseRead = 0.006f, noiseShot = 0.03f, blackLevel = -0.02f,
            filter = "cinemaTeal", grain = 0.3f
        )
        val json = Json.encodeToString(LmcProfile.serializer(), original)
        val back = Json.decodeFromString(LmcProfile.serializer(), json)
        assertEquals(original, back)
    }
}
