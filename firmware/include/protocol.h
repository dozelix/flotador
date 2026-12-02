#pragma once

#include <Arduino.h>

struct ParsedCommandFrame {
  bool valid = false;
  uint32_t seq = 0;
  String cmd;
  String value;
  String errorReason;
};

String buildTelemetryFrame(
    uint32_t seq,
    const String& nivel,
    bool arribaOk,
    bool abajoOk,
    const String& ledMode,
    uint32_t intervalMs,
    bool buffered,
    uint32_t uptimeMs,
    const char* hmacSecret
);

String buildAckOrErrFrame(
    const char* type,
    uint32_t seq,
    const String& cmd,
    const String& msg,
    const char* hmacSecret
);

ParsedCommandFrame parseAndVerifyCommandFrame(
    const String& rawLine,
    const char* hmacSecret
);

bool isDigitsOnly(const String& s);
