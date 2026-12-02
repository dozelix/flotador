#include "sensors.h"
#include "config.h"

void initSensorsAndLed() {
  pinMode(FLOTADOR_ARRIBA_PIN, INPUT_PULLUP);
  pinMode(FLOTADOR_ABAJO_PIN, INPUT_PULLUP);
  pinMode(LED_BUILTIN_PIN, OUTPUT);
  digitalWrite(LED_BUILTIN_PIN, LOW);
}

FloatReading readFloatSensors() {
  FloatReading reading;
  // Flotador superior (GPIO 4) invertido: mirando al suelo cierra reed a GND (LOW = sin agua);
  // al subir con el agua abre contacto (HIGH = agua presente).
  reading.arribaOk = (digitalRead(FLOTADOR_ARRIBA_PIN) == HIGH);
  // Flotador inferior (GPIO 5) directo: cerrado a GND (LOW = agua presente).
  reading.abajoOk = (digitalRead(FLOTADOR_ABAJO_PIN) == LOW);

  if (reading.arribaOk && reading.abajoOk) {
    reading.nivel = "LLENO";
  } else if (!reading.arribaOk && reading.abajoOk) {
    reading.nivel = "MEDIO";
  } else if (!reading.arribaOk && !reading.abajoOk) {
    reading.nivel = "SECO";
  } else {
    reading.nivel = "FALLA";
  }
  return reading;
}

void updateLedOutput(const String& ledMode, const String& nivel, bool tcpConnected) {
  if (ledMode == "ON") {
    digitalWrite(LED_BUILTIN_PIN, HIGH);
  } else if (ledMode == "OFF") {
    digitalWrite(LED_BUILTIN_PIN, LOW);
  } else {
    // Modo AUTO: encendido fijo en alarma (SECO / FALLA), parpadeo lento sin TCP, apagado si estable
    if (nivel == "SECO" || nivel == "FALLA") {
      digitalWrite(LED_BUILTIN_PIN, HIGH);
    } else if (!tcpConnected) {
      bool blinkOn = ((millis() / 600UL) % 2UL) == 0UL;
      digitalWrite(LED_BUILTIN_PIN, blinkOn ? HIGH : LOW);
    } else {
      digitalWrite(LED_BUILTIN_PIN, LOW);
    }
  }
}
