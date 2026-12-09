package com.dozelix.flotador

import com.dozelix.flotador.data.InboundParseOutcome
import com.dozelix.flotador.data.LocalWifiConfig
import com.dozelix.flotador.data.ParsedInboundFrame
import com.dozelix.flotador.data.ProtocolCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolAndSecurityTest {

    private val testSecret = "Flotador_Test_Token_2026_Secure!"

    @Test
    fun rejectsFactoryAndWeakSecrets() {
        assertFalse(LocalWifiConfig.isStrongSecret("1234"))
        assertFalse(LocalWifiConfig.isStrongSecret("0000"))
        assertFalse(LocalWifiConfig.isStrongSecret("123456"))
        assertFalse(LocalWifiConfig.isStrongSecret("password"))
        assertFalse(LocalWifiConfig.isStrongSecret("tu_clave"))
        assertFalse(LocalWifiConfig.isStrongSecret("aaaaaaaaaaaa"))
        assertFalse(LocalWifiConfig.isStrongSecret("short_123"))

        assertTrue(LocalWifiConfig.isStrongSecret(testSecret))
        assertTrue(LocalWifiConfig.isStrongSecret(LocalWifiConfig.generateSecureSecret()))
    }

    @Test
    fun signedCommandFrameHasClearBoundariesAndValidHmac() {
        val frame = ProtocolCodec.buildSignedCommandFrame(
            seq = 101L,
            cmd = "SET_LED",
            value = "ON",
            secret = testSecret
        )
        assertTrue(frame.startsWith("{"))
        assertTrue(frame.endsWith("}\n"))
        assertTrue(frame.contains("\"type\":\"CMD\""))
        assertTrue(frame.contains("\"hmac\""))
    }

    @Test
    fun parsesValidSignedTelemetryAckAndErrFrames() {
        val telemetryHmac = ProtocolCodec.computeHmacHex(
            "TELEMETRY|14|MEDIO|false|true|AUTO|1000|true|18400",
            testSecret
        )
        val telemetryJson =
            """{"type":"TELEMETRY","seq":14,"nivel":"MEDIO","arriba":false,"abajo":true,"led":"AUTO","intervalMs":1000,"buffered":true,"uptimeMs":18400,"hmac":"$telemetryHmac"}"""

        val tOutcome = ProtocolCodec.parseInboundLine(telemetryJson, testSecret)
        assertTrue(tOutcome is InboundParseOutcome.Valid)
        val tFrame = (tOutcome as InboundParseOutcome.Valid).frame as ParsedInboundFrame.Telemetry
        assertEquals("MEDIO", tFrame.nivel)
        assertEquals(1000, tFrame.intervalMs)
        assertTrue(tFrame.bufferedFromFlash)

        val ackHmac = ProtocolCodec.computeHmacHex("ACK|101|SET_LED|LED=ON|19120", testSecret)
        val ackJson = """{"type":"ACK","seq":101,"cmd":"SET_LED","detail":"LED=ON","uptimeMs":19120,"hmac":"$ackHmac"}"""
        val aOutcome = ProtocolCodec.parseInboundLine(ackJson, testSecret)
        assertTrue(aOutcome is InboundParseOutcome.Valid)

        val errHmac = ProtocolCodec.computeHmacHex("ERR|102|SET_INTERVAL|OUT_OF_RANGE|19200", testSecret)
        val errJson = """{"type":"ERR","seq":102,"cmd":"SET_INTERVAL","reason":"OUT_OF_RANGE","uptimeMs":19200,"hmac":"$errHmac"}"""
        val eOutcome = ProtocolCodec.parseInboundLine(errJson, testSecret)
        assertTrue(eOutcome is InboundParseOutcome.Valid)
        assertEquals("OUT_OF_RANGE", ((eOutcome as InboundParseOutcome.Valid).frame as ParsedInboundFrame.Err).reason)
    }

    @Test
    fun rejectsTruncatedOrTamperedFramesWithoutCrashing() {
        val cutFrame = """{"type":"TELEMETRY","seq":14,"nivel":"MEDIO""""
        val cutOutcome = ProtocolCodec.parseInboundLine(cutFrame, testSecret)
        assertTrue(cutOutcome is InboundParseOutcome.Rejected)

        val badHmacJson =
            """{"type":"TELEMETRY","seq":14,"nivel":"MEDIO","arriba":false,"abajo":true,"led":"AUTO","intervalMs":1000,"buffered":false,"uptimeMs":18400,"hmac":"0000000000000000000000000000000000000000000000000000000000000000"}"""
        val badHmacOutcome = ProtocolCodec.parseInboundLine(badHmacJson, testSecret)
        assertTrue(badHmacOutcome is InboundParseOutcome.Rejected)
        assertEquals("INVALID_HMAC", (badHmacOutcome as InboundParseOutcome.Rejected).reason)
    }

    @Test
    fun rejectsUnsignedFramesEvenWithoutConfiguredSecret() {
        // Sin `type` no hay HMAC verificable: no se acepta ni en modo degradado.
        val legacyJson = """{"nivel":"MEDIO","arriba":false,"abajo":true}"""
        val withStrong = ProtocolCodec.parseInboundLine(legacyJson, testSecret)
        assertTrue(withStrong is InboundParseOutcome.Rejected)
        assertEquals("MISSING_TYPE_OR_HMAC", (withStrong as InboundParseOutcome.Rejected).reason)

        val withoutSecret = ProtocolCodec.parseInboundLine(legacyJson, "")
        assertTrue(withoutSecret is InboundParseOutcome.Rejected)
        assertEquals("MISSING_TYPE_OR_HMAC", (withoutSecret as InboundParseOutcome.Rejected).reason)
    }

    @Test
    fun rejectsTelemetryWithIntervalOutOfRange() {
        val hmac = ProtocolCodec.computeHmacHex(
            "TELEMETRY|15|MEDIO|false|true|AUTO|999999|false|19500",
            testSecret
        )
        val json =
            """{"type":"TELEMETRY","seq":15,"nivel":"MEDIO","arriba":false,"abajo":true,"led":"AUTO","intervalMs":999999,"buffered":false,"uptimeMs":19500,"hmac":"$hmac"}"""
        val outcome = ProtocolCodec.parseInboundLine(json, testSecret)
        assertTrue(outcome is InboundParseOutcome.Rejected)
        assertEquals("INVALID_INTERVAL", (outcome as InboundParseOutcome.Rejected).reason)
    }

    @Test
    fun rejectsOversizedAndMistypedFrames() {
        val oversized = "{" + "\"pad\":\"" + "a".repeat(600) + "\"}"
        val tooLong = ProtocolCodec.parseInboundLine(oversized, testSecret)
        assertTrue(tooLong is InboundParseOutcome.Rejected)
        assertEquals("FRAME_TOO_LONG", (tooLong as InboundParseOutcome.Rejected).reason)

        val mistypedHmac = ProtocolCodec.computeHmacHex(
            "TELEMETRY|16|SECO|false|false|AUTO|1000|false|20000",
            testSecret
        )
        val mistyped =
            """{"type":"TELEMETRY","seq":16,"arriba":"x","abajo":false,"led":"AUTO","intervalMs":1000,"buffered":false,"uptimeMs":20000,"hmac":"$mistypedHmac"}"""
        val badType = ProtocolCodec.parseInboundLine(mistyped, testSecret)
        assertTrue(badType is InboundParseOutcome.Rejected)
        assertEquals("INVALID_FIELD_TYPE", (badType as InboundParseOutcome.Rejected).reason)
    }

    @Test
    fun softApDefaultsAndHostNormalization() {
        assertEquals("192.168.4.1", LocalWifiConfig.DEFAULT_HOST)
        assertEquals(44820, LocalWifiConfig.DEFAULT_PORT)
        assertEquals("192.168.4.1", LocalWifiConfig().effectiveHost)
        assertEquals(
            "192.168.4.1",
            LocalWifiConfig.normalizeLoadedHost("192.168.1.50", useCustomHost = false)
        )
        assertEquals(
            "192.168.4.55",
            LocalWifiConfig.normalizeLoadedHost("192.168.4.55", useCustomHost = true)
        )
    }
}
