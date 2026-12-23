package com.isycat.cardstudio.plugin

import java.awt.image.BufferedImage

/**
 * A card a plugin made, to add to the sheet ([MicroAppHost.addCard]) or write as a `.cscard` file. [name] names the
 * card's file when it's exported.
 */
class PluginCard(val name: String, val layers: List<PluginLayer>)

/**
 * One of a [PluginCard]'s images at full print size (44.494 px a millimetre: a 63 x 88 mm card is 2803 x 3915 px), and its [tag]: "Color", "Overlay",
 * "White", "Depth" or a custom tag's name. [source] is where it came from, shown as the layer's source: a file's path
 * or a web address.
 */
class PluginLayer(val tag: String, val image: BufferedImage, val source: String? = null)
