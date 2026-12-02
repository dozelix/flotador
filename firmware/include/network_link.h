#pragma once

#include <Arduino.h>
#include <WiFiClient.h>

using LineCallback = void (*)(const String& line);

void initWifiLink(const char* ssid, const char* pass);
void ensureConnectivity(uint32_t now, const char* ssid, const char* pass, const char* host, uint16_t port);
void pollIncomingLines(LineCallback onLine);
bool isTcpConnected();
WiFiClient& getTcpClient();
