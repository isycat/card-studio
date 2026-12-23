package com.isycat.cardstudio.ui

import com.isycat.cardstudio.Card
import com.isycat.cardstudio.CardLayer
import com.isycat.cardstudio.core.ImageSource
import com.isycat.cardstudio.core.LayerImage
import com.isycat.cardstudio.core.LayerTag
import com.isycat.cardstudio.plugin.PluginCard
import java.io.File

/**
 * [this] as one of the app's cards: each layer tagged as the plugin says, from the file or web address it names, or
 * pasted under the card's name. Its pixels aren't stored anywhere yet, so a project saves a copy.
 */
internal fun PluginCard.toCard(): Card = Card(
    0,
    layers.map { layer ->
        val from = layer.source?.trim()?.takeIf { it.isNotEmpty() }
        val source =
            when {
                from == null -> ImageSource.Pasted(name)
                from.startsWith("http://", ignoreCase = true) || from.startsWith("https://", ignoreCase = true) -> ImageSource.FromWeb(from)
                else -> ImageSource.FromFile(File(from))
            }
        CardLayer(LayerImage(source, layer.image, stored = null), LayerTag(layer.tag.trim()), tagSetByUser = true)
    },
)
