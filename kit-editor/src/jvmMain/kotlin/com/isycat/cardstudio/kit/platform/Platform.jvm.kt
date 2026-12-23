package com.isycat.cardstudio.kit.platform

import androidx.compose.ui.input.pointer.PointerIcon
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.awt.Cursor
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

actual val ioDispatcher: CoroutineDispatcher get() = Dispatchers.IO

actual fun currentTimeMillis(): Long = System.currentTimeMillis()

private const val TIMEOUT_SECONDS = 30L
private val OK_STATUSES = 200..299
private val http: HttpClient by lazy { HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build() }

actual suspend fun fetchBytes(url: String, userAgent: String?): ByteArray {
    val request =
        HttpRequest.newBuilder(URI(url)).timeout(Duration.ofSeconds(TIMEOUT_SECONDS)).apply {
            userAgent?.let { header("User-Agent", it) }
        }.GET().build()
    val response = http.send(request, HttpResponse.BodyHandlers.ofByteArray())
    check(response.statusCode() in OK_STATUSES) { "The web address answered ${response.statusCode()}" }
    return response.body()
}

actual fun plainNumber(value: Double, decimals: Int): String =
    BigDecimal(value).setScale(decimals, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

actual val MovePointer: PointerIcon = PointerIcon(Cursor(Cursor.MOVE_CURSOR))
