package com.isycat.cardstudio.kit.ui

import com.isycat.cardstudio.kit.editor.CardDocument
import com.isycat.cardstudio.kit.editor.TestCard
import com.isycat.cardstudio.kit.editor.testSession

/** A test card open in an editor, with no pictures. */
internal fun testDocument(): CardDocument<TestCard> = testSession().editor
