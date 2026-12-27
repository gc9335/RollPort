package studio.rollport

import java.util.Locale

enum class ZFamily { FX, DX, CINEMA }

/** The user's body choice is a display preference, never a camera identity or a capability list. */
enum class ZBody(val label: String, val family: ZFamily) {
    Z9("Z 9", ZFamily.FX),
    Z8("Z 8", ZFamily.FX),
    Z7II("Z 7II", ZFamily.FX),
    Z7("Z 7", ZFamily.FX),
    Z6III("Z 6III", ZFamily.FX),
    Z6II("Z 6II", ZFamily.FX),
    Z6("Z 6", ZFamily.FX),
    Z5IIC("Z 5IIC", ZFamily.FX),
    Z5II("Z 5II", ZFamily.FX),
    Z5("Z 5", ZFamily.FX),
    ZF("Z f", ZFamily.FX),
    Z70("Z 70", ZFamily.DX),
    Z50II("Z 50II", ZFamily.DX),
    Z50("Z 50", ZFamily.DX),
    Z30("Z 30", ZFamily.DX),
    ZFC("Z fc", ZFamily.DX),
    ZR("ZR", ZFamily.CINEMA);

    val displayName: String get() = "Nikon $label"

    companion object {
        private val serialSuffix = Regex("""[_-]\d{5,}$""")
        private val separators = Regex("""[\s-]+""")
        private val byCode = entries.associateBy { it.name }
        private val generations = mapOf(
            "Z7_2" to Z7II, "Z6_2" to Z6II, "Z6_3" to Z6III,
            "Z5_2" to Z5II, "Z5_2C" to Z5IIC, "Z50_2" to Z50II
        )

        // PTP model strings, USB product names and wireless names use different separators.
        // Match the entire code so a future Z 70 variant cannot silently turn into a Z 7.
        fun recognize(value: String?): ZBody? {
            val code = value?.trim()?.uppercase(Locale.ROOT)?.removePrefix("NIKON")
                ?.replace(serialSuffix, "")?.replace(separators, "")
                ?.replace("Ⅲ", "III")?.replace("Ⅱ", "II") ?: return null
            return generations[code.replace("Z_", "Z")] ?: byCode[code.replace("_", "")]
        }
    }
}
