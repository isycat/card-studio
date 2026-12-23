package com.isycat.cardstudio.core

/** The reference frame cards are laid out in, e.g. the printed sheet. */
data class PageFrame(val name: String, val widthMm: Double, val heightMm: Double) {
    init {
        require(widthMm > 0 && heightMm > 0) { "Page size must be positive, was ${widthMm}x$heightMm mm" }
    }

    val widthPx: Int get() = Units.mmToPxRounded(widthMm)
    val heightPx: Int get() = Units.mmToPxRounded(heightMm)

    fun rotated(): PageFrame = copy(widthMm = heightMm, heightMm = widthMm)

    companion object {
        val A4 = PageFrame("A4", 210.0, 297.0)
        val US_LETTER = PageFrame("US Letter", 215.9, 279.4)
        val DEFAULT = A4
        val PRESETS = listOf(A4, US_LETTER)

        fun custom(widthMm: Double, heightMm: Double) = PageFrame("Custom", widthMm, heightMm)
    }
}
