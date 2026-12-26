package com.isycat.cardstudio.kit.pictures

import com.isycat.cardstudio.kit.platform.PackSite

actual suspend fun sitePicture(pack: String, path: String): PictureFile? = PackSite.picture(pack, path)
