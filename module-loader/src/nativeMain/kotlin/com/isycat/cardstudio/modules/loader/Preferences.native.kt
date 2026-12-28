package com.isycat.cardstudio.modules.loader

import toolkit.files.Preferences

internal actual fun preferencesPlace(preferences: Preferences): String = preferences.directory.text
