#pragma once

#include <Arduino.h>
#include <WiFiClient.h>

using LineCallback = void (*)(const String& line);

void initSoftApLink(const char* apSsid, const char* apPass, uint16_t port);
void pollSoftApLink();
void pollIncomingLines(LineCallback onLine);
bool isTcpConnected();
WiFiClient& getTcpClient();
