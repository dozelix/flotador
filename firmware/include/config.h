#pragma once

#include <Arduino.h>

// Pines de hardware (ESP32 DevKit V1)
static constexpr uint8_t FLOTADOR_ARRIBA_PIN = 4;
static constexpr uint8_t FLOTADOR_ABAJO_PIN = 5;
static constexpr uint8_t LED_BUILTIN_PIN = 2;

// Intervalos de telemetría (ms)
static constexpr uint32_t DEFAULT_INTERVAL_MS = 1000;
static constexpr uint32_t MIN_INTERVAL_MS = 1000;
static constexpr uint32_t MAX_INTERVAL_MS = 60000;

// Buffer circular en flash LittleFS
static constexpr uint32_t OFFLINE_FLASH_MIN_PERIOD_MS = 30000;
static constexpr size_t MAX_BUFFERED_RECORDS = 120;
static constexpr const char* QUEUE_FILE_PATH = "/queue.jsonl";

// Protocolo JSON por línea
static constexpr size_t MAX_RX_LINE_LEN = 512;

// Reconexión con retroceso exponencial (ms)
static constexpr uint32_t BACKOFF_MIN_MS = 1000;
static constexpr uint32_t BACKOFF_MAX_MS = 30000;
