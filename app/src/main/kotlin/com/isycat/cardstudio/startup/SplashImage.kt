package com.isycat.cardstudio.startup

import java.io.File
import javax.imageio.ImageIO

/**
 * Writes the splash image to the file named by the first argument. The build runs it (`gradlew :app:splashImage`) and
 * puts the image beside the exe, which passes it to the JVM with `-splash:`, so it shows the moment the JVM starts.
 */
fun main(args: Array<String>) {
    val out = File(requireNotNull(args.firstOrNull()) { "Where to write the splash image" })
    out.parentFile?.mkdirs()
    check(ImageIO.write(SplashArt.image(Startup.FIRST_STEP), "png", out)) { "No PNG writer" }
}
