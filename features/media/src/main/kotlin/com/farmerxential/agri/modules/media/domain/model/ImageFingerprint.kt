package com.farmerxential.agri.modules.media.domain.model

import java.awt.Image
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import javax.imageio.ImageIO

/**
 * The two fingerprints of an image, and the distance between two of them.
 *
 * Pure functions over bytes — no Spring, no repository, no I/O beyond decoding what it was handed —
 * so the interesting part is testable without a database or an upload.
 *
 * Both are blocking and one of them decodes the whole image, so callers run this on
 * [kotlinx.coroutines.Dispatchers.IO]. MediaService already has such a block for the EXIF read.
 */
object ImageFingerprint {

    /**
     * The exact fingerprint. Catches the file uploaded a second time unchanged, which is what a
     * hurried agent actually does, and cannot be fooled — but one re-save, one recompression, one
     * pixel of difference and it is a different hash. That is what [perceptual] is for.
     */
    fun sha256(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)

    /**
     * A 64-bit difference hash: shrink to 9x8 greyscale, then set one bit per adjacent horizontal
     * pair for "is the left pixel brighter than the right".
     *
     * dHash rather than the DCT-based pHash. pHash is a little more robust and needs a 32x32 DCT
     * written out by hand; dHash is the six lines below and survives what actually happens to a
     * recycled photograph — re-encoding, resizing, a change of brightness. Neither survives a
     * heavy crop, and nothing here pretends to.
     *
     * Returns null when the bytes do not decode. The caller stores null rather than a zero: zero is
     * a legitimate hash (a uniformly increasing gradient) and would collide with every other
     * failure.
     */
    fun perceptual(bytes: ByteArray): Long? {
        val source = runCatching {
            ImageIO.read(ByteArrayInputStream(bytes))
        }.getOrNull() ?: return null

        // TYPE_BYTE_GRAY does the greyscale conversion in the blit, so there is no per-pixel
        // luminance arithmetic to get subtly wrong. SCALE_AREA_AVERAGING because the default
        // nearest-neighbour picks single pixels, which makes the hash depend on where the sampling
        // grid happens to land and defeats the resize-tolerance this exists for.
        val small = BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_BYTE_GRAY)
        val graphics = small.createGraphics()
        try {
            graphics.drawImage(source.getScaledInstance(WIDTH, HEIGHT, Image.SCALE_AREA_AVERAGING), 0, 0, null)
        } finally {
            graphics.dispose()
        }

        var hash = 0L
        var bit = 0
        for (y in 0 until HEIGHT) {
            for (x in 0 until WIDTH - 1) {
                // The blue channel of a grey pixel is its luminance; all three are equal.
                val left = small.getRGB(x, y) and 0xFF
                val right = small.getRGB(x + 1, y) and 0xFF
                if (left > right) hash = hash or (1L shl bit)
                bit++
            }
        }
        return hash
    }

    /**
     * How many of the 64 bits differ. 0 is the same image; single digits are the same photograph
     * after a round trip through a messaging app; anything past the low teens is two pictures of
     * the same kind of thing, which in a corpus of maize plots and sky is most of them.
     */
    fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /** 9 wide so that eight horizontal comparisons per row give exactly 64 bits over eight rows. */
    private const val WIDTH = 9
    private const val HEIGHT = 8
}
