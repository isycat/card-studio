package com.isycat.cardstudio.host

import com.isycat.cardstudio.config.ConfigUtils
import com.isycat.cardstudio.io.CardIo
import com.isycat.cardstudio.plugin.MicroAppHost
import com.isycat.cardstudio.plugin.PluginCard
import com.isycat.cardstudio.ui.toCard
import java.io.File

/**
 * What a plugin sees of the app: the sheet in front, the status bar, a folder of its own and ways to hand it cards. A card
 * it sends while no sheet is in front starts one.
 */
internal class StudioHost(private val services: StudioServices, private val appId: String) : MicroAppHost {
    override val projectName: String get() = services.frontSheet()?.state?.projectName.orEmpty()
    override val cardCount: Int get() = services.frontSheet()?.state?.cards?.size ?: 0

    override fun showStatus(message: String) = services.statusLine.show(message)

    override val configDir: File get() = ConfigUtils.getConfigFile("plugins/${File(appId).name}").apply { mkdirs() }

    override fun addCard(card: PluginCard) {
        val context = checkNotNull(services.context) { "no document is open to send a card from" }
        val sheet = services.frontSheet() ?: SheetDocument(services, services.newState()).also(context::show)
        sheet.state.importCards(listOf(card.toCard()))
        context.show(sheet)
    }

    override fun writeCardFile(file: File, card: PluginCard) = CardIo.write(card.toCard(), file)
}
