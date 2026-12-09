#include "network_link.h"
#include "config.h"

#include <WiFi.h>

namespace {
WiFiServer* s_server = nullptr;
WiFiClient s_client;
bool s_wasConnected = false;
String s_rxLineBuffer = "";
bool s_discardOversizedLine = false;
}  // namespace

void initSoftApLink(const char* apSsid, const char* apPass, uint16_t port) {
  WiFi.persistent(false);
  WiFi.softAPdisconnect(true);
  WiFi.mode(WIFI_AP);
  delay(100);

  IPAddress apIp(192, 168, 4, 1);
  IPAddress gateway(192, 168, 4, 1);
  IPAddress subnet(255, 255, 255, 0);
  WiFi.softAPConfig(apIp, gateway, subnet);

  bool started = WiFi.softAP(apSsid, apPass, 1, 0, 4);
  if (started) {
    Serial.printf("[AP] Red Wi-Fi activa: SSID=%s IP=%s puerto=%u\n",
                  apSsid,
                  WiFi.softAPIP().toString().c_str(),
                  static_cast<unsigned>(port));
  } else {
    Serial.println("[AP] Error iniciando SoftAP (verifica SSID y clave >= 8 chars)");
  }

  if (s_server != nullptr) {
    s_server->stop();
    delete s_server;
  }
  s_server = new WiFiServer(port);
  s_server->begin();
  s_wasConnected = false;
}

void pollSoftApLink() {
  if (s_server == nullptr) return;

  // Si ya no hay estaciones asociadas al AP, cierra socket colgado de inmediato
  if (WiFi.softAPgetStationNum() == 0 && s_client) {
    if (s_wasConnected) {
      Serial.println("[TCP] Estación desconectada del AP; activando buffer flash");
    }
    s_client.stop();
    s_rxLineBuffer = "";
    s_discardOversizedLine = false;
    s_wasConnected = false;
  }

  if (s_server->hasClient()) {
    WiFiClient incoming = s_server->accept();
    if (incoming) {
      if (s_client && s_client.connected()) {
        s_client.stop();
      }
      s_client = incoming;
      s_client.setNoDelay(true);
      s_rxLineBuffer = "";
      s_discardOversizedLine = false;
      s_wasConnected = true;
      Serial.printf("[TCP] App conectada al AP desde %s\n",
                    s_client.remoteIP().toString().c_str());
    }
  }

  if (s_client && !s_client.connected()) {
    if (s_wasConnected) {
      Serial.println("[TCP] App desconectada; lecturas pendientes irán a LittleFS");
    }
    s_client.stop();
    s_rxLineBuffer = "";
    s_discardOversizedLine = false;
    s_wasConnected = false;
  }
}

void pollIncomingLines(LineCallback onLine) {
  while (s_client && s_client.connected() && s_client.available() > 0) {
    char c = static_cast<char>(s_client.read());
    if (c == '\r') continue;
    if (c == '\n') {
      if (s_discardOversizedLine) {
        // Fin de la trama sobredimensionada: se descarta completa.
        s_discardOversizedLine = false;
        s_rxLineBuffer = "";
        continue;
      }
      String line = s_rxLineBuffer;
      s_rxLineBuffer = "";
      line.trim();
      if (!line.isEmpty() && onLine != nullptr) {
        onLine(line);
      }
    } else {
      if (s_discardOversizedLine) continue;
      if (s_rxLineBuffer.length() < MAX_RX_LINE_LEN) {
        s_rxLineBuffer += c;
      } else {
        // Trama sobredimensionada: se marca descartar hasta el próximo '\n'
        // para que la cola no se interprete como una trama nueva.
        s_rxLineBuffer = "";
        s_discardOversizedLine = true;
      }
    }
  }
}

bool isTcpConnected() {
  return s_client && s_client.connected();
}

WiFiClient& getTcpClient() {
  return s_client;
}
