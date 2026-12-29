@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.cardstudio.modules.entry

import com.isycat.cardstudio.cards.PictureStage
import com.isycat.cardstudio.cards.PictureTile
import com.isycat.cardstudio.cards.PlacedPicture
import com.isycat.cardstudio.modules.ViewPlaced
import com.isycat.cardstudio.modules.ViewTile
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toLong
import org.jetbrains.skia.Image
import org.jetbrains.skia.Picture
import org.jetbrains.skia.PictureRecorder
import org.jetbrains.skia.Rect

/** The pictures a view's editor placed under its drawing, kept until the program has read them. [changed] hears of others. */
internal class Stage(private val changed: () -> Unit) : PictureStage {
    /** An image's pixels, which a recording of it keeps though the editor closes the image. */
    private class Held(val id: Long, val keeps: Picture, val address: Long, val rowBytes: Int)

    private val held = HashMap<PictureTile, Held>()
    private var shown = emptySet<PictureTile>()
    private var next = 0L

    var placed: List<ViewPlaced> = emptyList()
        private set

    override fun show(pictures: List<PlacedPicture>) {
        shown = pictures.flatMapTo(HashSet()) { it.tiles }
        placed = pictures.map { picture ->
            val tiles = picture.tiles.map { it to held.getOrPut(it) { hold(it.image) } }
            ViewPlaced(
                tiles.map { (_, its) -> its.id },
                tiles.map { (tile, its) -> ViewTile(tile.x, tile.y, tile.image.width, tile.image.height, its.address, its.rowBytes) },
                picture.left,
                picture.top,
                picture.scale,
                picture.hole,
            )
        }
        changed()
    }

    private fun hold(image: Image): Held {
        val recorder = PictureRecorder()
        recorder.beginRecording(Rect.makeWH(image.width.toFloat(), image.height.toFloat())).drawImage(image, 0f, 0f)
        val keeps = recorder.finishRecordingAsPicture()
        recorder.close()
        val pixels = checkNotNull(image.peekPixels()) { "a placed picture has no pixels" }
        return Held(++next, keeps, pixels.addr.toLong(), pixels.rowBytes)
    }

    /** Lets go what shows no more. */
    fun release() {
        for (tile in held.keys.filter { it !in shown }) held.remove(tile)?.keeps?.close()
    }

    fun close() {
        shown = emptySet()
        placed = emptyList()
        release()
    }
}
