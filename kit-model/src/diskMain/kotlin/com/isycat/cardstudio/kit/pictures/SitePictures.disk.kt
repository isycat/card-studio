package com.isycat.cardstudio.kit.pictures

import com.isycat.cardstudio.kit.io.HostingSettings
import com.isycat.cardstudio.kit.io.PackStore

actual suspend fun sitePicture(pack: String, path: String): PictureFile? = PackStore.shared?.file(pack, path)?.let(::PictureFile)

actual val sitePacksKnown: Boolean get() = HostingSettings.shared.packsUrl != null
