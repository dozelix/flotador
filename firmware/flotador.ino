/*
 * flotador — nodo de monitoreo de nivel de estanque
 * -------------------------------------------------
 * Placa: ESP32 DevKit V1 (Arduino IDE, board "ESP32 Dev Module").
 * Sensor: flotador magnético con rosca 10 mm (2 hilos, reed) en GPIO 4.
 *   Cerrado a GND = nivel OK; abierto = en seco (fail-safe).
 * Enlace: Wi-Fi local (ESP32 cliente TCP a la IP de la app).
 *
 * Configuración: edita las líneas de abajo o crea secrets.h en esta carpeta.
 */

#include <WiFi.h>
#include <WiFiClient.h>

// --- Configuración (edita aquí o usa secrets.h) ---
#ifndef WIFI_SSID
#define WIFI_SSID "TU_RED"
#endif
#ifndef WIFI_PASS
#define WIFI_PASS "TU_CLAVE"
#endif
#ifndef STATION_HOST
#define STATION_HOST "192.168.1.50"
#endif
#ifndef STATION_PORT
#define STATION_PORT 44820
#endif

static const uint8_t FLOTADOR_PIN = 4;
static WiFiClient cliente;

void setup() {
  Serial.begin(115200);
  delay(200);
  pinMode(FLOTADOR_PIN, INPUT_PULLUP);

  WiFi.mode(WIFI_STA);
  WiFi.begin(WIFI_SSID, WIFI_PASS);
  Serial.printf("[Wi-Fi] Conectando a \"%s\"", WIFI_SSID);
  uint32_t inicio = millis();
  while (WiFi.status() != WL_CONNECTED && millis() - inicio < 10000) {
    delay(250);
    Serial.print('.');
  }
  Serial.println();
  if (WiFi.status() == WL_CONNECTED) {
    Serial.printf("[Wi-Fi] Conectado: %s\n", WiFi.localIP().toString().c_str());
  } else {
    Serial.println("[Wi-Fi] Sin conexión; se reintentará en loop.");
  }
  Serial.println("[FLOTADOR] nodo de nivel iniciado");
}

void loop() {
  bool nivelOk = (digitalRead(FLOTADOR_PIN) == LOW);  // cerrado = hay agua
  const char* nivel = nivelOk ? "OK" : "SECO";
  Serial.printf("[NIVEL] %s\n", nivel);

  // Enlace TCP a la app (Wi-Fi local): envía JSON, una línea por lectura.
  if (!cliente.connected()) {
    if (cliente.connect(STATION_HOST, STATION_PORT)) {
      Serial.printf("[TCP] Conectado a %s:%d\n", STATION_HOST, STATION_PORT);
    }
  }
  if (cliente.connected()) {
    cliente.printf("{\"nivel\":\"%s\"}\n", nivel);
  }

  delay(1000);
}
