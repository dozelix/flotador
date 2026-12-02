#pragma once

#include <Arduino.h>

bool isWeakOrDefaultSecret(const char* secret);
bool isWeakSsidOrPass(const char* ssid, const char* pass);
String computeHmacHex(const String& canonicalPayload, const char* secret);
bool constantTimeEquals(const String& a, const String& b);
