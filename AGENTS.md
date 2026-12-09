# AGENTS.md — flotador (nivel de estanque)

Proyecto de **monitoreo de nivel** de estanque mediante doble flotador magnético,
con **supervisión IoT** (ESP32 DevKit V1 + app móvil).

- **Objetivo**: reportar el nivel del estanque (`LLENO` / `MEDIO` / `SECO` / `FALLA`)
  a la app y permitir comandos de configuración + prueba de LED integrado (`GPIO 2`).
- **Hardware**: 2 flotadores magnéticos con rosca 10 mm (2 hilos, reed) en `GPIO 4`
  (superior, lectura invertida: `HIGH`=con agua, `LOW`=sin agua) y `GPIO 5` (inferior, `LOW`=con agua), LED integrado en `GPIO 2`, ESP32 DevKit V1.
- **Toolchain**: **PlatformIO** (`firmware/platformio.ini`, env `esp32dev`,
  placa `esp32doit-devkit-v1`, framework Arduino, filesystem `littlefs`).
  Código modular en `firmware/include/` y `firmware/src/`, más
  `firmware/include/secrets.h` (ignorado en Git).
- **Software**: el micro genera su propio **Wi-Fi SoftAP** (`192.168.4.1`,
  `AP_SSID` / `AP_PASS` >= 8 chars) con servidor TCP en puerto `44820`, lee ambos
  flotadores y envía telemetría JSON cada 1 s firmada con **HMAC-SHA256**
  (`SET_LED`, `SET_INTERVAL`, `PING`, `ACK`/`ERR`), con buffer circular en `LittleFS`.
- **App móvil**: Android (Kotlin + Compose, `NivelClient` TCP a `192.168.4.1:44820`
  con `wifiNetwork.socketFactory` y backoff `1..30 s`, Room, Keystore, Google Sign-In + Firestore).

## Uso en PlatformIO

1. Abrir la carpeta `firmware/` en VS Code con PlatformIO IDE.
2. Copiar `include/secrets.h.example` a `include/secrets.h`.
3. Editar `include/secrets.h` con `AP_SSID`, `AP_PASS` (>= 8 chars), `AP_PORT` (`44820`) y `HMAC_SHARED_SECRET` (>= 12 chars).
4. Compilar y subir (`pio run -t upload`).

Monitor serie a 115200 baudios (`pio device monitor`).

Materiales, cableado y decisiones en `memory.md`.

## Documentación y auditoría

- **Estructura de `docs/`**: `Plantillas/` guarda las plantillas institucionales
  (`TI3042_U4_Plantilla_Informe.docx`); `Tools/` guarda los scripts que generan
  entregables (`generar_informe.py`); `assets/` guarda imágenes y materiales
  (`esquema-arduino.svg`, `esquema-conexion.png` y `assets/aistudio/` con la captura
  de la app y los archivos de referencia del export); `informe/` guarda solo los
  entregables finales (`.docx`).
- **Informe de la Unidad 4**: `docs/informe/TI3042_U4_Informe_Flotador.docx`,
  generado con `python3 docs/Tools/generar_informe.py` a partir de
  `docs/Plantillas/TI3042_U4_Plantilla_Informe.docx`. El generador produce una
  versión base: la copia entregada puede estar editada a mano en Word, así que no
  regenerar sin antes salvaguardar la versión editada. El campo de tabla de
  contenidos se actualiza al abrir en Word.
- **Auditoría técnica**: `docs/auditoria-u4.md` — estado de los 14 criterios,
  correcciones aplicadas y observaciones pendientes.
- **Antes de auditar**: `git fetch` y comparar contra `origin/master`; auditar el
  código real, no la copia local desactualizada.
- **Informes de subagentes**: pueden llegar incompletos o inventar citas de línea;
  toda afirmación se re-verifica en el archivo antes de incorporarla.
