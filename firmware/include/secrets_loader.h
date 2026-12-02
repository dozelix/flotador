#pragma once

#if __has_include("secrets.h")
#include "secrets.h"
#else
#error "Falta firmware/include/secrets.h. Copia firmware/include/secrets.h.example a firmware/include/secrets.h y define tus credenciales."
#endif

#if !defined(WIFI_SSID) || !defined(WIFI_PASS) || !defined(STATION_HOST) || !defined(STATION_PORT) || !defined(HMAC_SHARED_SECRET)
#error "firmware/include/secrets.h debe definir WIFI_SSID, WIFI_PASS, STATION_HOST, STATION_PORT y HMAC_SHARED_SECRET."
#endif
