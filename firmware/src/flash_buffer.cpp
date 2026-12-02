#include "flash_buffer.h"
#include "config.h"
#include "protocol.h"

#include <LittleFS.h>
#include <vector>

namespace {
bool s_hasBufferedRecords = false;
}

bool initFlashBuffer() {
  if (!LittleFS.begin(true)) {
    s_hasBufferedRecords = false;
    return false;
  }
  s_hasBufferedRecords = LittleFS.exists(QUEUE_FILE_PATH);
  return true;
}

bool hasBufferedReadings() {
  return s_hasBufferedRecords;
}

void appendOfflineReadingToFlash(
    uint32_t seq,
    const String& nivel,
    bool arribaOk,
    bool abajoOk,
    const String& ledMode,
    uint32_t intervalMs,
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
                  String(intervalMs) + "|" + String(uptimeMs);

  // Al alcanzar el tope circular, descarta la mitad más antigua (FIFO) para proteger la flash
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
  s_hasBufferedRecords = true;
}

void drainFlashBufferChunk(WiFiClient& client, const char* hmacSecret) {
  if (!s_hasBufferedRecords || !client.connected()) return;
  if (!LittleFS.exists(QUEUE_FILE_PATH)) {
    s_hasBufferedRecords = false;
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
    s_hasBufferedRecords = false;
    return;
  }

  size_t sent = 0;
  for (size_t i = 0; i < lines.size() && sent < 3 && client.connected(); ++i) {
    const String& rec = lines[i];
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

    String frame = buildTelemetryFrame(rSeq, rNivel, rArriba, rAbajo, rLed, rInt, true, rUp, hmacSecret);
    client.print(frame);
    sent++;
  }

  if (sent >= lines.size()) {
    LittleFS.remove(QUEUE_FILE_PATH);
    s_hasBufferedRecords = false;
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
