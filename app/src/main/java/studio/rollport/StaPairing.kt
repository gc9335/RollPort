package studio.rollport

import java.io.IOException

/** Only accept a well-formed numeric Nikon challenge. The user must read it on the camera. */
internal fun pairingDigits(bytes: ByteArray): String {
    val fail = "无法识别此固件的配对信息，请用相机热点直连"
    requireTransfer(bytes.size >= 8, fail)
    val count = bytes.little().int
    requireTransfer(count in 4..8 && bytes.size >= 4 + count, fail)
    val values = bytes.copyOfRange(4, 4 + count)
    val base = when {
        values.all { it.toInt() in 0..9 } -> 0
        values.all { it.toInt() in 48..57 } -> 48
        else -> throw IOException(fail)
    }
    return values.joinToString("") { (it.toInt() - base).toString() }
}

internal fun Set<Int>.isStaPairingProfile(): Boolean =
    0x952b in this && 0x935a in this && (0x1007 !in this || 0x1008 !in this || 0x1009 !in this)
