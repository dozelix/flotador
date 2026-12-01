/*
 * flotador — nodo de monitoreo dual de nivel de estanque (ES3)
 * -----------------------------------------------------------
 * Placa: ESP32 DevKit V1 (Arduino IDE, board "ESP32 Dev Module").
 * Sensores:
 *   - Flotador superior (arriba) en GPIO 4 (INPUT_PULLUP, LOW = agua presente)
 *   - Flotador inferior (abajo) en GPIO 5 (INPUT_PULLUP, LOW = agua presente)
 * Actuador / Indicador integrado:
 *   - LED integrado en GPIO 2 (modos AUTO / ON / OFF controlados por comando)
 * Enlace:
 *   - Wi-Fi local TCP cliente hacia app Android (puerto por defecto 44820)
 *   - Tramas JSON serializadas delimitado por '{'...'}' + '\n' con firma HMAC-SHA256
 *   - Telemetría periódica cada 5000 ms por defecto (configurable 1000..60000 ms)
 *   - Reconexión automática con backoff exponencial (1s -> 2s -> 4s -> 8s -> 16s -> 30s)
 *   - Buffer circular en LittleFS cuando no hay enlace TCP (protección anti-desgaste)
 *
 * Credenciales:
 *   Crea firmware/secrets.h a partir de firmware/secrets.h.example (ignorado en Git).
 */

#include <WiFi.h>
#include <WiFiClient.h>
#include <Preferences.h>
#include <LittleFS.h>
#include <mbedtls/md.h>
#include <vector>

#if __has_include("secrets.h")
#include "secrets.h"
#else
#error "Falta firmware/secrets.h. Copia firmware/secrets.h.example a firmware/secrets.h y define tus credenciales."
#endif

#if !defined(WIFI_SSID) || !defined(WIFI_PASS) || !defined(STATION_HOST) || !defined(STATION_PORT) || !defined(HMAC_SHARED_SECRET)
#error "firmware/secrets.h debe definir WIFI_SSID, WIFI_PASS, STATION_HOST, STATION_PORT y HMAC_SHARED_SECRET."
#endif

static const uint8_t FLOTADOR_ARRIBA_PIN = 4;
static const uint8_t FLOTADOR_ABAJO_PIN = 5;
static const uint8_t LED_BUILTIN_PIN = 2;

static const uint32_t DEFAULT_INTERVAL_MS = 5000;
static const uint32_t MIN_INTERVAL_MS = 1000;
static const uint32_t MAX_INTERVAL_MS = 60000;
static const uint32_t OFFLINE_FLASH_MIN_PERIOD_MS = 30000;
static const size_t MAX_BUFFERED_RECORDS = 120;
static const size_t MAX_RX_LINE_LEN = 512;
static const char* QUEUE_FILE_PATH = "/queue.jsonl";

static const uint32_t BACKOFF_MIN_MS = 1000;
static const uint32_t BACKOFF_MAX_MS = 30000;

static WiFiClient cliente;
static Preferences prefs;

static uint32_t telemetryIntervalMs = DEFAULT_INTERVAL_MS;
static String ledMode = "AUTO";
static uint32_t txSeq = 0;

static uint32_t lastTelemetryMs = 0;
static uint32_t lastFlashWriteMs = 0;
static String lastFlashNivel = "";
static bool hasBufferedRecords = false;

static uint32_t wifiBackoffMs = BACKOFF_MIN_MS;
static uint32_t nextWifiAttemptMs = 0;
static uint32_t tcpBackoffMs = BACKOFF_MIN_MS;
static uint32_t nextTcpAttemptMs = 0;

static String rxLineBuffer = "";
static bool securityBlocked = false;

// --- Seguridad: rechazo de secretos triviales o de fábrica ---
static bool isWeakOrDefaultSecret(const char* secret) {
  if (secret == nullptr) return true;
  String s(secret);
  s.trim();
  if (s.length() < 12) return true;
  if (s == "1234" || s == "0000" || s == "123456" || s == "password" || s == "TU_CLAVE") return true;
  if (s.startsWith("REEMPLAZAR")) return true;
  return false;
}

static bool isWeakSsidOrPass(const char* ssid, const char* pass) {
  String s(ssid ? ssid : "");
  String p(pass ? pass : "");
  return s.isEmpty() || p.isEmpty() || s == "TU_RED" || p == "TU_CLAVE" ||
         s == "NOMBRE_DE_TU_RED_WIFI" || p == "CLAVE_REAL_DE_TU_RED_WIFI";
}

// --- Utilidades JSON & HMAC-SHA256 ---
static String computeHmacHex(const String& canonicalPayload) {
  uint8_t hmacResult[32];
  mbedtls_md_context_t ctx;
  mbedtls_md_init(&ctx);
  const mbedtls_md_info_t* mdInfo = mbedtls_md_info_from_type(MBEDTLS_MD_SHA256);
  mbedtls_md_setup(&ctx, mdInfo, 1);
  mbedtls_md_hmac_starts(
      &ctx,
      reinterpret_cast<const unsigned char*>(HMAC_SHARED_SECRET),
      strlen(HMAC_SHARED_SECRET)
  );
  mbedtls_md_hmac_update(
      &ctx,
      reinterpret_cast<const unsigned char*>(canonicalPayload.c_str()),
      canonicalPayload.length()
  );
  mbedtls_md_hmac_finish(&ctx, hmacResult);
  mbedtls_md_free(&ctx);

  char hexBuf[65];
  for (int i = 0; i < 32; ++i) {
    sprintf(&hexBuf[i * 2], "%02x", hmacResult[i]);
  }
  hexBuf[64] = '\0';
  return String(hexBuf);
}

static bool constantTimeEquals(const String& a, const String& b) {
  if (a.length() != b.length() || a.isEmpty()) return false;
  uint8_t diff = 0;
  for (size_t i = 0; i < a.length(); ++i) {
    diff |= static_cast<uint8_t>(a[i] ^ b[i]);
  }
  return diff == 0;
}

static String jsonEscape(const String& raw) {
  String out;
  out.reserve(raw.length() + 4);
  for (size_t i = 0; i < raw.length(); ++i) {
    char c = raw[i];
    if (c == '"' || c == '\\') {
      out += '\\';
      out += c;
    } else if (c >= 0x20) {
      out += c;
    }
  }
  return out;
}

static bool extractJsonString(const String& json, const char* key, String& outValue) {
  String pattern = String("\"") + key + "\"";
  int keyPos = json.indexOf(pattern);
  if (keyPos < 0) return false;
  int colonPos = json.indexOf(':', keyPos + pattern.length());
  if (colonPos < 0) return false;
  int firstQuote = json.indexOf('"', colonPos + 1);
  if (firstQuote < 0) return false;
  String val;
  bool escaped = false;
  for (int i = firstQuote + 1; i < static_cast<int>(json.length()); ++i) {
    char c = json[i];
    if (escaped) {
      val += c;
      escaped = false;
    } else if (c == '\\') {
      escaped = true;
    } else if (c == '"') {
      outValue = val;
      return true;
    } else {
      val += c;
    }
  }
  return false;
}

static bool extractJsonIntOrString(const String& json, const char* key, String& outValue) {
  if (extractJsonString(json, key, outValue)) return true;
  String pattern = String("\"") + key + "\"";
  int keyPos = json.indexOf(pattern);
  if (keyPos < 0) return false;
  int colonPos = json.indexOf(':', keyPos + pattern.length());
  if (colonPos < 0) return false;
  int i = colonPos + 1;
  while (i < static_cast<int>(json.length()) && (json[i] == ' ' || json[i] == '\t')) i++;
  String num;
  while (i < static_cast<int>(json.length()) && (isDigit(json[i]) || json[i] == '-')) {
    num += json[i];
    i++;
  }
  if (num.isEmpty()) return false;
  outValue = num;
  return true;
}

static bool extractJsonULong(const String& json, const char* key, uint32_t& outVal) {
  String raw;
  if (!extractJsonIntOrString(json, key, raw)) return false;
  for (size_t i = 0; i < raw.length(); ++i) {
    if (!isDigit(raw[i])) return false;
  }
  outVal = static_cast<uint32_t>(raw.toInt());
  return raw.length() > 0;
}

// --- Sensores y LED integrado ---
static void readFloats(bool& arribaOk, bool& abajoOk, String& nivel) {
  arribaOk = (digitalRead(FLOTADOR_ARRIBA_PIN) == LOW);
  abajoOk = (digitalRead(FLOTADOR_ABAJO_PIN) == LOW);
  if (arribaOk && abajoOk) {
    nivel = "LLENO";
  } else if (!arribaOk && abajoOk) {
    nivel = "MEDIO";
  } else if (!arribaOk && !abajoOk) {
    nivel = "SECO";
  } else {
    nivel = "FALLA";
  }
}

static void updateLedOutput(const String& nivel, bool tcpConnected) {
  if (ledMode == "ON") {
    digitalWrite(LED_BUILTIN_PIN, HIGH);
  } else if (ledMode == "OFF") {
    digitalWrite(LED_BUILTIN_PIN, LOW);
  } else {
    // Modo AUTO: encendido fijo en alarma (SECO / FALLA), parpadeo lento sin TCP, apagado si está estable
    if (nivel == "SECO" || nivel == "FALLA") {
      digitalWrite(LED_BUILTIN_PIN, HIGH);
    } else if (!tcpConnected) {
      bool blinkOn = ((millis() / 600) % 2) == 0;
      digitalWrite(LED_BUILTIN_PIN, blinkOn ? HIGH : LOW);
    } else {
      digitalWrite(LED_BUILTIN_PIN, LOW);
    }
  }
}

// --- Serialización de tramas JSON ---
static String buildTelemetryFrame(
    uint32_t seq,
    const String& nivel,
    bool arribaOk,
    bool abajoOk,
    const String& mode,
    uint32_t intervalMs,
    bool buffered,
    uint32_t uptimeMs
) {
  String arribaStr = arribaOk ? "true" : "false";
  String abajoStr = abajoOk ? "true" : "false";
  String bufStr = buffered ? "true" : "false";
  String canonical = "TELEMETRY|" + String(seq) + "|" + nivel + "|" + arribaStr + "|" +
                     abajoStr + "|" + mode + "|" + String(intervalMs) + "|" +
                     bufStr + "|" + String(uptimeMs);
  String hmac = computeHmacHex(canonical);

  return "{\"type\":\"TELEMETRY\",\"seq\":" + String(seq) +
         ",\"nivel\":\"" + nivel + "\"" +
         ",\"arriba\":" + arribaStr +
         ",\"abajo\":" + abajoStr +
         ",\"led\":\"" + mode + "\"" +
         ",\"intervalMs\":" + String(intervalMs) +
         ",\"buffered\":" + bufStr +
         ",\"uptimeMs\":" + String(uptimeMs) +
         ",\"hmac\":\"" + hmac + "\"}\n";
}

static void sendAckOrErr(const char* type, uint32_t seq, const String& cmd, const String& msg) {
  if (!cliente.connected()) return;
  uint32_t up = millis();
  String safeCmd = jsonEscape(cmd);
  String safeMsg = jsonEscape(msg);
  String canonical = String(type) + "|" + String(seq) + "|" + safeCmd + "|" + safeMsg + "|" + String(up);
  String hmac = computeHmacHex(canonical);
  const char* fieldKey = (strcmp(type, "ACK") == 0) ? "detail" : "reason";
  String frame = String("{\"type\":\"") + type +
                 "\",\"seq\":" + String(seq) +
                 ",\"cmd\":\"" + safeCmd + "\"" +
                 ",\"" + fieldKey + "\":\"" + safeMsg + "\"" +
                 ",\"uptimeMs\":" + String(up) +
                 ",\"hmac\":\"" + hmac + "\"}\n";
  cliente.print(frame);
}

// --- Buffer circular en LittleFS (desgaste mínimo) ---
static void appendOfflineReadingToFlash(
    uint32_t seq,
    const String& nivel,
    bool arribaOk,
    bool abajoOk,
    uint32_t uptimeMs
) {
  if (!LittleFS.begin(true)) return;

  std::vector<String> lines;
  if (LittleFS.exists(QUEUE_FILE_PATH)) {
    File f = LittleFS.open(QUEUE_FILE_PATH, "r");
    if (f) {
      while (f.available()) {
        String l = f.readStringUntil('\n');
        l.trim();
        if (!l.isEmpty()) lines.push_back(l);
      }
      f.close();
    }
  }

  String record = String(seq) + "|" + nivel + "|" + (arribaOk ? "1" : "0") + "|" +
                  (abajoOk ? "1" : "0") + "|" + ledMode + "|" +
                  String(telemetryIntervalMs) + "|" + String(uptimeMs);

  // Si se llena el tope circular, descarta la mitad más antigua (FIFO) evitando borrar en cada ciclo
  if (lines.size() >= MAX_BUFFERED_RECORDS) {
    size_t keepStart = lines.size() / 2;
    File wf = LittleFS.open(QUEUE_FILE_PATH, "w");
    if (wf) {
      for (size_t i = keepStart; i < lines.size(); ++i) {
        wf.println(lines[i]);
      }
      wf.println(record);
      wf.close();
    }
  } else {
    File af = LittleFS.open(QUEUE_FILE_PATH, "a");
    if (af) {
      af.println(record);
      af.close();
    }
  }
  hasBufferedRecords = true;
}

static void drainFlashBufferChunk() {
  if (!hasBufferedRecords || !cliente.connected()) return;
  if (!LittleFS.exists(QUEUE_FILE_PATH)) {
    hasBufferedRecords = false;
    return;
  }

  File f = LittleFS.open(QUEUE_FILE_PATH, "r");
  if (!f) return;

  std::vector<String> lines;
  while (f.available()) {
    String l = f.readStringUntil('\n');
    l.trim();
    if (!l.isEmpty()) lines.push_back(l);
  }
  f.close();

  if (lines.empty()) {
    LittleFS.remove(QUEUE_FILE_PATH);
    hasBufferedRecords = false;
    return;
  }

  size_t sent = 0;
  for (size_t i = 0; i < lines.size() && sent < 3 && cliente.connected(); ++i) {
    String& rec = lines[i];
    int p1 = rec.indexOf('|');
    int p2 = rec.indexOf('|', p1 + 1);
    int p3 = rec.indexOf('|', p2 + 1);
    int p4 = rec.indexOf('|', p3 + 1);
    int p5 = rec.indexOf('|', p4 + 1);
    int p6 = rec.indexOf('|', p5 + 1);
    if (p1 < 0 || p2 < 0 || p3 < 0 || p4 < 0 || p5 < 0 || p6 < 0) {
      sent++;
      continue;
    }

    uint32_t rSeq = static_cast<uint32_t>(rec.substring(0, p1).toInt());
    String rNivel = rec.substring(p1 + 1, p2);
    bool rArriba = rec.substring(p2 + 1, p3) == "1";
    bool rAbajo = rec.substring(p3 + 1, p4) == "1";
    String rLed = rec.substring(p4 + 1, p5);
    uint32_t rInt = static_cast<uint32_t>(rec.substring(p5 + 1, p6).toInt());
    uint32_t rUp = static_cast<uint32_t>(rec.substring(p6 + 1).toInt());

    String frame = buildTelemetryFrame(rSeq, rNivel, rArriba, rAbajo, rLed, rInt, true, rUp);
    cliente.print(frame);
    sent++;
  }

  if (sent >= lines.size()) {
    LittleFS.remove(QUEUE_FILE_PATH);
    hasBufferedRecords = false;
  } else {
    File wf = LittleFS.open(QUEUE_FILE_PATH, "w");
    if (wf) {
      for (size_t i = sent; i < lines.size(); ++i) {
        wf.println(lines[i]);
      }
      wf.close();
    }
  }
}

// --- Procesamiento de órdenes entrantes ---
static bool isDigitsOnly(const String& s) {
  if (s.isEmpty()) return false;
  for (size_t i = 0; i < s.length(); ++i) {
    if (!isDigit(s[i])) return false;
  }
  return true;
}

static void handleIncomingFrame(const String& raw) {
  if (raw.length() < 2 || raw[0] != '{' || raw[raw.length() - 1] != '}') {
    Serial.println("[RX] Trama descartada: delimitador JSON incompleto");
    return;
  }

  String type;
  uint32_t seq = 0;
  String cmd;
  String value = "";
  String rxHmac;

  if (!extractJsonString(raw, "type", type) || type != "CMD" ||
      !extractJsonULong(raw, "seq", seq) ||
      !extractJsonString(raw, "cmd", cmd) ||
      !extractJsonString(raw, "hmac", rxHmac)) {
    sendAckOrErr("ERR", seq, cmd.isEmpty() ? "MALFORMED" : cmd, "INVALID_FRAME");
    return;
  }
  extractJsonIntOrString(raw, "value", value);

  String canonical = "CMD|" + String(seq) + "|" + cmd + "|" + value;
  String expectedHmac = computeHmacHex(canonical);
  rxHmac.toLowerCase();
  if (!constantTimeEquals(rxHmac, expectedHmac)) {
    Serial.println("[SEC] HMAC inválido rechazado");
    sendAckOrErr("ERR", seq, cmd, "INVALID_HMAC");
    return;
  }

  cmd.toUpperCase();
  if (cmd == "SET_LED") {
    String mode = value;
    mode.toUpperCase();
    if (mode == "AUTO" || mode == "ON" || mode == "OFF") {
      ledMode = mode;
      prefs.putString("led_mode", ledMode);
      sendAckOrErr("ACK", seq, cmd, "LED=" + ledMode);
    } else {
      sendAckOrErr("ERR", seq, cmd, "INVALID_VALUE");
    }
  } else if (cmd == "SET_INTERVAL") {
    if (!isDigitsOnly(value)) {
      sendAckOrErr("ERR", seq, cmd, "OUT_OF_RANGE");
      return;
    }
    long parsed = value.toInt();
    if (parsed < static_cast<long>(MIN_INTERVAL_MS) || parsed > static_cast<long>(MAX_INTERVAL_MS)) {
      sendAckOrErr("ERR", seq, cmd, "OUT_OF_RANGE");
    } else {
      telemetryIntervalMs = static_cast<uint32_t>(parsed);
      prefs.putUInt("interval_ms", telemetryIntervalMs);
      sendAckOrErr("ACK", seq, cmd, "INTERVAL_MS=" + String(telemetryIntervalMs));
    }
  } else if (cmd == "PING") {
    sendAckOrErr("ACK", seq, cmd, "PONG");
  } else {
    sendAckOrErr("ERR", seq, cmd, "UNKNOWN_CMD");
  }
}

static void pollIncomingCommands() {
  while (cliente.connected() && cliente.available() > 0) {
    char c = static_cast<char>(cliente.read());
    if (c == '\r') continue;
    if (c == '\n') {
      String line = rxLineBuffer;
      rxLineBuffer = "";
      line.trim();
      if (!line.isEmpty()) {
        handleIncomingFrame(line);
      }
    } else {
      if (rxLineBuffer.length() < MAX_RX_LINE_LEN) {
        rxLineBuffer += c;
      } else {
        // Descarta tramas sobredimensionadas sin bloquear
        rxLineBuffer = "";
      }
    }
  }
}

// --- Reconexión con backoff exponencial ---
static void ensureConnectivity(uint32_t now) {
  if (WiFi.status() != WL_CONNECTED) {
    if (cliente.connected()) cliente.stop();
    if (now >= nextWifiAttemptMs) {
      Serial.printf("[Wi-Fi] Reintentando conexión (backoff %lu ms)...\n", wifiBackoffMs);
      WiFi.disconnect(false);
      WiFi.begin(WIFI_SSID, WIFI_PASS);
      nextWifiAttemptMs = now + wifiBackoffMs;
      wifiBackoffMs = min(wifiBackoffMs * 2, BACKOFF_MAX_MS);
    }
    return;
  }

  wifiBackoffMs = BACKOFF_MIN_MS;

  if (!cliente.connected()) {
    rxLineBuffer = "";
    if (now >= nextTcpAttemptMs) {
      Serial.printf("[TCP] Conectando a %s:%d (backoff %lu ms)...\n", STATION_HOST, STATION_PORT, tcpBackoffMs);
      if (cliente.connect(STATION_HOST, STATION_PORT)) {
        Serial.println("[TCP] Enlace establecido");
        tcpBackoffMs = BACKOFF_MIN_MS;
        nextTcpAttemptMs = now;
      } else {
        nextTcpAttemptMs = now + tcpBackoffMs;
        tcpBackoffMs = min(tcpBackoffMs * 2, BACKOFF_MAX_MS);
      }
    }
  } else {
    tcpBackoffMs = BACKOFF_MIN_MS;
  }
}

void setup() {
  Serial.begin(115200);
  delay(200);

  pinMode(FLOTADOR_ARRIBA_PIN, INPUT_PULLUP);
  pinMode(FLOTADOR_ABAJO_PIN, INPUT_PULLUP);
  pinMode(LED_BUILTIN_PIN, OUTPUT);
  digitalWrite(LED_BUILTIN_PIN, LOW);

  if (isWeakOrDefaultSecret(HMAC_SHARED_SECRET) || isWeakSsidOrPass(WIFI_SSID, WIFI_PASS)) {
    securityBlocked = true;
    Serial.println("[SEGURIDAD] BLOQUEADO: Configura credenciales reales y un HMAC_SHARED_SECRET fuerte (>=12 chars) en firmware/secrets.h.");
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

  if (LittleFS.begin(true)) {
    hasBufferedRecords = LittleFS.exists(QUEUE_FILE_PATH);
  }

  WiFi.mode(WIFI_STA);
  WiFi.begin(WIFI_SSID, WIFI_PASS);
  nextWifiAttemptMs = millis() + wifiBackoffMs;
  Serial.println("[FLOTADOR] Nodo dual ES3 iniciado (telemetría cada 5 s por defecto)");
}

void loop() {
  if (securityBlocked) {
    digitalWrite(LED_BUILTIN_PIN, ((millis() / 250) % 2) == 0 ? HIGH : LOW);
    delay(50);
    return;
  }

  uint32_t now = millis();
  ensureConnectivity(now);
  pollIncomingCommands();

  bool arribaOk = false;
  bool abajoOk = false;
  String nivel;
  readFloats(arribaOk, abajoOk, nivel);
  updateLedOutput(nivel, cliente.connected());

  if (cliente.connected() && hasBufferedRecords) {
    drainFlashBufferChunk();
  }

  if (now - lastTelemetryMs >= telemetryIntervalMs) {
    lastTelemetryMs = now;
    txSeq++;
    if (cliente.connected()) {
      String frame = buildTelemetryFrame(
          txSeq, nivel, arribaOk, abajoOk, ledMode, telemetryIntervalMs, false, now
      );
      cliente.print(frame);
      Serial.printf("[TX] %s", frame.c_str());
    } else {
      bool stateChanged = (nivel != lastFlashNivel);
      bool flashPeriodElapsed = (now - lastFlashWriteMs >= OFFLINE_FLASH_MIN_PERIOD_MS);
      if (stateChanged || flashPeriodElapsed) {
        appendOfflineReadingToFlash(txSeq, nivel, arribaOk, abajoOk, now);
        lastFlashNivel = nivel;
        lastFlashWriteMs = now;
        Serial.printf("[FLASH] Guardado offline seq=%lu nivel=%s\n", txSeq, nivel.c_str());
      }
    }
  }

  delay(25);
}
