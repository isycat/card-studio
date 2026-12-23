package com.isycat.cardstudio.kit.pictures

/**
 * What a card's picture at [index] (0 the bottom of the stack) is called among [count]: numbered as the Artwork list
 * shows them, top of the stack first, so the top picture is "Picture 1". The list, the picture's settings, its outline
 * on the card and its layer in a layered export all call it the same.
 */
fun pictureName(index: Int, count: Int): String = "Picture ${count - index}"
