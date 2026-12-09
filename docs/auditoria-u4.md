# Auditoría técnica — Unidad 4 (TI 3042)

**Commit base auditado:** `d541c26` (`feat: update telemetry interval to 1s and sensor logic`)
**Estado:** auditoría cerrada con correcciones aplicadas en el árbol de trabajo.
**Método:** lectura del código real contrastada contra lo que declara `README.md`, más
compilación de firmware (`pio run`), pruebas unitarias de la app (`testDebugUnitTest`) y
pruebas de reglas de Firestore (`firestore.test.js`).

## Resumen

| Criterio | Peso | Estado | Observación |
|---|---:|---|---|
| 3.1.1.1 Protocolo con comandos definidos | 4,2 | CUMPLE | Whitelist y firma verificadas antes de ejecutar. |
| 3.1.1.2 Integridad de tramas | 4,2 | CUMPLE | Bordes, 512 B, descarte hasta `\n` (corregido) y tipos estrictos. |
| 3.1.1.3 Reconexión con espera creciente | 4,8 | CUMPLE | `1→2→4→8→16→30 s` con despertar por monitor de red. |
| 3.1.1.4 Persistencia en flash del ESP32 | 4,8 | CUMPLE | LittleFS + NVS, FIFO 120, escritura espaciada. |
| 3.1.2.5 Orden de la app y respuesta | 4,8 | CUMPLE | Cadena UI → socket → GPIO 2 → ACK verificada. |
| 3.1.2.6 ACK/ERR y hora | 4,8 | CUMPLE | Parseo firmado, hora local y registro en Room. |
| 3.1.2.7 Room offline y sincronización | 5,4 | CUMPLE | Clave de deduplicación corregida (colisión tras reinicio). |
| 3.1.3.8 Telemetría periódica | 4,2 | CUMPLE | `millis()` con intervalo configurable; jitter acotado por ciclo. |
| 3.1.3.9 Validación de órdenes | 4,2 | CUMPLE | `UNKNOWN_CMD`, `INVALID_VALUE`, `OUT_OF_RANGE`; token numérico estricto. |
| 3.1.3.10 Cálculo de energía | 3,6 | CUMPLE | Tabla corregida a datasheet (122,45 mA; 19,6 h teóricas). |
| 3.1.4.11 Controles de seguridad | 4,8 | CUMPLE | HMAC, Keystore, reglas por `uid`, sin credenciales en el repo. |
| 3.1.4.12 Datos personales | 4,2 | CUMPLE | Inventario y aislamiento; falta borrado de cuenta (mejora). |
| 3.1.4.13 Plan de contingencia | 3,0 | CUMPLE | Cinco escenarios respaldados por el código. |
| 3.1.4.14 Compatibilidad | 3,0 | CUMPLE | `minSdk 26`, `targetSdk 36`, ABIs explícitas y tres dispositivos. |

**Resultado:** 14 de 14 criterios acreditables en el estado final del repositorio.

---

## Correcciones aplicadas

| # | Archivo | Cambio | Motivo |
|---|---|---|---|
| 1 | `app/build.gradle.kts` | El plugin de Google Services solo se aplica si existe `google-services.json` | El build fallaba con el archivo ausente; la app ahora compila y muestra un aviso en lugar de romper. |
| 2 | `AuthHelper.kt`, `MainActivity.kt` | Resolución opcional del `default_web_client_id` y pantalla de configuración faltante | Evita excepciones cuando el proyecto se compila sin Firebase. |
| 3 | `data/DedupKey.kt`, `TelemetrySyncRepository.kt` | Clave `rd_<seq>_<uptimeMs>_<recordedAtMillis>` | Un reinicio del ESP32 reutilizaba `seq` y `uptimeMs` y la lectura nueva se descartaba por conflicto. |
| 4 | `ProtocolCodec.kt` | Se elimina la aceptación de tramas sin `type` y sin HMAC | El modo degradado contradecía la promesa de autenticación por trama. |
| 5 | `ProtocolCodec.kt` | `intervalMs` validado en `1000..60000`; tipos estrictos; límite de 512 bytes | Paridad con el firmware y rechazo de tramas corruptas. |
| 6 | `firmware/src/network_link.cpp` | Bandera de descarte hasta el siguiente `\n` tras superar 512 bytes | La cola de una trama sobredimensionada se evaluaba como trama nueva. |
| 7 | `firmware/src/protocol.cpp` | El token numérico debe terminar en delimitador JSON | Rechaza `"seq":1x`, que antes se leía como `1`. |
| 8 | `LocalNetworkMonitor.kt` | Se elimina un `if/else` con ramas idénticas | Limpieza sin cambio de comportamiento. |
| 9 | `README.md` | Timeout real (70 s), consumo con CP2102 a 20 mA, dispositivo físico, integrantes | La documentación ahora coincide con el código. |
| 10 | `ProtocolAndSecurityTest.kt`, `DedupKeyTest.kt` | Pruebas de las correcciones | 11 pruebas unitarias, 0 fallos. |

## Evidencia de ejecución

- **Firmware:** `pio run` → `SUCCESS`; flash 72,2 % (946.140 B), RAM 14,4 % (47.224 B), sin advertencias con `-Wall -Wextra`.
- **App:** `./gradlew :app:testDebugUnitTest` → `BUILD SUCCESSFUL`; 11 pruebas, 0 fallos.
- **Firestore:** `firestore.test.js` → 4 suites de reglas aprobadas.

## Observaciones que quedan como mejora (no bloquean la rúbrica)

1. **Borrado de cuenta:** las reglas permiten `delete` al dueño, pero la app solo cierra sesión.
2. **Drenado de la cola:** cada lote de 3 registros reescribe el archivo completo; con 120 registros son ~40 reescrituras. Aceptable, pero conviene reescribir una sola vez al final.
3. **Escritura TCP no verificada:** `client.print()` no compara bytes escritos; una escritura parcial perdería la trama.
4. **`delay(25)` en el loop:** agrega una granularidad de ~25 ms al período de telemetría (2,5 % con 1 s).
5. **Reloj de la app:** la deduplicación usa `recordedAtMillis` del teléfono; un `bootId` del nodo sería más robusto que el reloj.
6. **`command_logs`:** `seq` se reinicia con el ViewModel y el `UPDATE` filtra por `userId+seq`, por lo que un historial viejo podría reescribirse. Impacta el historial, no la operación.
7. **Parser JSON del firmware:** es un extractor de campos sobre trama autenticada, no un validador de gramática JSON completa; la validación estricta ocurre en la app.
