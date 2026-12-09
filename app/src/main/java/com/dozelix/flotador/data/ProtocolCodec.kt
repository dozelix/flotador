package com.dozelix.flotador.data

import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

sealed interface ParsedInboundFrame {
    data class Telemetry(
        val seq: Long,
        val nivel: String,
        val arriba: Boolean?,
        val abajo: Boolean?,
        val ledMode: String?,
        val intervalMs: Int?,
        val bufferedFromFlash: Boolean,
        val uptimeMs: Long
    ) : ParsedInboundFrame

    data class Ack(
        val seq: Long,
        val cmd: String,
        val detail: String,
        val uptimeMs: Long
    ) : ParsedInboundFrame

    data class Err(
        val seq: Long,
        val cmd: String,
        val reason: String,
        val uptimeMs: Long
    ) : ParsedInboundFrame
}

sealed interface InboundParseOutcome {
    data class Valid(val frame: ParsedInboundFrame) : InboundParseOutcome
    data class Rejected(val reason: String) : InboundParseOutcome
}

object ProtocolCodec {

    private val ALLOWED_LED_MODES = setOf("AUTO", "ON", "OFF")
    private const val MIN_INTERVAL_MS = 1_000
    private const val MAX_INTERVAL_MS = 60_000
    private const val MAX_FRAME_BYTES = 512

    fun computeHmacHex(canonicalPayload: String, secret: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        val keySpec = SecretKeySpec(secret.toByteArray(StandardCharsets.UTF_8), "HmacSHA256")
        mac.init(keySpec)
        val digest = mac.doFinal(canonicalPayload.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString(separator = "") { "%02x".format(it) }
    }

    fun verifyHmac(canonicalPayload: String, receivedHex: String, secret: String): Boolean {
        if (!LocalWifiConfig.isStrongSecret(secret)) return false
        val cleanRx = receivedHex.trim().lowercase()
        if (cleanRx.length != 64) return false
        val expected = computeHmacHex(canonicalPayload, secret.trim())
        return MessageDigest.isEqual(
            expected.toByteArray(StandardCharsets.US_ASCII),
            cleanRx.toByteArray(StandardCharsets.US_ASCII)
        )
    }

    fun buildSignedCommandFrame(
        seq: Long,
        cmd: String,
        value: String,
        secret: String
    ): String {
        val cleanCmd = cmd.trim()
        val cleanVal = value.trim()
        val canonical = "CMD|$seq|$cleanCmd|$cleanVal"
        val hmac = computeHmacHex(canonical, secret.trim())
        val json = JSONObject().apply {
            put("type", "CMD")
            put("seq", seq)
            put("cmd", cleanCmd)
            put("value", cleanVal)
            put("hmac", hmac)
        }
        return json.toString() + "\n"
    }

    fun parseInboundLine(rawLine: String, hmacSecret: String): InboundParseOutcome {
        val trimmed = rawLine.trim()
        if (trimmed.toByteArray(StandardCharsets.UTF_8).size > MAX_FRAME_BYTES) {
            return InboundParseOutcome.Rejected("FRAME_TOO_LONG")
        }
        if (trimmed.length < 2 || !trimmed.startsWith("{") || !trimmed.endsWith("}")) {
            return InboundParseOutcome.Rejected("MALFORMED_BOUNDARY")
        }

        val json = try {
            JSONObject(trimmed)
        } catch (_: Exception) {
            return InboundParseOutcome.Rejected("INVALID_JSON")
        }

        val type = json.optString("type", "").trim().uppercase()
        if (type.isEmpty()) {
            // Sin `type` no hay HMAC verificable: se rechaza siempre.
            return InboundParseOutcome.Rejected("MISSING_TYPE_OR_HMAC")
        }

        if (!LocalWifiConfig.isStrongSecret(hmacSecret)) {
            return InboundParseOutcome.Rejected("SECRET_NOT_CONFIGURED")
        }

        val rxHmac = json.optString("hmac", "")
        return when (type) {
            "TELEMETRY" -> parseTelemetryFrame(json, rxHmac, hmacSecret)
            "ACK" -> parseAckFrame(json, rxHmac, hmacSecret)
            "ERR" -> parseErrFrame(json, rxHmac, hmacSecret)
            else -> InboundParseOutcome.Rejected("UNKNOWN_TYPE")
        }
    }

    private fun parseTelemetryFrame(
        json: JSONObject,
        rxHmac: String,
        secret: String
    ): InboundParseOutcome {
        if (!json.has("seq") || !json.has("arriba") || !json.has("abajo") || !json.has("uptimeMs")) {
            return InboundParseOutcome.Rejected("MISSING_FIELDS")
        }
        // Tipos estrictos: un campo corrupto no debe coercionarse a un valor "razonable".
        if (json.opt("seq") !is Number || json.opt("uptimeMs") !is Number ||
            json.opt("arriba") !is Boolean || json.opt("abajo") !is Boolean
        ) {
            return InboundParseOutcome.Rejected("INVALID_FIELD_TYPE")
        }
        if (json.has("buffered") && json.opt("buffered") !is Boolean) {
            return InboundParseOutcome.Rejected("INVALID_FIELD_TYPE")
        }
        if (json.has("intervalMs") && json.opt("intervalMs") !is Number) {
            return InboundParseOutcome.Rejected("INVALID_FIELD_TYPE")
        }
        if (json.has("nivel") && json.opt("nivel") !is String) {
            return InboundParseOutcome.Rejected("INVALID_FIELD_TYPE")
        }
        val seq = json.optLong("seq", -1L)
        if (seq <= 0L) return InboundParseOutcome.Rejected("INVALID_SEQ")

        val arriba = json.optBoolean("arriba")
        val abajo = json.optBoolean("abajo")
        val ledMode = json.optString("led", "AUTO").trim().uppercase()
        if (ledMode !in ALLOWED_LED_MODES) return InboundParseOutcome.Rejected("INVALID_LED")

        val intervalMs = json.optInt("intervalMs", 1000)
        if (intervalMs !in MIN_INTERVAL_MS..MAX_INTERVAL_MS) {
            return InboundParseOutcome.Rejected("INVALID_INTERVAL")
        }
        val buffered = json.optBoolean("buffered", false)
        val uptimeMs = json.optLong("uptimeMs", -1L)
        if (uptimeMs < 0L) return InboundParseOutcome.Rejected("INVALID_UPTIME")

        val resolvedNivel = when {
            arriba && abajo -> "LLENO"
            !arriba && abajo -> "MEDIO"
            !arriba && !abajo -> "SECO"
            else -> "FALLA"
        }
        val declaredNivel = json.optString("nivel", "").trim().uppercase()
        if (declaredNivel.isNotEmpty() && declaredNivel != resolvedNivel) {
            return InboundParseOutcome.Rejected("INCONSISTENT_LEVEL")
        }

        val canonical = "TELEMETRY|$seq|$resolvedNivel|$arriba|$abajo|$ledMode|$intervalMs|$buffered|$uptimeMs"
        if (!verifyHmac(canonical, rxHmac, secret)) {
            return InboundParseOutcome.Rejected("INVALID_HMAC")
        }

        return InboundParseOutcome.Valid(
            ParsedInboundFrame.Telemetry(
                seq = seq,
                nivel = resolvedNivel,
                arriba = arriba,
                abajo = abajo,
                ledMode = ledMode,
                intervalMs = intervalMs,
                bufferedFromFlash = buffered,
                uptimeMs = uptimeMs
            )
        )
    }

    private fun parseAckFrame(
        json: JSONObject,
        rxHmac: String,
        secret: String
    ): InboundParseOutcome {
        val seq = json.optLong("seq", -1L)
        val cmd = json.optString("cmd", "").trim()
        val detail = json.optString("detail", "").trim()
        val uptimeMs = json.optLong("uptimeMs", -1L)
        if (seq <= 0L || cmd.isEmpty() || uptimeMs < 0L) {
            return InboundParseOutcome.Rejected("INVALID_ACK_FIELDS")
        }
        val canonical = "ACK|$seq|$cmd|$detail|$uptimeMs"
        if (!verifyHmac(canonical, rxHmac, secret)) {
            return InboundParseOutcome.Rejected("INVALID_HMAC")
        }
        return InboundParseOutcome.Valid(
            ParsedInboundFrame.Ack(
                seq = seq,
                cmd = cmd,
                detail = detail,
                uptimeMs = uptimeMs
            )
        )
    }

    private fun parseErrFrame(
        json: JSONObject,
        rxHmac: String,
        secret: String
    ): InboundParseOutcome {
        val seq = json.optLong("seq", -1L)
        val cmd = json.optString("cmd", "").trim()
        val reason = json.optString("reason", "").trim()
        val uptimeMs = json.optLong("uptimeMs", -1L)
        if (cmd.isEmpty() || uptimeMs < 0L) {
            return InboundParseOutcome.Rejected("INVALID_ERR_FIELDS")
        }
        val canonical = "ERR|$seq|$cmd|$reason|$uptimeMs"
        if (!verifyHmac(canonical, rxHmac, secret)) {
            return InboundParseOutcome.Rejected("INVALID_HMAC")
        }
        return InboundParseOutcome.Valid(
            ParsedInboundFrame.Err(
                seq = seq,
                cmd = cmd,
                reason = reason,
                uptimeMs = uptimeMs
            )
        )
    }
}
