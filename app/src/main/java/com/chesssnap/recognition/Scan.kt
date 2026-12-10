package com.chesssnap.recognition

/**
 * One photograph or gallery image chosen by the owner, and the single attempt to read a Position
 * from it (see `app/CONTEXT.md`).
 *
 * The image is the encoded JPEG the owner chose or photographed, turned upright the way they framed
 * it and held in memory for as long as the screens that need it: nothing is written to storage and
 * nothing is uploaded (ADR-0003). Two Scans are the same Scan when they hold the same bytes, so a
 * screen test can compare them.
 */
class Scan(val image: ByteArray) {

    override fun equals(other: Any?): Boolean = other is Scan && image.contentEquals(other.image)

    override fun hashCode(): Int = image.contentHashCode()

    override fun toString(): String = "Scan(${image.size} bytes of image)"
}
