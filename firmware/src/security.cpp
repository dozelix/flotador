#include "security.h"

#include <cstdint>
#include <cstdio>
#include <cstring>

namespace {

constexpr uint32_t SHA256_K[64] = {
    0x428a2f98u, 0x71374491u, 0xb5c0fbcfu, 0xe9b5dba5u, 0x3956c25bu, 0x59f111f1u, 0x923f82a4u, 0xab1c5ed5u,
    0xd807aa98u, 0x12835b01u, 0x243185beu, 0x550c7dc3u, 0x72be5d74u, 0x80deb1feu, 0x9bdc06a7u, 0xc19bf174u,
    0xe49b69c1u, 0xefbe4786u, 0x0fc19dc6u, 0x240ca1ccu, 0x2de92c6fu, 0x4a7484aau, 0x5cb0a9dcu, 0x76f988dau,
    0x983e5152u, 0xa831c66du, 0xb00327c8u, 0xbf597fc7u, 0xc6e00bf3u, 0xd5a79147u, 0x06ca6351u, 0x14292967u,
    0x27b70a85u, 0x2e1b2138u, 0x4d2c6dfcu, 0x53380d13u, 0x650a7354u, 0x766a0abbu, 0x81c2c92eu, 0x92722c85u,
    0xa2bfe8a1u, 0xa81a664bu, 0xc24b8b70u, 0xc76c51a3u, 0xd192e819u, 0xd6990624u, 0xf40e3585u, 0x106aa070u,
    0x19a4c116u, 0x1e376c08u, 0x2748774cu, 0x34b0bcb5u, 0x391c0cb3u, 0x4ed8aa4au, 0x5b9cca4fu, 0x682e6ff3u,
    0x748f82eeu, 0x78a5636fu, 0x84c87814u, 0x8cc70208u, 0x90befffau, 0xa4506cebu, 0xbef9a3f7u, 0xc67178f2u
};

inline uint32_t rotr(uint32_t x, uint32_t n) {
  return (x >> n) | (x << (32u - n));
}

struct Sha256Ctx {
  uint32_t state[8];
  uint64_t bitLen;
  uint8_t buffer[64];
  size_t bufferLen;

  void init() {
    state[0] = 0x6a09e667u;
    state[1] = 0xbb67ae85u;
    state[2] = 0x3c6ef372u;
    state[3] = 0xa54ff53au;
    state[4] = 0x510e527fu;
    state[5] = 0x9b05688cu;
    state[6] = 0x1f83d9abu;
    state[7] = 0x5be0cd19u;
    bitLen = 0;
    bufferLen = 0;
  }

  void transform(const uint8_t block[64]) {
    uint32_t w[64];
    for (int i = 0; i < 16; ++i) {
      w[i] = (static_cast<uint32_t>(block[i * 4]) << 24) |
             (static_cast<uint32_t>(block[i * 4 + 1]) << 16) |
             (static_cast<uint32_t>(block[i * 4 + 2]) << 8) |
             static_cast<uint32_t>(block[i * 4 + 3]);
    }
    for (int i = 16; i < 64; ++i) {
      uint32_t s0 = rotr(w[i - 15], 7) ^ rotr(w[i - 15], 18) ^ (w[i - 15] >> 3);
      uint32_t s1 = rotr(w[i - 2], 17) ^ rotr(w[i - 2], 19) ^ (w[i - 2] >> 10);
      w[i] = w[i - 16] + s0 + w[i - 7] + s1;
    }

    uint32_t a = state[0];
    uint32_t b = state[1];
    uint32_t c = state[2];
    uint32_t d = state[3];
    uint32_t e = state[4];
    uint32_t f = state[5];
    uint32_t g = state[6];
    uint32_t h = state[7];

    for (int i = 0; i < 64; ++i) {
      uint32_t S1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25);
      uint32_t ch = (e & f) ^ ((~e) & g);
      uint32_t temp1 = h + S1 + ch + SHA256_K[i] + w[i];
      uint32_t S0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22);
      uint32_t maj = (a & b) ^ (a & c) ^ (b & c);
      uint32_t temp2 = S0 + maj;

      h = g;
      g = f;
      f = e;
      e = d + temp1;
      d = c;
      c = b;
      b = a;
      a = temp1 + temp2;
    }

    state[0] += a;
    state[1] += b;
    state[2] += c;
    state[3] += d;
    state[4] += e;
    state[5] += f;
    state[6] += g;
    state[7] += h;
  }

  void update(const uint8_t* data, size_t len) {
    for (size_t i = 0; i < len; ++i) {
      buffer[bufferLen++] = data[i];
      if (bufferLen == 64) {
        transform(buffer);
        bitLen += 512ULL;
        bufferLen = 0;
      }
    }
  }

  void finish(uint8_t outHash[32]) {
    bitLen += static_cast<uint64_t>(bufferLen) * 8ULL;

    buffer[bufferLen++] = 0x80;
    if (bufferLen > 56) {
      while (bufferLen < 64) {
        buffer[bufferLen++] = 0x00;
      }
      transform(buffer);
      bufferLen = 0;
    }
    while (bufferLen < 56) {
      buffer[bufferLen++] = 0x00;
    }

    for (int i = 0; i < 8; ++i) {
      buffer[56 + i] = static_cast<uint8_t>((bitLen >> ((7 - i) * 8)) & 0xFFu);
    }
    transform(buffer);

    for (int i = 0; i < 8; ++i) {
      outHash[i * 4] = static_cast<uint8_t>((state[i] >> 24) & 0xFFu);
      outHash[i * 4 + 1] = static_cast<uint8_t>((state[i] >> 16) & 0xFFu);
      outHash[i * 4 + 2] = static_cast<uint8_t>((state[i] >> 8) & 0xFFu);
      outHash[i * 4 + 3] = static_cast<uint8_t>(state[i] & 0xFFu);
    }
  }
};

void computeHmacSha256Raw(
    const uint8_t* key,
    size_t keyLen,
    const uint8_t* msg,
    size_t msgLen,
    uint8_t outHmac[32]
) {
  uint8_t paddedKey[64];
  std::memset(paddedKey, 0x00, sizeof(paddedKey));

  if (keyLen > 64) {
    Sha256Ctx keyCtx;
    keyCtx.init();
    keyCtx.update(key, keyLen);
    keyCtx.finish(paddedKey);
  } else if (keyLen > 0) {
    std::memcpy(paddedKey, key, keyLen);
  }

  uint8_t ipad[64];
  uint8_t opad[64];
  for (size_t i = 0; i < 64; ++i) {
    ipad[i] = static_cast<uint8_t>(paddedKey[i] ^ 0x36u);
    opad[i] = static_cast<uint8_t>(paddedKey[i] ^ 0x5cu);
  }

  uint8_t innerHash[32];
  Sha256Ctx innerCtx;
  innerCtx.init();
  innerCtx.update(ipad, sizeof(ipad));
  if (msgLen > 0) {
    innerCtx.update(msg, msgLen);
  }
  innerCtx.finish(innerHash);

  Sha256Ctx outerCtx;
  outerCtx.init();
  outerCtx.update(opad, sizeof(opad));
  outerCtx.update(innerHash, sizeof(innerHash));
  outerCtx.finish(outHmac);
}

}  // namespace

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

bool isWeakApCredentials(const char* ssid, const char* pass) {
  String s(ssid ? ssid : "");
  String p(pass ? pass : "");
  s.trim();
  p.trim();
  if (s.isEmpty() || p.isEmpty()) return true;
  if (p.length() < 8) return true;  // WPA2-PSK SoftAP requiere mínimo 8 caracteres
  if (s == "TU_RED" || s == "ESP32" || s == "NOMBRE_DE_TU_RED_WIFI" ||
      s == "NOMBRE_DE_TU_RED_AP_ESP32") {
    return true;
  }
  if (p == "12345678" || p == "password" || p == "TU_CLAVE" ||
      p == "CLAVE_REAL_DE_TU_RED_WIFI" || p == "CLAVE_AP_MINIMO_8_CARACTERES") {
    return true;
  }
  return false;
}

String computeHmacHex(const String& canonicalPayload, const char* secret) {
  const uint8_t* keyPtr = reinterpret_cast<const uint8_t*>(secret ? secret : "");
  size_t keyLen = secret ? std::strlen(secret) : 0;
  const uint8_t* msgPtr = reinterpret_cast<const uint8_t*>(canonicalPayload.c_str());
  size_t msgLen = canonicalPayload.length();

  uint8_t hmacResult[32];
  computeHmacSha256Raw(keyPtr, keyLen, msgPtr, msgLen, hmacResult);

  char hexBuf[65];
  for (int i = 0; i < 32; ++i) {
    std::snprintf(&hexBuf[i * 2], 3, "%02x", hmacResult[i]);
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
