package com.admknight.veylroute

import org.junit.Assert.*
import org.junit.Test

class BridgeAssistTest {
    private val cert = "A".repeat(70)
    private val obfs4 = "obfs4 192.0.2.10:443 ${"0123456789abcdef".repeat(2)}01234567 cert=$cert iat-mode=0"
    private val webtunnel = "webtunnel 192.0.2.20:443 ${"89abcdef01234567".repeat(2)}89abcdef url=https://example.org/path ver=0.0.1"

    @Test fun keepsOnlyValidLinesAndPicksMode() {
        val json = """{"settings":[{"bridges":{"type":"obfs4","source":"bridgedb","bridge_strings":["$obfs4","obfs4 not a bridge","meek_lite 192.0.2.1:2 x url=a"]}},
            {"bridges":{"type":"snowflake","source":"builtin"}}],"country":"pk"}"""
        val r = BridgeAssist.parse(json)
        assertEquals(listOf(obfs4), r.lines)
        assertEquals(listOf("obfs4","snowflake"), r.recommended)
        assertEquals(BridgePolicy.OBFS4, BridgeAssist.mode(r))
        val mixed = BridgeAssist.parse("""{"settings":[{"bridges":{"type":"webtunnel","bridge_strings":["$webtunnel"]}},{"bridges":{"type":"obfs4","bridge_strings":["$obfs4"]}}]}""")
        assertEquals(2, mixed.lines.size)
        assertEquals(BridgePolicy.AUTO, BridgeAssist.mode(mixed))
    }

    @Test fun errorsAndEmptyAnswersAreSafe() {
        assertThrows(IllegalArgumentException::class.java) { BridgeAssist.parse("""{"errors":[{"code":400,"detail":"x"}]}""") }
        assertTrue(BridgeAssist.parse("{}").lines.isEmpty())
        assertEquals(BridgePolicy.AUTO, BridgeAssist.mode(BridgeAssist.parse("{}")))
        assertEquals("{}", BridgeAssist.requestBody(null))
        assertEquals("{\"country\":\"pk\"}", BridgeAssist.requestBody("PK"))
    }
}
