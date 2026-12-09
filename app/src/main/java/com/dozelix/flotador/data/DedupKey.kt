package com.dozelix.flotador.data

/**
 * Construye la clave de deduplicación de una lectura.
 *
 * La clave debe ser estable ante reintentos de sincronización (misma lectura,
 * misma clave) pero distinta entre sesiones del ESP32: al reiniciarse, `seq` y
 * `uptimeMs` vuelven a empezar, por eso se incluye `recordedAtMillis`, que se
 * fija una sola vez al recibir la trama.
 */
object DedupKey {

    fun build(seq: Long, uptimeMs: Long, recordedAtMillis: Long, nivel: String): String =
        if (seq > 0L) {
            "rd_${seq}_${uptimeMs}_${recordedAtMillis}"
        } else {
            "rd_legacy_${recordedAtMillis}_${nivel}"
        }
}
