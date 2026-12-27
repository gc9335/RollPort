package studio.rollport

import org.junit.Assert.*
import org.junit.Test

class SignatureBookTest {
    private val first = SavedSignature("林 · 照片", SignatureFont.MA_SHAN)
    private val second = SavedSignature("R. Port", SignatureFont.KALAM)

    @Test fun profilesRetainOrderAndFontsAcrossReloads() {
        val values = listOf(first).withSignature(second).withSignature(first.copy(font = SignatureFont.WEN_KAI))
        assertEquals(listOf(first.copy(font = SignatureFont.WEN_KAI), second), values)
        assertEquals(values, decodeSignatures(values.encodeSignatures()))
        assertEquals(SignatureFont.WEN_KAI, FrameSpec().font)
        assertEquals(7, SignatureFont.entries.map { it.fontRes }.distinct().size)
    }

    @Test fun renamingToExistingNameKeepsOneEntryAndCancelIsSafe() {
        val values = listOf(first, second)
        assertEquals(listOf(first), values.withSignature(first, replacing = second.name))
        assertSame(values, values.withSignature(first.copy(name = " \r\n "), replacing = first.name))
        assertEquals("林墨", cleanSignature(" \n林\t墨\u2028 "))
        assertEquals(listOf(second), decodeSignatures("damaged\n" + listOf(second).encodeSignatures()))
        assertTrue(decodeSignatures("").isEmpty())
    }

    @Test fun unicodeSignaturesHaveOneLineAndThirtyTwoCompleteCodePoints() {
        val long = "山".repeat(31) + "𠮷" + "野"
        assertEquals(long.dropLast(1), cleanSignature(long))
        val symbol = SavedSignature("   A|B\\C : X / 📷 \n", SignatureFont.SACRAMENTO)
        val saved = emptyList<SavedSignature>().withSignature(symbol)
        assertEquals("A|B\\C : X / 📷", saved.single().name)
        assertEquals(saved, decodeSignatures(saved.encodeSignatures()))
        assertEquals(SignatureFont.WEN_KAI, decodeSignatures("LEGACY\t雨").single().font)
    }

    @Test fun exportedTextMatchesTheSavedNameOnlyWhenEnabled() {
        val spec = FrameSpec(fields = emptySet(), signature = first.name, font = first.font)
        assertTrue(spec.imprint(CaptureInfo(), null).blank)
        assertEquals(first.name, spec.copy(showSignature = true).imprint(CaptureInfo(), null).signature)
    }
}
