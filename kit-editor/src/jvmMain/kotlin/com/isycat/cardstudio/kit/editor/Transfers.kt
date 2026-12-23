package com.isycat.cardstudio.kit.editor

import com.isycat.cardstudio.kit.platform.received
import java.awt.datatransfer.Transferable

/** Takes [transferable], dropped on the editor or handed over from AWT, as [CardActions.drop] takes a drop. */
fun CardActions<*>.drop(transferable: Transferable) = drop { transferable.received() }
