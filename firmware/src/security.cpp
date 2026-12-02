#include "security.h"

#include <cstring>
#include <mbedtls/md.h>

bool isWeakOrDefaultSecret(const char* secret) {
  if (secret == nullptr) return true;
  String s(secret);
  s.trim();
  if (s.length() < 12) return true;
  if (s == "1234" || s == "0000" || s == "123456" || s == "12345678" ||
      s == "password" || s == "admin" || s == "flotador" || s == "TU_CLAVE") {
    return true;
  }
  if (s.startsWith("REEMPLAZAR")) return true;
  return false;
}

bool isWeakSsidOrPass(const char* ssid, const char* pass) {
  String s(ssid ? ssid : "");
  String p(pass ? pass : "");
  return s.isEmpty() || p.isEmpty() || s == "TU_RED" || p == "TU_CLAVE" ||
         s == "NOMBRE_DE_TU_RED_WIFI" || p == "CLAVE_REAL_DE_TU_RED_WIFI";
}

String computeHmacHex(const String& canonicalPayload, const char* secret) {
  uint8_t hmacResult[32];
  mbedtls_md_context_t ctx;
  mbedtls_md_init(&ctx);
  const mbedtls_md_info_t* mdInfo = mbedtls_md_info_from_type(MBEDTLS_MD_SHA256);
  mbedtls_md_setup(&ctx, mdInfo, 1);
  mbedtls_md_hmac_starts(
      &ctx,
      reinterpret_cast<const unsigned char*>(secret),
      strlen(secret)
  );
  mbedtls_md_hmac_update(
      &ctx,
      reinterpret_cast<const unsigned char*>(canonicalPayload.c_str()),
      canonicalPayload.length()
  );
  mbedtls_md_hmac_finish(&ctx, hmacResult);
  mbedtls_md_free(&ctx);

  char hexBuf[65];
  for (int i = 0; i < 32; ++i) {
    snprintf(&hexBuf[i * 2], 3, "%02x", hmacResult[i]);
  }
  hexBuf[64] = '\0';
  return String(hexBuf);
}

bool constantTimeEquals(const String& a, const String& b) {
  if (a.length() != b.length() || a.isEmpty()) return false;
  uint8_t diff = 0;
  for (size_t i = 0; i < a.length(); ++i) {
    diff |= static_cast<uint8_t>(a[i] ^ b[i]);
  }
  return diff == 0;
}
