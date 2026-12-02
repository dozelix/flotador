#pragma once

#if __has_include("secrets.h")
#include "secrets.h"

// Compatibilidad si secrets.h ya usaba nombres WIFI_SSID / WIFI_PASS / STATION_PORT
#if !defined(AP_SSID) && defined(WIFI_SSID)
#define AP_SSID WIFI_SSID
#endif

#if !defined(AP_PASS) && defined(WIFI_PASS)
#define AP_PASS WIFI_PASS
#endif

#if !defined(AP_PORT)
#if defined(STATION_PORT)
#define AP_PORT STATION_PORT
#else
#define AP_PORT 44820
#endif
#endif

#if !defined(AP_SSID) || !defined(AP_PASS) || !defined(HMAC_SHARED_SECRET)
#error "include/secrets.h debe definir AP_SSID, AP_PASS y HMAC_SHARED_SECRET."
#endif
#else
#error "Falta include/secrets.h. Copia include/secrets.h.example a include/secrets.h y define tus credenciales."
#endif
