package com.isycat.cardstudio.ui

import toolkit.appshell.keys.KeyAction
import toolkit.appshell.keys.KeyChord
import toolkit.appshell.keys.KeyContext
import toolkit.appshell.keys.KeyDeclaration
import java.awt.event.KeyEvent

/**
 * The keys that act on the print sheet, which the keys page lists under "Print sheet" and the person can change. Copy,
 * Cut, Paste, Delete, Select all, Undo, Redo, Save and the tab keys are the host's own commands.
 */
object SheetKeys {
    private val sheet = KeyContext("sheet", "Print sheet")

    private fun key(id: String, title: String, explains: String, vararg defaults: KeyChord) =
        KeyDeclaration(id, title, explains, sheet, defaults.toList())

    private fun ctrl(key: Int, shift: Boolean = false) = KeyChord(key, control = true, shift = shift)

    val deselect = key("deselect", "Deselect", "Deselects the cards and clears the measurement", KeyChord(KeyEvent.VK_ESCAPE))
    val export = key("export", "Export", "Runs the first export on the export button", ctrl(KeyEvent.VK_E))
    val measure = key("measure", "Measure", "Starts or stops measuring on the sheet", KeyChord(KeyEvent.VK_M))
    val fit = key("fit", "Fit the page", "Fits the page to the view", ctrl(KeyEvent.VK_0), ctrl(KeyEvent.VK_NUMPAD0))
    val actualSize =
        key("actual-size", "Actual pixels", "Shows the sheet at one screen pixel per pixel", ctrl(KeyEvent.VK_1), ctrl(KeyEvent.VK_NUMPAD1))
    val zoomIn = key(
        "zoom-in",
        "Zoom in",
        "Zooms the sheet in",
        ctrl(KeyEvent.VK_EQUALS),
        ctrl(KeyEvent.VK_EQUALS, shift = true),
        ctrl(KeyEvent.VK_PLUS),
        ctrl(KeyEvent.VK_ADD),
    )
    val zoomOut = key("zoom-out", "Zoom out", "Zooms the sheet out", ctrl(KeyEvent.VK_MINUS), ctrl(KeyEvent.VK_SUBTRACT))

    val declared: List<KeyDeclaration> = listOf(deselect, export, measure, fit, actualSize, zoomIn, zoomOut)

    /** The keys of the sheet showing [view], run on [actions]' project. */
    fun actions(actions: Actions, view: SheetView): List<KeyAction> = listOf(
        KeyAction(deselect) {
            actions.clearSelection()
            view.measure.clear()
        },
        KeyAction(export) { actions.exportAll() },
        KeyAction(measure) { view.measure.toggle() },
        KeyAction(fit) { view.fit() },
        KeyAction(actualSize) { view.native() },
        KeyAction(zoomIn) { view.zoomIn() },
        KeyAction(zoomOut) { view.zoomOut() },
    )
}
