package com.farmerxential.agri.media

import com.farmerxential.agri.modules.media.domain.model.ImageFingerprint
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/**
 * The two properties the duplicate check rests on: the exact hash must be exact, and the perceptual
 * hash must survive what actually happens to a recycled photograph while still telling two
 * different photographs apart.
 */
class ImageFingerprintTest {

    /** A deterministic image with real structure — a flat colour hashes to nothing interesting. */
    private fun gradient(width: Int, height: Int, seed: Int): BufferedImage {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val v = ((x * 7 + y * 13 + seed * 29) % 256)
                image.setRGB(x, y, Color(v, (v * 3) % 256, (v * 5) % 256).rgb)
            }
        }
        return image
    }

    private fun encode(image: BufferedImage, format: String = "png", quality: Float? = null): ByteArray {
        val out = ByteArrayOutputStream()
        if (quality == null) {
            ImageIO.write(image, format, out)
        } else {
            val writer = ImageIO.getImageWritersByFormatName("jpg").next()
            val params = writer.defaultWriteParam.apply {
                compressionMode = javax.imageio.ImageWriteParam.MODE_EXPLICIT
                compressionQuality = quality
            }
            ImageIO.createImageOutputStream(out).use { stream ->
                writer.output = stream
                writer.write(null, javax.imageio.IIOImage(image, null, null), params)
            }
            writer.dispose()
        }
        return out.toByteArray()
    }

    @Test
    fun `the same bytes hash the same, and one changed byte does not`() {
        val bytes = encode(gradient(64, 64, seed = 1))
        val other = encode(gradient(64, 64, seed = 2))

        assertThat(ImageFingerprint.sha256(bytes)).isEqualTo(ImageFingerprint.sha256(bytes))
        assertThat(ImageFingerprint.sha256(bytes)).isNotEqualTo(ImageFingerprint.sha256(other))
    }

    @Test
    fun `the perceptual hash survives a resize and a recompression`() {
        // The whole point of carrying a second hash: this is what a photo looks like after a trip
        // through a messaging app, and sha256 says it is a completely different file.
        val original = gradient(200, 200, seed = 7)
        val resaved = BufferedImage(100, 100, BufferedImage.TYPE_INT_RGB).also { small ->
            val g = small.createGraphics()
            g.drawImage(original.getScaledInstance(100, 100, java.awt.Image.SCALE_SMOOTH), 0, 0, null)
            g.dispose()
        }

        val a = ImageFingerprint.perceptual(encode(original))
        val b = ImageFingerprint.perceptual(encode(resaved, "jpg", quality = 0.6f))

        assertThat(a).isNotNull()
        assertThat(b).isNotNull()
        assertThat(ImageFingerprint.sha256(encode(original)))
            .isNotEqualTo(ImageFingerprint.sha256(encode(resaved, "jpg", quality = 0.6f)))
        assertThat(ImageFingerprint.hammingDistance(a!!, b!!)).isLessThanOrEqualTo(6)
    }

    @Test
    fun `two different images are further apart than the near-duplicate threshold`() {
        val a = ImageFingerprint.perceptual(encode(gradient(120, 120, seed = 3)))!!
        val b = ImageFingerprint.perceptual(encode(gradient(120, 120, seed = 40)))!!

        assertThat(ImageFingerprint.hammingDistance(a, b)).isGreaterThan(6)
    }

    @Test
    fun `bytes that are not an image produce no perceptual hash rather than zero`() {
        // Zero is a legitimate hash. Returning it on failure would make every unreadable file a
        // duplicate of every other unreadable file.
        assertThat(ImageFingerprint.perceptual("not an image".toByteArray())).isNull()
    }
}
