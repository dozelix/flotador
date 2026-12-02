#include "network_link.h"
#include "config.h"

#include <WiFi.h>

namespace {
WiFiClient s_client;
uint32_t s_wifiBackoffMs = BACKOFF_MIN_MS;
uint32_t s_nextWifiAttemptMs = 0;
uint32_t s_tcpBackoffMs = BACKOFF_MIN_MS;
uint32_t s_nextTcpAttemptMs = 0;
String s_rxLineBuffer = "";
}  // namespace

void initWifiLink(const char* ssid, const char* pass) {
  WiFi.mode(WIFI_STA);
  WiFi.begin(ssid, pass);
  s_nextWifiAttemptMs = millis() + BACKOFF_MIN_MS;
}

void ensureConnectivity(uint32_t now, const char* ssid, const char* pass, const char* host, uint16_t port) {
  if (WiFi.status() != WL_CONNECTED) {
    if (s_client.connected()) s_client.stop();
    if (now >= s_nextWifiAttemptMs) {
      Serial.printf("[Wi-Fi] Reintentando conexión (backoff %lu ms)...\n",
                    static_cast<unsigned long>(s_wifiBackoffMs));
      WiFi.disconnect(false);
      WiFi.begin(ssid, pass);
      s_nextWifiAttemptMs = now + s_wifiBackoffMs;
      s_wifiBackoffMs = min(s_wifiBackoffMs * 2UL, BACKOFF_MAX_MS);
    }
    return;
  }

  s_wifiBackoffMs = BACKOFF_MIN_MS;

  if (!s_client.connected()) {
    s_rxLineBuffer = "";
    if (now >= s_nextTcpAttemptMs) {
      Serial.printf("[TCP] Conectando a %s:%u (backoff %lu ms)...\n",
                    host, static_cast<unsigned>(port),
                    static_cast<unsigned long>(s_tcpBackoffMs));
      if (s_client.connect(host, port)) {
        Serial.println("[TCP] Enlace establecido");
        s_tcpBackoffMs = BACKOFF_MIN_MS;
        s_nextTcpAttemptMs = now;
      } else {
        s_nextTcpAttemptMs = now + s_tcpBackoffMs;
        s_tcpBackoffMs = min(s_tcpBackoffMs * 2UL, BACKOFF_MAX_MS);
      }
    }
  } else {
    s_tcpBackoffMs = BACKOFF_MIN_MS;
  }
}

void pollIncomingLines(LineCallback onLine) {
  while (s_client.connected() && s_client.available() > 0) {
    char c = static_cast<char>(s_client.read());
    if (c == '\r') continue;
    if (c == '\n') {
      String line = s_rxLineBuffer;
      s_rxLineBuffer = "";
      line.trim();
      if (!line.isEmpty() && onLine != nullptr) {
        onLine(line);
      }
    } else {
      if (s_rxLineBuffer.length() < MAX_RX_LINE_LEN) {
        s_rxLineBuffer += c;
      } else {
        // Descarta tramas sobredimensionadas sin bloquear
        s_rxLineBuffer = "";
      }
    }
  }
}

bool isTcpConnected() {
  return s_client.connected();
}

WiFiClient& getTcpClient() {
  return s_client;
}
