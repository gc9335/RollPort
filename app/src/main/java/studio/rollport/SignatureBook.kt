package studio.rollport

import android.content.Context

data class SavedSignature(val name: String, val font: SignatureFont)

internal fun cleanSignature(input: String): String {
    val text = input.filterNot { it.isISOControl() || it == '\u2028' || it == '\u2029' }.trim()
    return if (text.codePointCount(0, text.length) <= 32) text else text.take(text.offsetByCodePoints(0, 32))
}

internal fun List<SavedSignature>.withSignature(
    signature: SavedSignature, replacing: String? = null
): List<SavedSignature> {
    val name = cleanSignature(signature.name)
    if (name.isBlank()) return this
    val previous = replacing?.let(::cleanSignature)
    return listOf(signature.copy(name = name)) + filterNot { it.name == name || it.name == previous }
}

// Separators are control characters removed by cleanSignature. Names may contain spaces and punctuation.
internal fun List<SavedSignature>.encodeSignatures() = joinToString("\n") { it.font.name + "\t" + it.name }

internal fun decodeSignatures(encoded: String): List<SavedSignature> =
    encoded.lineSequence().mapNotNull { record ->
        val name = cleanSignature(record.substringAfter('\t', ""))
        if (name.isBlank()) return@mapNotNull null
        val font = SignatureFont.entries.firstOrNull { it.name == record.substringBefore('\t') }
        SavedSignature(name, font ?: SignatureFont.WEN_KAI)
    }.distinctBy { it.name }.toList()

/** The leading entry is the active signature. Frame export and the editor use the same preferences. */
class SignatureBook(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("frame", Context.MODE_PRIVATE)

    fun list(): List<SavedSignature> {
        val stored = prefs.getString(SIGNATURES, null)
        if (stored != null) return decodeSignatures(stored)
        val legacy = cleanSignature(prefs.getString("signature", "").orEmpty())
        if (legacy.isBlank()) return emptyList()
        val font = SignatureFont.entries.firstOrNull { it.name == prefs.getString("script", "") }
        return listOf(SavedSignature(legacy, font ?: SignatureFont.WEN_KAI))
    }

    fun save(signature: SavedSignature, replacing: String? = null): List<SavedSignature> {
        val current = list()
        val updated = current.withSignature(signature, replacing)
        if (updated === current) return current
        return store(updated, visible = true)
    }

    fun remove(name: String): List<SavedSignature> {
        val current = list()
        val key = cleanSignature(name)
        val updated = current.filterNot { it.name == key }
        if (current.size == updated.size) return current
        return store(updated, prefs.getBoolean("signed", false))
    }

    fun setVisible(visible: Boolean) {
        prefs.edit().putBoolean("signed", visible && list().isNotEmpty()).apply()
    }

    private fun store(entries: List<SavedSignature>, visible: Boolean): List<SavedSignature> {
        val active = entries.firstOrNull()
        prefs.edit().putString(SIGNATURES, entries.encodeSignatures())
            .putString("signature", active?.name.orEmpty())
            .putString("script", (active?.font ?: SignatureFont.WEN_KAI).name)
            .putBoolean("signed", visible && active != null)
            .apply()
        return entries
    }

    private companion object {
        const val SIGNATURES = "signatures_v1"
    }
}
