#pragma once

#include <Arduino.h>

struct FloatReading {
  bool arribaOk;
  bool abajoOk;
  String nivel;
};

void initSensorsAndLed();
FloatReading readFloatSensors();
void updateLedOutput(const String& ledMode, const String& nivel, bool tcpConnected);
