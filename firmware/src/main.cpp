/*
 * flotador — nodo de monitoreo dual de nivel de estanque (ES3, PlatformIO)
 * -----------------------------------------------------------------------
 * Placa: ESP32 DevKit V1 (env:esp32dev, framework Arduino).
 * Módulos:
 *   - config.h / secrets_loader.h : pines, límites y validación de secrets.h
 *   - security.cpp                : rechazo de secretos débiles + HMAC-SHA256
 *   - sensors.cpp                 : lectura dual (GPIO 4/5) + LED integrado (GPIO 2)
 *   - protocol.cpp                : tramas JSON '{...}\n' y validación de comandos
 *   - flash_buffer.cpp            : cola circular LittleFS anti-desgaste
 *   - network_link.cpp            : Wi-Fi + cliente TCP con backoff 1..30 s
 */

#include <Arduino.h>
#include <Preferences.h>

#include "config.h"
#include "secrets_loader.h"
#include "security.h"
#include "sensors.h"
#include "protocol.h"
#include "flash_buffer.h"
#include "network_link.h"

namespace {

Preferences prefs;
uint32_t telemetryIntervalMs = DEFAULT_INTERVAL_MS;
String ledMode = "AUTO";
uint32_t txSeq = 0;

uint32_t lastTelemetryMs = 0;
uint32_t lastFlashWriteMs = 0;
String lastFlashNivel = "";
bool securityBlocked = false;

void sendResponseFrame(const char* type, uint32_t seq, const String& cmd, const String& msg) {
  if (!isTcpConnected()) return;
  String frame = buildAckOrErrFrame(type, seq, cmd, msg, HMAC_SHARED_SECRET);
  getTcpClient().print(frame);
}

void onIncomingJsonLine(const String& line) {
  ParsedCommandFrame parsed = parseAndVerifyCommandFrame(line, HMAC_SHARED_SECRET);
  if (!parsed.valid) {
    if (parsed.errorReason == "MALFORMED_BOUNDARY") {
      Serial.println("[RX] Trama descartada: delimitador JSON incompleto");
      return;
    }
    if (parsed.errorReason == "INVALID_HMAC") {
      Serial.println("[SEC] HMAC inválido rechazado");
    }
    sendResponseFrame("ERR", parsed.seq, parsed.cmd, parsed.errorReason);
    return;
  }

  String cmd = parsed.cmd;
  cmd.toUpperCase();

  if (cmd == "SET_LED") {
    String mode = parsed.value;
    mode.toUpperCase();
    if (mode == "AUTO" || mode == "ON" || mode == "OFF") {
      ledMode = mode;
      prefs.putString("led_mode", ledMode);
      sendResponseFrame("ACK", parsed.seq, cmd, "LED=" + ledMode);
    } else {
      sendResponseFrame("ERR", parsed.seq, cmd, "INVALID_VALUE");
    }
  } else if (cmd == "SET_INTERVAL") {
    if (!isDigitsOnly(parsed.value)) {
      sendResponseFrame("ERR", parsed.seq, cmd, "OUT_OF_RANGE");
      return;
    }
    long interval = parsed.value.toInt();
    if (interval < static_cast<long>(MIN_INTERVAL_MS) ||
        interval > static_cast<long>(MAX_INTERVAL_MS)) {
      sendResponseFrame("ERR", parsed.seq, cmd, "OUT_OF_RANGE");
    } else {
      telemetryIntervalMs = static_cast<uint32_t>(interval);
      prefs.putUInt("interval_ms", telemetryIntervalMs);
      sendResponseFrame("ACK", parsed.seq, cmd, "INTERVAL_MS=" + String(telemetryIntervalMs));
    }
  } else if (cmd == "PING") {
    sendResponseFrame("ACK", parsed.seq, cmd, "PONG");
  } else {
    sendResponseFrame("ERR", parsed.seq, cmd, "UNKNOWN_CMD");
  }
}

}  // namespace

void setup() {
  Serial.begin(115200);
  delay(200);

  initSensorsAndLed();

  if (isWeakOrDefaultSecret(HMAC_SHARED_SECRET) || isWeakSsidOrPass(WIFI_SSID, WIFI_PASS)) {
    securityBlocked = true;
    Serial.println("[SEGURIDAD] BLOQUEADO: Configura credenciales reales y un HMAC_SHARED_SECRET fuerte (>=12 chars) en firmware/include/secrets.h.");
    return;
  }

  prefs.begin("flotador_cfg", false);
  uint32_t savedInterval = prefs.getUInt("interval_ms", DEFAULT_INTERVAL_MS);
  if (savedInterval >= MIN_INTERVAL_MS && savedInterval <= MAX_INTERVAL_MS) {
    telemetryIntervalMs = savedInterval;
  }
  String savedLed = prefs.getString("led_mode", "AUTO");
  if (savedLed == "AUTO" || savedLed == "ON" || savedLed == "OFF") {
    ledMode = savedLed;
  }

  initFlashBuffer();
  initWifiLink(WIFI_SSID, WIFI_PASS);
  Serial.println("[FLOTADOR] Nodo dual ES3 PlatformIO iniciado (telemetría cada 5 s por defecto)");
}

void loop() {
  if (securityBlocked) {
    digitalWrite(LED_BUILTIN_PIN, ((millis() / 250UL) % 2UL) == 0UL ? HIGH : LOW);
    delay(50);
    return;
  }

  uint32_t now = millis();
  ensureConnectivity(now, WIFI_SSID, WIFI_PASS, STATION_HOST, STATION_PORT);
  pollIncomingLines(onIncomingJsonLine);

  FloatReading reading = readFloatSensors();
  bool tcpAlive = isTcpConnected();
  updateLedOutput(ledMode, reading.nivel, tcpAlive);

  if (tcpAlive && hasBufferedReadings()) {
    drainFlashBufferChunk(getTcpClient(), HMAC_SHARED_SECRET);
  }

  if (now - lastTelemetryMs >= telemetryIntervalMs) {
    lastTelemetryMs = now;
    txSeq++;
    if (tcpAlive) {
      String frame = buildTelemetryFrame(
          txSeq,
          reading.nivel,
          reading.arribaOk,
          reading.abajoOk,
          ledMode,
          telemetryIntervalMs,
          false,
          now,
          HMAC_SHARED_SECRET
      );
      getTcpClient().print(frame);
      Serial.printf("[TX] %s", frame.c_str());
    } else {
      bool stateChanged = (reading.nivel != lastFlashNivel);
      bool flashPeriodElapsed = (now - lastFlashWriteMs >= OFFLINE_FLASH_MIN_PERIOD_MS);
      if (stateChanged || flashPeriodElapsed) {
        appendOfflineReadingToFlash(
            txSeq,
            reading.nivel,
            reading.arribaOk,
            reading.abajoOk,
            ledMode,
            telemetryIntervalMs,
            now
        );
        lastFlashNivel = reading.nivel;
        lastFlashWriteMs = now;
        Serial.printf("[FLASH] Guardado offline seq=%lu nivel=%s\n",
                      static_cast<unsigned long>(txSeq),
                      reading.nivel.c_str());
      }
    }
  }

  delay(25);
}
