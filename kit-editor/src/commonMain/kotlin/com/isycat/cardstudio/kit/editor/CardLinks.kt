package com.isycat.cardstudio.kit.editor

import com.isycat.cardstudio.kit.platform.Deflate
import kotlin.io.encoding.Base64

/**
 * A card as a link to the web app: `<site>/#c=<payload>`. The card is in the address's fragment, so it never reaches a
 * server. The payload is a format version (a byte), then, deflated, the generator's id and the card as its own file
 * has it (only what differs from a new card), all in URL-safe Base64 without padding. A later format gets a new
 * version; an older app turns it down rather than misread it.
 */
object CardLinks {
    const val VERSION: Byte = 1
    const val FRAGMENT = "c="

    private val base64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    /** A card opened from a link: the [generatorId] whose tab it opens in, and the [card] as its file has it. */
    data class Linked(val generatorId: String, val card: String)

    /** The link to [card] (its file's text) in the generator [generatorId], at [site]. */
    fun link(site: String, generatorId: String, card: String): String =
        "${site.substringBefore('#')}#$FRAGMENT${payload(generatorId, card)}"

    /** The payload a link carries after `#c=`. */
    fun payload(generatorId: String, card: String): String =
        base64.encode(byteArrayOf(VERSION) + Deflate.compress("$generatorId\n$card".encodeToByteArray()))

    /**
     * The card a link's fragment ([fragment], with or without its `#`) carries; null when it isn't a card link at all.
     * Fails, saying why, when it is one but can't be read: damaged, or from a later version.
     */
    fun read(fragment: String): Linked? {
        val payload = fragment.removePrefix("#").takeIf { it.startsWith(FRAGMENT) }?.removePrefix(FRAGMENT) ?: return null
        val bytes = runCatching { base64.decode(payload) }.getOrElse { error("The link is damaged") }
        check(bytes.isNotEmpty()) { "The link is damaged" }
        check(bytes[0] == VERSION) { "The link is from a newer version of cardSTUDIO" }
        val text = runCatching {
            Deflate.decompress(bytes.copyOfRange(1, bytes.size)).decodeToString()
        }.getOrElse { error("The link is damaged") }
        val generatorId = text.substringBefore('\n', missingDelimiterValue = "")
        check(generatorId.isNotEmpty()) { "The link is damaged" }
        return Linked(generatorId, text.substringAfter('\n'))
    }
}
