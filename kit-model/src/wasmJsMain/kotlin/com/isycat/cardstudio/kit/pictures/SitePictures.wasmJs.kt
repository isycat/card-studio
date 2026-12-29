package com.isycat.cardstudio.kit.pictures

import com.isycat.cardstudio.kit.platform.PackSite

actual suspend fun sitePicture(pack: String, path: String): PictureFile? = SiteLoading.during { PackSite.picture(pack, path) }

actual val sitePacksKnown: Boolean get() = true
