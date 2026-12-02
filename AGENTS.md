# AGENTS.md — flotador (nivel de estanque)

Proyecto de **monitoreo de nivel** de estanque mediante doble flotador magnético,
con **supervisión IoT** (ESP32 DevKit V1 + app móvil).

- **Objetivo**: reportar el nivel del estanque (`LLENO` / `MEDIO` / `SECO` / `FALLA`)
  a la app y permitir comandos de configuración + prueba de LED integrado (`GPIO 2`).
- **Hardware**: 2 flotadores magnéticos con rosca 10 mm (2 hilos, reed) en `GPIO 4`
  (superior) y `GPIO 5` (inferior), LED integrado en `GPIO 2`, ESP32 DevKit V1.
- **Toolchain**: **PlatformIO** (`firmware/platformio.ini`, env `esp32dev`,
  placa `esp32doit-devkit-v1`, framework Arduino, filesystem `littlefs`).
  Código modular en `firmware/include/` y `firmware/src/`, más
  `firmware/include/secrets.h` (ignorado en Git).
- **Software**: el micro lee ambos flotadores y envía telemetría JSON cada 5 s por
  **Wi-Fi local** (cliente TCP hacia la app en puerto `44820`) firmada con
  **HMAC-SHA256** (`SET_LED`, `SET_INTERVAL`, `PING`, `ACK`/`ERR`), con buffer
  circular en `LittleFS` y reconexión con backoff `1..30 s`.
- **App móvil**: Android (Kotlin + Compose, `ServerSocket` 44820, Room, Keystore,
  Google Sign-In + Firestore).

## Uso en PlatformIO

1. Abrir la carpeta `firmware/` en VS Code con PlatformIO IDE.
2. Copiar `firmware/include/secrets.h.example` a `firmware/include/secrets.h`.
3. Editar `secrets.h` con `WIFI_SSID`, `WIFI_PASS`, `STATION_HOST` (IP de la app) y `HMAC_SHARED_SECRET`.
4. Compilar y subir (`pio run -t upload`).

Monitor serie a 115200 baudios (`pio device monitor`).

Materiales, cableado y decisiones en `memory.md`.
