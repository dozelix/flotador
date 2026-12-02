#pragma once

#include <Arduino.h>
#include <WiFiClient.h>

bool initFlashBuffer();
bool hasBufferedReadings();
void appendOfflineReadingToFlash(
    uint32_t seq,
    const String& nivel,
    bool arribaOk,
    bool abajoOk,
    const String& ledMode,
    uint32_t intervalMs,
    uint32_t uptimeMs
);
void drainFlashBufferChunk(WiFiClient& client, const char* hmacSecret);
