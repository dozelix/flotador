# Memoria — flotador (nivel de estanque)

### 2026-11-30 — Proyecto creado (reemplaza a iot_e3)

- Reemplaza a `iot_e3` (abandonado por complejidad de implementación). Objetivo:
  monitoreo de nivel de estanque con flotador magnético + supervisión IoT.
- Hardware: flotador magnético con rosca **10 mm** (2 hilos, reed) y ESP32
  DevKit V1. Sin bomba ni actuador: solo monitoreo.
- Toolchain: **PlatformIO** (`firmware/platformio.ini`, placa `esp32doit-devkit-v1`,
  framework Arduino, filesystem `littlefs`). Código modular en `firmware/include/` y `firmware/src/` (`main.cpp`, `sensors.cpp`, `protocol.cpp`, `security.cpp`, `flash_buffer.cpp`, `network_link.cpp`) + `firmware/include/secrets.h` (ignorado).
- Flotadores en **GPIO4** (arriba, lógica invertida: `HIGH` = agua presente, `LOW` mirando al suelo = sin agua) y **GPIO5** (abajo, `LOW` = agua presente); LED integrado en **GPIO2**.
- Enlace: **Wi-Fi SoftAP** generado por el ESP32 (`192.168.4.1`, `WiFiServer` puerto 44820). Tramas JSON delimitadas `{...}\n` cada `1 s` con firma HMAC-SHA256 y buffer circular `LittleFS`. App: `NivelClient.kt` (cliente TCP ligado al socket Wi-Fi con backoff `1..30 s`) + `ProtocolCodec.kt` + Room + Android Keystore + Firestore.
- Credenciales: `firmware/include/secrets.h` (ignorado). Plantilla en `firmware/include/secrets.h.example` (`AP_SSID`, `AP_PASS`, `AP_PORT`, `HMAC_SHARED_SECRET`).
- App: Android (Kotlin + Compose). Permisos solicitados explícitamente
  (runtime). Andamio en `app/src/main/` (Manifest + Permissions + MainActivity).
  Build system (Gradle) pendiente.
- Requisito de app: solicitar **explícitamente** todos los permisos
  (runtime, con justificación). Sin concesiones silenciosas.
- Por comprar: caja IP65, cable, borneras, teflón, fuente 5 V para el ESP32
  (si no la tiene).
- Andamio de firmware en `firmware/`: platformio.ini + main.cpp (lectura del
  flotador por serie a 115200). Enlace Wi-Fi a la app pendiente de protocolo.
- Build verificado 30-nov-2026: `pio run` SUCCESS, RAM 6.7 %, flash 20.4 %,
  `firmware.bin` generado. Sin placa: no flasheado.
