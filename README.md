# Flotador — Monitor IoT Dual de Nivel de Estanque

Sistema de monitoreo de nivel de estanque en red Wi-Fi local mediante **ESP32 DevKit V1** con dos flotadores magnéticos (superior e inferior) y una aplicación Android (**Kotlin + Jetpack Compose**) con comunicación JSON bidireccional autenticada por **HMAC-SHA256**, almacenamiento temporal sin conexión en **Room (SQLite)** y **LittleFS**, cifrado de secretos en **Android Keystore** y respaldo en **Cloud Firestore**.

---

## 1. Datos del proyecto

| | |
|---|---|
| Integrantes | Samuel Y. Mendoza (desarrollo individual) |
| Sección | TI 3042 |
| Problema que resuelve | Evita que un estanque de agua se quede en seco o rebalse sin aviso oportuno, permitiendo conocer su estado en tiempo real y conservar historial incluso ante cortes de Wi-Fi o internet. |
| Qué hace el sistema | Mide dos niveles discretos mediante dos flotadores magnéticos (`LLENO`, `MEDIO`, `SECO`, `FALLA`), envía telemetría JSON periódica cada 1 s y recibe órdenes remotas de configuración y prueba sobre el LED integrado con validación y acuse `ACK`/`ERR`. |
| Placa | ESP32 DevKit V1 (`ESP-WROOM-32`, entorno PlatformIO `esp32doit-devkit-v1`) |
| Sensores | 2 × flotador magnético con rosca 10 mm e interruptor reed normal-abierto de 2 hilos (`GPIO 4` superior y `GPIO 5` inferior) |
| Actuadores | LED integrado de placa en `GPIO 2` (modos remotos `AUTO`, `ON` y `OFF` para diagnóstico visual y alarma) |
| Enlace | Wi-Fi SoftAP IEEE 802.11 b/g/n generado por el ESP32 (`192.168.4.1`, `WiFiServer` TCP en puerto `44820`); app Android como cliente TCP ligado al socket Wi-Fi (`NivelClient.kt`) |
| Quién hizo qué | Trabajo individual: Samuel Y. Mendoza — firmware/hardware (ESP32, sensores, protocolo), app Android (Kotlin, Compose, Room), integración Firebase y documentación. |

---

## 2. Esquema de conexiones

![Esquema de conexiones ESP32 DevKit V1 y dos flotadores](docs/esquema-arduino.svg)

| Pin ESP32 | Componente | Observación |
|---|---|---|
| `GPIO 4` + `GND` | Flotador magnético superior (rosca 10 mm, 2 hilos) | Configurado como `INPUT_PULLUP` (~45 kΩ interno a 3,3 V). Lógica invertida: `HIGH` (abierto al flotar) = agua presente en tope máximo (`arriba = true`); `LOW` (cerrado a `GND` mirando hacia el suelo) = sin agua (`arriba = false`). |
| `GPIO 5` + `GND` | Flotador magnético inferior (rosca 10 mm, 2 hilos) | Configurado como `INPUT_PULLUP` (~45 kΩ interno a 3,3 V). `LOW` = agua mínima presente (`abajo = true`); `HIGH` = nivel `SECO`. |
| `GPIO 2` | LED integrado en ESP32 DevKit V1 | Salida digital (`OUTPUT`) con resistencia limitadora de placa (~1 kΩ). Controlado por comando `SET_LED` (`AUTO` / `ON` / `OFF`). |
| `VIN / Micro-USB` + `GND` | Fuente USB fija de 5 V (`>= 1 A`) | Alimentación regulada a 3,3 V mediante AMS1117 integrado en la placa. Sin batería externa. |

### Lógica combinada de los dos flotadores

| Flotador superior (`GPIO 4`) | Flotador inferior (`GPIO 5`) | Estado reportado | Significado operativo |
|---|---|---|---|
| Abierto / `HIGH` (`true`) | Cerrado a `GND` / `LOW` (`true`) | `LLENO` | Nivel máximo alcanzado |
| Cerrado a `GND` / `LOW` (`false`) | Cerrado a `GND` / `LOW` (`true`) | `MEDIO` | Nivel operativo normal entre ambos sensores |
| Cerrado a `GND` / `LOW` (`false`) | Abierto / `HIGH` (`false`) | `SECO` | Estanque bajo nivel mínimo; dispara alerta visual y notificación |
| Abierto / `HIGH` (`true`) | Abierto / `HIGH` (`false`) | `FALLA` | Lectura físicamente inconsistente; advierte revisión mecánica o de cableado |

---

## 3. Protocolo de comunicación

**Formato de trama:** Objeto JSON en una sola línea con inicio explícito `{` y cierre explícito `}\n` (codificación UTF-8), autenticado con firma `hmac` SHA-256 en hexadecimal (64 caracteres).
**Largo máximo:** `512` bytes por línea en recepción (`MAX_RX_LINE_LEN` en `firmware/include/config.h`).
**Qué pasa con una trama incompleta o corrupta:** Si supera `512` bytes, carece de llaves de apertura/cierre `{...}`, falla el parseo JSON, no trae los campos obligatorios o falla la verificación HMAC en tiempo constante, la trama se descarta de inmediato sin accionar pines y, cuando corresponde en canal TCP, el firmware responde `{"type":"ERR",...}`.

| Dirección | Comando / Trama | Parámetros | Rango válido | Respuesta |
|---|---|---|---|---|
| App → ESP32 | `SET_LED` | `value` (`String`) | `"AUTO"`, `"ON"`, `"OFF"` | `ACK` (`LED=AUTO\|ON\|OFF`) o `ERR` (`INVALID_VALUE`) |
| App → ESP32 | `SET_INTERVAL` | `value` (`Int` en ms) | `1000` a `60000` (defecto `1000`) | `ACK` (`INTERVAL_MS=<n>`) o `ERR` (`OUT_OF_RANGE`) |
| App → ESP32 | `PING` | `value` (`String`) | Texto libre (p. ej. `"CHECK"`) | `ACK` (`PONG`) |
| App → ESP32 | Cualquier comando no definido | `value` libre | No aplica | `ERR` (`UNKNOWN_CMD`), no acciona ningún pin |
| ESP32 → App | `TELEMETRY` | `seq`, `nivel`, `arriba`, `abajo`, `led`, `intervalMs`, `buffered`, `uptimeMs`, `hmac` | `nivel` en `{LLENO, MEDIO, SECO, FALLA}`, `intervalMs` en `1000..60000` | La app valida HMAC, actualiza indicador en vivo con hora exacta y persiste en Room |

**Códigos de error:**
- En firmware ESP32: `INVALID_FRAME`, `INVALID_HMAC`, `INVALID_VALUE`, `OUT_OF_RANGE`, `UNKNOWN_CMD`.
- En app Android (`ProtocolCodec.kt`): `MALFORMED_BOUNDARY`, `INVALID_JSON`, `MISSING_TYPE_OR_HMAC`, `SECRET_NOT_CONFIGURED`, `UNKNOWN_TYPE`, `MISSING_FIELDS`, `INVALID_SEQ`, `INVALID_LED`, `INVALID_UPTIME`, `INCONSISTENT_LEVEL`, `INVALID_HMAC`, `INVALID_ACK_FIELDS`, `INVALID_ERR_FIELDS`.

### Ejemplos de tramas reales

- **Telemetría periódica (`ESP32 → App`, cada 1000 ms):**
  `{"type":"TELEMETRY","seq":14,"nivel":"MEDIO","arriba":false,"abajo":true,"led":"AUTO","intervalMs":1000,"buffered":false,"uptimeMs":18400,"hmac":"<64-hex>"}`
- **Orden firmada (`App → ESP32`):**
  `{"type":"CMD","seq":101,"cmd":"SET_LED","value":"ON","hmac":"<64-hex>"}`
- **Acuse positivo (`ESP32 → App`):**
  `{"type":"ACK","seq":101,"cmd":"SET_LED","detail":"LED=ON","uptimeMs":19120,"hmac":"<64-hex>"}`
- **Rechazo por validación (`ESP32 → App`):**
  `{"type":"ERR","seq":102,"cmd":"SET_INTERVAL","reason":"OUT_OF_RANGE","uptimeMs":19450,"hmac":"<64-hex>"}`

---

## 4. Seguridad

| # | Control | Cómo está aplicado (archivo/línea) | Cómo lo comprobaron |
|---|---|---|---|
| 1 | Cifrado hardware-backed de secretos locales con **Android Keystore (AES-256-GCM)** + identidad **Google Sign-In / Firestore Zero-Trust** | `app/src/main/java/com/dozelix/flotador/data/KeystoreCrypto.kt` (líneas 13–63), `LocalWifiConfigStore.kt` (líneas 70–122), `MainActivity.kt` (`CredentialManager`) y `firestore.rules` (líneas 19–108). | Verificado en pruebas automatizadas contra emulador Firestore (`firestore.test.js`: 4/4 suites aprobadas rechazando accesos de otro `uid`, campos extra y enumeraciones inválidas) y compilación en Android. |
| 2 | Autenticación e integridad **HMAC-SHA256** por trama TCP + rechazo estricto de credenciales débiles o de fábrica | `app/src/main/java/com/dozelix/flotador/data/ProtocolCodec.kt` (líneas 46–63, 151–211), `LocalWifiConfigStore.kt` (líneas 25–67), `firmware/src/security.cpp` (líneas 134–233) y `firmware/src/protocol.cpp` (líneas 120–214). | Probado con pruebas unitarias JVM en `ProtocolAndSecurityTest.kt` (`gradle :app:testDebugUnitTest` exitoso: acepta tramas con firma válida y descarta tramas manipuladas, truncadas o con claves débiles como `"1234"`). |

**Qué quedaría expuesto sin estos controles:** Sin la firma HMAC-SHA256 ni la clave WPA2 fuerte del punto de acceso (`AP_PASS >= 8` chars sin claves por defecto), cualquier dispositivo cercano podría asociarse al Wi-Fi AP o inyectar paquetes JSON falsificados al puerto `44820` para engañar al operador con falsas alarmas `SECO`/`LLENO` o enviar comandos `SET_LED` / `SET_INTERVAL` al ESP32. Sin aislamiento por `uid` en Firestore ni cifrado en Keystore, otros usuarios autenticados o procesos con lectura de preferencias podrían leer o alterar el historial remoto y extraer el secreto compartido del teléfono.

**Manejo de credenciales:** El firmware exige compilar con `firmware/include/secrets.h` (directiva `#if __has_include("secrets.h")` en `firmware/include/secrets_loader.h`, error de compilación si falta) e incluye `firmware/include/secrets.h.example` con marcadores falsos no operativos (`AP_SSID`, `AP_PASS`, `AP_PORT`, `HMAC_SHARED_SECRET`). Tanto `firmware/include/secrets.h`, `include/secrets.h`, `firmware/secrets.h`, `secrets.h`, `.env`, `*.keystore` como `google-services.json` están excluidos explícitamente en `.gitignore`. En el código no existen claves por defecto (`"1234"`, `"0000"`, `"12345678"`, `"password"`, `"TU_CLAVE"`) ni contraseñas quemadas; el ESP32 exige `AP_PASS >= 8` caracteres y ambas partes bloquean tokens HMAC menores a 12 caracteres.

**Alineación con ISO 27000:**
- **Mínimo privilegio:** las reglas de Firestore otorgan acceso exclusivamente al dueño (`request.auth.uid == userId`), prohíben `allow list` global en `/users/{userId}` y restringen las actualizaciones al perfil o al sello `syncedAt` en reintentos idempotentes. En Android se declaran solo los permisos que exige la conexión: red e internet, Wi-Fi (`NEARBY_WIFI_DEVICES` en Android 13+ y ubicación aproximada en versiones anteriores, requerida por la API de conexión a redes específicas) y `POST_NOTIFICATIONS`.
- **Superficie de ataque reducida:** el punto de acceso Wi-Fi del ESP32 está protegido con WPA2-PSK (sin salida a internet), no expone servidor HTTP ni puertos públicos, limita estaciones simultáneas (`max_connection = 4`), descarta la trama completa en cuanto supera 512 bytes (ignora el resto hasta el siguiente salto de línea, en `firmware/src/network_link.cpp`) y rechaza cualquier trama sin `type`, sin firma HMAC válida o con `intervalMs` fuera de `1000..60000 ms` antes de interpretar comandos.

---

## 5. Datos personales

| Dato | ¿Viaja por el enlace? | ¿Se guarda? ¿Dónde? | Cómo se protege |
|---|---|---|---|
| Identificador `uid`, nombre visible de perfil y nombre del estanque | No viaja por el TCP local del ESP32; solo hacia Cloud Firestore | Sí, en Firebase Authentication y Cloud Firestore (`/users/{uid}`) | Tránsito cifrado HTTPS/TLS de Firebase y reglas de seguridad estrictas por `uid` (`firestore.rules`). |
| Secreto compartido HMAC (`hmacSecret`) y configuración Wi-Fi local | No viaja en texto plano; solo se usa localmente para firmar/verificar | Sí, cifrado en disco del teléfono (`SharedPreferences`) y en `secrets.h` compilado del ESP32 | Cifrado en Android Keystore (`AES-256-GCM / NoPadding`, alias `flotador_secure_prefs_aes_key`); `secrets.h` ignorado en Git. |
| Lecturas técnicas del estanque (`nivel`, `arriba`, `abajo`, `seq`, hora) | Sí, como JSON por TCP Wi-Fi local (sin nombre ni correo ni ubicación) | Sí, en buffer temporal Room (`flotador_offline.db`), LittleFS del ESP32 (`/queue.jsonl`) y `/users/{uid}/readings` | Separadas de PII en el enlace LAN; autenticadas con HMAC-SHA256 en LAN y protegidas por TLS + `uid` al subir a Firestore. |

---

## 6. Reconexión y plan de contingencia

**Reconexión automática en la app:** `NivelClient.kt` ejecuta un bucle de conexión TCP en `Dispatchers.IO` ligado explícitamente al socket de la red Wi-Fi (`wifiNetwork.socketFactory`, evitando desvíos por datos móviles cuando el AP no tiene internet) hacia `192.168.4.1:44820`. Ante desconexión del ESP32 o caída del socket, reintenta automáticamente sin reiniciar la app duplicando la espera (`1 s → 2 s → 4 s → 8 s → 16 s → tope 30 s`) y despierta al instante cuando `LocalNetworkMonitor` detecta que el teléfono volvió a asociarse al AP. Para sincronizar lecturas pendientes desde Room hacia Cloud Firestore ante cortes de internet, aplica el mismo backoff `1 s → 30 s`. En el ESP32, el SoftAP (`192.168.4.1`) y `WiFiServer` permanecen activos escuchando nuevas conexiones de forma continua.

**Estados visibles en la pantalla:** `ESPERANDO` (cliente intentando enlazar al AP del ESP32), `LLENO`, `MEDIO`, `SECO` (con alerta visual y notificación local), `FALLA` (inconsistencia mecánica de sensores) y `SIN_SENAL` (aviso de enlace perdido con contador de espera `Reintento X s` y último estado conocido preservado).

**Plan de contingencia:**

| Falla | Qué detecta el sistema y cómo | Qué hace | Cómo se recupera |
|---|---|---|---|
| Se pierde el enlace app–ESP32 (desconexión en caliente o alejamiento del AP) | App captura `IOException`/`SocketException`/`EOF` en `NivelClient.kt` y aplica un timeout de lectura fijo de 70 s (`READ_TIMEOUT_MS`), holgado frente al intervalo máximo de telemetría (60 s). ESP32 detecta `!client.connected()` o `softAPgetStationNum() == 0`. | La app nunca sufre crash; muestra `SIN_SENAL` con contador de reintento conservando última lectura y hora. El ESP32 pasa LED en modo `AUTO` a parpadeo lento y encola lecturas en LittleFS. | La app reintenta con backoff `1..30 s` y se enlaza sola al volver el AP; el ESP32 vacía `/queue.jsonl` con bandera `buffered=true` sin reiniciar la app. |
| El ESP32 se apaga o reinicia | Caída del Wi-Fi AP y cierre del socket en `NivelClient.kt` (`SIN_SENAL`). | App avisa pérdida de señal e inicia backoff `1..30 s` sin perder historial en Room. Al volver energía, el ESP32 levanta el SoftAP y lee NVS (`interval_ms`, `led_mode`) restaurando el LED. | Apenas el teléfono reasocia al AP del ESP32, `LocalNetworkMonitor` despierta `NivelClient`, reanuda telemetría en vivo y vacía LittleFS. |
| La app se cierra o se cae | `WiFiServer` detecta `!client.connected()` en ESP32. | Las lecturas ya recibidas permanecen intactas en `flotador_offline.db` (Room). El ESP32 almacena lecturas locales en flash sin bloquear la supervisión. | Al reabrir la app, el usuario ve inmediatamente el historial local Room y el cliente TCP vuelve a conectarse a `192.168.4.1:44820` drenando LittleFS. |
| Sensor entrega datos inválidos o inconsistentes (`arriba=true` y `abajo=false`) | Firmware y `ProtocolCodec.kt` evalúan la combinación lógica de ambos pines (`GPIO 4` invertido y `GPIO 5`). | Se clasifica explícitamente como `FALLA`, enciende LED en modo `AUTO` y muestra banner ámbar de revisión en la pantalla principal. | Al destrabar o corregir el flotador, el siguiente ciclo de telemetría (`intervalMs`, 1 s por defecto) restablece `LLENO`, `MEDIO` o `SECO`. |
| Teléfono en Wi-Fi AP sin salida a internet (datos móviles apagados o sin señal) | `LocalNetworkMonitor` (`NET_CAPABILITY_VALIDATED == false`) detecta falta de internet en la red por defecto. | La app sigue operando 100 % contra `192.168.4.1` del ESP32 y acumula todas las lecturas en Room con `synced = 0`. | Si hay datos móviles activos sincroniza en paralelo por celular gracias a `wifiNetwork.socketFactory`; si no, sincroniza con backoff `1..30 s` al recuperar internet. |

**Estado seguro del actuador:** El único actuador del sistema es el LED indicador de diagnóstico en `GPIO 2` (sin bomba ni relé de potencia). Ante falla crítica (`SECO` o `FALLA`) en modo `AUTO`, permanece encendido fijo como señal de advertencia local; ante pérdida de enlace TCP con nivel normal, parpadea lentamente para indicar desconexión, y al reiniciar retoma el modo persistido en NVS (`AUTO` por defecto).

---

## 7. Almacenamiento temporal sin conexión

**En la app (Room/SQLite):** Cada lectura validada por HMAC se inserta inmediatamente en la base local `flotador_offline.db` (tabla `readings`, entidad `ReadingEntity`) con marca `synced = false (0)` y una clave única `dedupKey` (`rd_<seq>_<uptimeMs>_<recordedAtMillis>` con índice `unique = true` e inserción `OnConflictStrategy.IGNORE`; incluye el instante de recepción para que un reinicio del ESP32 —que reinicia `seq` y `uptimeMs`— no colisione con lecturas de la sesión anterior). Cada comando enviado y su posterior `ACK`/`ERR` se guardan en `command_logs`. Al haber conectividad validada a internet y sesión iniciada, `TelemetrySyncRepository` protege la subida mediante un `Mutex` y escribe en Cloud Firestore bajo `/users/{uid}/readings/{dedupKey}` usando `.set()` idempotente (si ocurre una caída a mitad de transferencia y se reintenta, sobrescribe el mismo documento sin duplicar registros) y luego marca `synced = true (1)` en Room conservando hasta 200 registros recientes locales.

**En el ESP32 (flash):**

| Dato | Valor |
|---|---|
| Mecanismo | `LittleFS` (`/queue.jsonl` para cola de lecturas sin enlace) y `Preferences` / NVS (para `interval_ms` y `led_mode`) |
| Tamaño de cada lectura | `~32 a 45 bytes` en línea compacta delimitada por `\|` (`seq\|nivel\|arriba\|abajo\|led\|intervalMs\|uptimeMs\n`) |
| Espacio asignado | Partición `LittleFS` estándar de `~1,5 MB` (en ESP32 de 4 MB Flash); archivo lógico acotado a `~5,4 KB` |
| Lecturas que caben | `120` lecturas (`MAX_BUFFERED_RECORDS = 120`) |
| Qué pasa cuando se llena | Opera como buffer circular FIFO: al alcanzar 120 registros descarta la mitad más antigua (60 registros) y conserva los 60 más recientes más el nuevo registro |
| Cómo se protege la flash del desgaste | Durante una desconexión **no escribe cada 1 s**: solo escribe en flash cuando cambia el estado (`LLENO`/`MEDIO`/`SECO`/`FALLA`) o como máximo cada `30 s` (`OFFLINE_FLASH_MIN_PERIOD_MS`), reduciendo en 30× las escrituras en estado estable y evitando reescribir el archivo en cada ciclo |
| Cómo se vacía al reconectar | Cuando `cliente.connected()` vuelve a ser `true`, `drainFlashBufferChunk()` envía lotes no bloqueantes de hasta 3 registros por iteración marcados con `"buffered":true` y elimina `/queue.jsonl` al completar la cola |

---

## 8. Consumo de energía

**Alimentación del prototipo:** Fuente USB regulada fija de `5 V` (`>= 1 A`, red domiciliaria). No utiliza batería externa ni powerbank.

| Componente | Estado | Corriente (mA) | Fuente del dato | % del tiempo en ese estado | Corriente promedio (mA) |
|---|---|---:|---|---:|---:|
| ESP32-WROOM-32 | Activo Wi-Fi SoftAP + escucha TCP (`RX` + balizas AP) | 95,00 | Espressif ESP32 Datasheet v4.3, sección *Current Consumption* (Wi-Fi RX típico 95–100 mA) | 98 % | 93,10 |
| ESP32-WROOM-32 | Ráfaga Wi-Fi TX (telemetría cada 1 s / ACK) | 200,00 | Espressif ESP32 Datasheet v4.3 (TX 802.11b/g/n típico 180–240 mA según PHY y potencia; se asume 200 mA) | 2 % | 4,00 |
| 2 × Flotadores reed (`GPIO 4` y `GPIO 5`) | Cerrados a `GND` con `INPUT_PULLUP` (~45 kΩ a 3,3 V) | 0,15 | Espressif ESP32 Datasheet (3,3 V / 45 kΩ ≈ 0,073 mA por pin × 2; solo con contacto cerrado) | 100 % | 0,15 |
| LED integrado placa (`GPIO 2` + R 1 kΩ) | Encendido en modo `ON` o alarma `SECO`/`FALLA` | 2,00 | Esquemático ESP32 DevKit V1 ((3,3 V − 1,3 V) / 1 kΩ, con `Vf ≈ 1,3 V`) | 10 % | 0,20 |
| Regulador LDO (AMS1117/NCP1117 según placa) + UART CP2102 | Conversión fija `5 V → 3,3 V` y puente USB-serie en operación normal | 25,00 | AMS1117 Datasheet (corriente de reposo ~5 mA) + Silicon Labs CP2102 Datasheet (~20 mA típicos en operación normal) | 100 % | 25,00 |
| **Total** | | | | | **122,45 mA** |

**Autonomía estimada** = No aplica por alimentación fija con red `5 V` (solo como referencia teórica ante una batería LiPo hipotética de `3000 mAh`: `3000 × 0,8 ÷ 122,45 mA ≈ 19,6 horas` en modo escucha continua). Las cifras de corriente son estimaciones de datasheet, no mediciones con instrumento.

**Consumo de la app en el móvil:** La app utiliza lectura TCP bloqueante en `Dispatchers.IO` (`BufferedReader.readLine()`) sin sondeo activo (*busy-wait*), aplica espera creciente (`1..30 s`) cuando el AP del ESP32 no está disponible para no drenar batería con intentos constantes, no mantiene la pantalla encendida (`WAKE_LOCK` desactivado) y sincroniza Firestore por eventos con backoff `1..30 s` solo cuando hay internet validado.

**Decisiones para ahorrar energía:** Se eligió un período por defecto de `1000 ms` (1 s, configurable entre `1000` y `60000 ms`) como equilibrio entre respuesta rápida ante riesgo de rebalse o trabajo en seco con agua y consumo estable sin saturar ráfagas de sub-segundo. Las reintentos de red aplican backoff exponencial hasta `30 s` para no consumir radio buscando punto de acceso sin descanso durante cortes prolongados, y las escrituras a flash se espacian al menos `30 s` salvo cambio de nivel.

**Si el proyecto no va a batería:** El estanque monitoreado se encuentra junto a una toma domiciliaria fija de energía, por lo que el nodo opera conectado de forma permanente a una fuente USB `5 V` sin batería. Se descartó `deep sleep` porque apagaría la pila Wi-Fi e impediría recibir comandos bidireccionales inmediatos (`SET_LED`, `SET_INTERVAL`, `PING`) y detectar en tiempo real la transición a `SECO` o `FALLA`.

---

## 9. Compatibilidad

| | |
|---|---|
| `minSdk` | `26` (Android 8.0 Oreo) — requerido por `NotificationChannel` nativo, `java.time.Instant` y cifrado `AES/GCM/NoPadding` estable en `AndroidKeyStore`. |
| `targetSdk` | `36` (Android 16) — cumple requisitos actuales de Jetpack Compose BOM `2026.05.01`, `CredentialManager` y permisos granulares de red/notificaciones (`NEARBY_WIFI_DEVICES`, `POST_NOTIFICATIONS`). |
| Arquitecturas / ABIs | APK universal compilado para `arm64-v8a`, `armeabi-v7a`, `x86` y `x86_64` (sin código nativo C/C++ propio; SQLite/Room y Compose compatibles en todas las ABIs). |

| Dispositivo | Android | Arquitectura | Resultado |
|---|---|---|---|
| Emulador Streaming Android Studio (Pixel API 36) | Android 16 (API 36) | `x86_64` | Compila, inicia sesión Google, ejecuta `NivelClient :44820` con backoff y gestiona Room/Firestore correctamente. |
| nubia Neo 2 5G (Z2352N), teléfono propio | Android 13 (MyOS) o superior | `arm64-v8a` | APK `debug` instalado; conexión al SoftAP del ESP32, telemetría con hora, comandos con `ACK`/`ERR`, persistencia Room y sincronización Firestore verificadas. |
| Tablet institucional de la asignatura | Android | `arm64-v8a` / `armeabi-v7a` | APK instalado y ejecutado; misma verificación funcional que el teléfono (compatibilidad de pantalla y API). |

---

## 10. Cómo compilar y ejecutar

**Firmware (PlatformIO):**
1. Abrir la carpeta `firmware/` en **VS Code con la extensión PlatformIO IDE** (o usar PlatformIO CLI); la configuración está en `firmware/platformio.ini` (`platform = espressif32`, `board = esp32doit-devkit-v1`, `framework = arduino`, `board_build.filesystem = littlefs`, monitor serie a **115200 baudios**).
2. Librerías requeridas (todas integradas en el core `framework-arduinoespressif32`, sin descargas externas extra): `WiFi.h`, `WiFiClient.h`, `Preferences.h` y `LittleFS.h` (la firma HMAC-SHA256 RFC 2104 está autocontenida en `firmware/src/security.cpp`).
3. Copiar `firmware/include/secrets.h.example` a `firmware/include/secrets.h` (archivo excluido por `.gitignore`).
4. Editar `firmware/include/secrets.h` definiendo `AP_SSID` (nombre del punto de acceso que creará el ESP32), `AP_PASS` (clave WPA2 de al menos 8 caracteres), `AP_PORT` (`44820`) y `HMAC_SHARED_SECRET` (clave fuerte de al menos 12 caracteres, sin valores por defecto).
5. Compilar y subir con PlatformIO (`pio run -t upload` dentro de `firmware/` y `pio device monitor` a 115200 baudios).

**App:**
1. Abrir la raíz del proyecto en **Android Studio** (compatible con AGP `9.0.1`, Kotlin `2.2.10`, JDK `17`) o ejecutar por consola `gradle :app:assembleDebug` (y `gradle :app:testDebugUnitTest` para pruebas unitarias).
2. Configurar las credenciales de Firebase del proyecto (`app/google-services.json`, excluido en `.gitignore`) si se compila fuera de este entorno.
3. El APK instalable se genera en `app/build/outputs/apk/debug/app-debug.apk` (y debe adjuntarse en la sección **Releases** del repositorio GitHub para la entrega).

**Orden de arranque para la demostración:**
1. Energizar el ESP32 por USB `5 V` (`115200 baudios`) y confirmar en consola `[AP] Red Wi-Fi activa: SSID=... IP=192.168.4.1 puerto=44820`.
2. Conectar el teléfono Android al Wi-Fi `AP_SSID` generado por el ESP32 (puedes dejar datos móviles activos si quieres que Firestore sincronice en paralelo), abrir la app (sesión Google previamente iniciada), tocar **AP :44820** e ingresar el mismo `HMAC_SHARED_SECRET` (host por defecto `192.168.4.1`, puerto `44820`).
3. Confirmar recepción automática de telemetría cada `1 s` con hora exacta, enviar un comando `SET_LED` válido (`ACK` con hora) y probar las 5 verificaciones en vivo: comando inexistente (`ERR UNKNOWN_CMD` sin accionar pines), valor fuera de rango (`SET_INTERVAL=999999` → `ERR OUT_OF_RANGE`), desconectar el cable USB del ESP32 (transición a `SIN_SENAL` con reintento exponencial sin crash), reconectar el USB (recuperación automática al reasociar al AP y drenado `Desde flash ESP32`) e inspección del historial con hora en el panel **Room**.

---

## 11. Qué no funcionó y qué mejoraríamos

- El canal TCP sobre el AP Wi-Fi (`192.168.4.1`) no utiliza TLS mutuo (mTLS) debido a la complejidad de emitir y confiar certificados autofirmados dentro de un ESP32 sin infraestructura PKI; se mitigó protegiendo el punto de acceso con WPA2-PSK (`AP_PASS >= 8` chars) + firma **HMAC-SHA256** por trama y bloqueo de claves débiles, quedando como mejora futura cifrado simétrico de capa aplicación (ChaCha20-Poly1305) sobre el socket TCP.
- El flasheo del ESP32 y la instalación del APK se realizan localmente con la placa y los dispositivos propios (teléfono nubia Neo 2 5G `arm64-v8a` y tablet institucional), porque esta nube de desarrollo no expone puertos USB a hardware físico.
- Como el SoftAP del ESP32 no tiene salida a internet, si el teléfono desactiva sus datos móviles las lecturas permanecen seguras en **Room** y se sincronizan automáticamente a Cloud Firestore apenas el teléfono recupera conexión a internet.
