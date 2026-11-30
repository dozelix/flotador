# AGENTS.md — flotador (nivel de estanque)

Proyecto de **monitoreo de nivel** de estanque mediante flotador magnético, con
**supervisión IoT** (ESP32 DevKit + app móvil). Reemplaza a `iot_e3`,
abandonado por complejidad de implementación.

- **Objetivo**: reportar el nivel del estanque (en seco / OK) a la app.
  Sin bomba ni actuador: solo monitoreo.
- **Hardware**: flotador magnético con rosca 10 mm (2 hilos, reed) en GPIO4,
  ESP32 DevKit V1, caja IP65.
- **Toolchain**: **Arduino IDE** (board "ESP32 Dev Module"). Código en
  `firmware/flotador.ino` + `firmware/secrets.h` (ignorado).
- **Software**: el micro lee el flotador (entrada digital) y envía estado a la
  app por **Wi-Fi local** (ESP32 cliente TCP a la IP de la app). Protocolo:
  JSON, una línea por lectura: `{"nivel":"OK"}` o `{"nivel":"SECO"}`.
  Puerto 44820. Nivel binario (en seco / OK). Sin nivel continuo.
- **App móvil**: Android (Kotlin + Compose). Debe solicitar **explícitamente**
  (runtime, con justificación) todos los permisos que requiera.
- **Andamio de app**: `app/src/main/` con Manifest (permisos declarados,
  cleartext) y `Permissions.kt` + `MainActivity.kt` + `NivelServer.kt`
  (ServerSocket 44820, parseo JSON). Build system (Gradle) montado.
- **Credenciales**: `firmware/secrets.h` (ignorado). Plantilla en
  `firmware/secrets.h` (valores por defecto editables en el .ino).

## Uso en Arduino IDE

1. Abrir `firmware/flotador.ino` en Arduino IDE.
2. Instalar el core ESP32 (Gestor de tarjetas → "esp32 by Espressif").
3. Seleccionar placa "ESP32 Dev Module".
4. Editar `secrets.h` con SSID, clave e IP de la app.
5. Compilar y subir.

Monitor serie a 115200 baudios.

Materiales, cableado y decisiones en `memory.md`.
