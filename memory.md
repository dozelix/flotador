# Memoria — flotador (nivel de estanque)

### 2026-11-30 — Proyecto creado (reemplaza a iot_e3)

- Reemplaza a `iot_e3` (abandonado por complejidad de implementación). Objetivo:
  monitoreo de nivel de estanque con flotador magnético + supervisión IoT.
- Hardware: flotador magnético con rosca **10 mm** (2 hilos, reed) y ESP32
  DevKit V1. Sin bomba ni actuador: solo monitoreo.
- Toolchain: **Arduino IDE**, placa "ESP32 Dev Module". Código en
  `firmware/flotador.ino` + `firmware/secrets.h` (ignorado).
- Flotador en **GPIO4** (INPUT_PULLUP, cerrado a GND = nivel OK).
- Enlace: **Wi-Fi local** (ESP32 cliente TCP a la app). Protocolo JSON:
  `{"nivel":"OK"}` / `{"nivel":"SECO"}`, puerto 44820. App: ServerSocket
  + parseo JSON en `NivelServer.kt`.
- Credenciales: `firmware/secrets.h` (ignorado). Plantilla incluida.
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
