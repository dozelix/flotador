#include "protocol.h"
#include "security.h"

#include <cstring>

namespace {

String jsonEscape(const String& raw) {
  String out;
  out.reserve(raw.length() + 4);
  for (size_t i = 0; i < raw.length(); ++i) {
    char c = raw[i];
    if (c == '"' || c == '\\') {
      out += '\\';
      out += c;
    } else if (static_cast<unsigned char>(c) >= 0x20) {
      out += c;
    }
  }
  return out;
}

int findJsonValueStart(const String& json, const char* key) {
  String pattern = String("\"") + key + "\"";
  int searchFrom = 0;
  while (searchFrom < static_cast<int>(json.length())) {
    int keyPos = json.indexOf(pattern, searchFrom);
    if (keyPos < 0) return -1;

    int prev = keyPos - 1;
    while (prev >= 0 && (json[prev] == ' ' || json[prev] == '\t')) {
      prev--;
    }
    if (prev >= 0 && json[prev] != '{' && json[prev] != ',') {
      searchFrom = keyPos + static_cast<int>(pattern.length());
      continue;
    }

    int afterKey = keyPos + static_cast<int>(pattern.length());
    while (afterKey < static_cast<int>(json.length()) &&
           (json[afterKey] == ' ' || json[afterKey] == '\t')) {
      afterKey++;
    }
    if (afterKey >= static_cast<int>(json.length()) || json[afterKey] != ':') {
      searchFrom = afterKey;
      continue;
    }

    int valStart = afterKey + 1;
    while (valStart < static_cast<int>(json.length()) &&
           (json[valStart] == ' ' || json[valStart] == '\t')) {
      valStart++;
    }
    return (valStart < static_cast<int>(json.length())) ? valStart : -1;
  }
  return -1;
}

bool extractJsonString(const String& json, const char* key, String& outValue) {
  int valStart = findJsonValueStart(json, key);
  if (valStart < 0 || json[valStart] != '"') return false;

  String val;
  bool escaped = false;
  for (int i = valStart + 1; i < static_cast<int>(json.length()); ++i) {
    char c = json[i];
    if (escaped) {
      val += c;
      escaped = false;
    } else if (c == '\\') {
      escaped = true;
    } else if (c == '"') {
      outValue = val;
      return true;
    } else {
      val += c;
    }
  }
  return false;
}

bool extractJsonIntOrString(const String& json, const char* key, String& outValue) {
  if (extractJsonString(json, key, outValue)) return true;

  int valStart = findJsonValueStart(json, key);
  if (valStart < 0) return false;

  int i = valStart;
  String num;
  while (i < static_cast<int>(json.length()) && (isDigit(json[i]) || json[i] == '-')) {
    num += json[i];
    i++;
  }
  if (num.isEmpty()) return false;
  // El token numérico debe cerrar en un delimitador JSON: rechaza "seq":1x
  if (i < static_cast<int>(json.length())) {
    char terminator = json[i];
    bool isDelimiter = terminator == ',' || terminator == '}' || terminator == ' ' ||
                       terminator == '\n' || terminator == '\r' || terminator == '\t';
    if (!isDelimiter) return false;
  }
  outValue = num;
  return true;
}

bool extractJsonULong(const String& json, const char* key, uint32_t& outVal) {
  String raw;
  if (!extractJsonIntOrString(json, key, raw)) return false;
  if (raw.isEmpty()) return false;
  for (size_t i = 0; i < raw.length(); ++i) {
    if (!isDigit(raw[i])) return false;
  }
  outVal = static_cast<uint32_t>(raw.toInt());
  return true;
}

}  // namespace

bool isDigitsOnly(const String& s) {
  if (s.isEmpty()) return false;
  for (size_t i = 0; i < s.length(); ++i) {
    if (!isDigit(s[i])) return false;
  }
  return true;
}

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
) {
  String arribaStr = arribaOk ? "true" : "false";
  String abajoStr = abajoOk ? "true" : "false";
  String bufStr = buffered ? "true" : "false";
  String canonical = "TELEMETRY|" + String(seq) + "|" + nivel + "|" + arribaStr + "|" +
                     abajoStr + "|" + ledMode + "|" + String(intervalMs) + "|" +
                     bufStr + "|" + String(uptimeMs);
  String hmac = computeHmacHex(canonical, hmacSecret);

  return "{\"type\":\"TELEMETRY\",\"seq\":" + String(seq) +
         ",\"nivel\":\"" + nivel + "\"" +
         ",\"arriba\":" + arribaStr +
         ",\"abajo\":" + abajoStr +
         ",\"led\":\"" + ledMode + "\"" +
         ",\"intervalMs\":" + String(intervalMs) +
         ",\"buffered\":" + bufStr +
         ",\"uptimeMs\":" + String(uptimeMs) +
         ",\"hmac\":\"" + hmac + "\"}\n";
}

String buildAckOrErrFrame(
    const char* type,
    uint32_t seq,
    const String& cmd,
    const String& msg,
    const char* hmacSecret
) {
  uint32_t up = millis();
  String safeCmd = jsonEscape(cmd);
  String safeMsg = jsonEscape(msg);
  String canonical = String(type) + "|" + String(seq) + "|" + safeCmd + "|" + safeMsg + "|" + String(up);
  String hmac = computeHmacHex(canonical, hmacSecret);
  const char* fieldKey = (strcmp(type, "ACK") == 0) ? "detail" : "reason";

  return String("{\"type\":\"") + type +
         "\",\"seq\":" + String(seq) +
         ",\"cmd\":\"" + safeCmd + "\"" +
         ",\"" + fieldKey + "\":\"" + safeMsg + "\"" +
         ",\"uptimeMs\":" + String(up) +
         ",\"hmac\":\"" + hmac + "\"}\n";
}

ParsedCommandFrame parseAndVerifyCommandFrame(
    const String& rawLine,
    const char* hmacSecret
) {
  ParsedCommandFrame result;
  if (rawLine.length() < 2 || rawLine[0] != '{' || rawLine[rawLine.length() - 1] != '}') {
    result.errorReason = "MALFORMED_BOUNDARY";
    return result;
  }

  String type;
  uint32_t seq = 0;
  String cmd;
  String value = "";
  String rxHmac;

  if (!extractJsonString(rawLine, "type", type) || type != "CMD" ||
      !extractJsonULong(rawLine, "seq", seq) ||
      !extractJsonString(rawLine, "cmd", cmd) ||
      !extractJsonString(rawLine, "hmac", rxHmac)) {
    result.seq = seq;
    result.cmd = cmd.isEmpty() ? "MALFORMED" : cmd;
    result.errorReason = "INVALID_FRAME";
    return result;
  }
  extractJsonIntOrString(rawLine, "value", value);

  String canonical = "CMD|" + String(seq) + "|" + cmd + "|" + value;
  String expectedHmac = computeHmacHex(canonical, hmacSecret);
  rxHmac.toLowerCase();

  result.seq = seq;
  result.cmd = cmd;
  result.value = value;

  if (!constantTimeEquals(rxHmac, expectedHmac)) {
    result.errorReason = "INVALID_HMAC";
    return result;
  }

  result.valid = true;
  return result;
}
