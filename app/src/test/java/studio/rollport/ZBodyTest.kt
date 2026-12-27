package studio.rollport

import org.junit.Assert.*
import org.junit.Test

class ZBodyTest {
    @Test fun allBodiesHaveDistinctStableKeysAndRoundTrip() {
        assertEquals(17, ZBody.entries.size)
        assertEquals(mapOf(ZFamily.FX to 11, ZFamily.DX to 5, ZFamily.CINEMA to 1),
            ZBody.entries.groupingBy { it.family }.eachCount())
        for (body in ZBody.entries) {
            assertEquals(body, ZBody.recognize(body.name))
            assertEquals(body, ZBody.recognize(body.label))
            assertEquals(body, ZBody.recognize(body.displayName))
            assertEquals(body, ZBody.recognize(body.displayName.lowercase() + "_0000001"))
            assertEquals(body.displayName, RollState(body = body).camera)
        }
    }

    @Test fun understandsNikonNamesAndGenerationNumbers() {
        val names = mapOf(
            "NIKON Z 7_2" to ZBody.Z7II, "NIKON Z 6_2" to ZBody.Z6II,
            "NIKON Z6_3" to ZBody.Z6III, "Z_6_3_0000001" to ZBody.Z6III,
            "Nikon Z5_2" to ZBody.Z5II, "NIKON Z5_2C" to ZBody.Z5IIC,
            "NIKON Z50_2" to ZBody.Z50II, "Z 50 Ⅱ" to ZBody.Z50II,
            "Z 6Ⅲ" to ZBody.Z6III, "Z_30-0000001" to ZBody.Z30,
            " Nikon Z fc  " to ZBody.ZFC, "Z f" to ZBody.ZF,
            "Z 70" to ZBody.Z70, "NIKON Z R" to ZBody.ZR
        )
        for ((name, body) in names) assertEquals(name, body, ZBody.recognize(name))
    }

    @Test fun unknownNamesCannotStealASelectionByPrefix() {
        for (value in listOf(null, "", "Nikon", "Z", "Z 62", "Z 700", "Z 6_4", "Z fc PRO",
            "Z 9II", "OTHER Z 30", "NIKON Z 30 · TEST", "NIKON D750", "Z 5III")) {
            assertNull(value, ZBody.recognize(value))
        }
        assertEquals(ZBody.Z30, RollState().body)
        assertEquals(ZBody.ZFC, RollState(body = ZBody.ZFC).copy(link = Link.BLE).body)
    }
}
