#include "sha256.h"

#include <cstdio>
#include <cstring>

namespace cpic {
namespace {

constexpr uint32_t kRound[64] = {
        0x428a2f98u, 0x71374491u, 0xb5c0fbcfu, 0xe9b5dba5u, 0x3956c25bu, 0x59f111f1u,
        0x923f82a4u, 0xab1c5ed5u, 0xd807aa98u, 0x12835b01u, 0x243185beu, 0x550c7dc3u,
        0x72be5d74u, 0x80deb1feu, 0x9bdc06a7u, 0xc19bf174u, 0xe49b69c1u, 0xefbe4786u,
        0x0fc19dc6u, 0x240ca1ccu, 0x2de92c6fu, 0x4a7484aau, 0x5cb0a9dcu, 0x76f988dau,
        0x983e5152u, 0xa831c66du, 0xb00327c8u, 0xbf597fc7u, 0xc6e00bf3u, 0xd5a79147u,
        0x06ca6351u, 0x14292967u, 0x27b70a85u, 0x2e1b2138u, 0x4d2c6dfcu, 0x53380d13u,
        0x650a7354u, 0x766a0abbu, 0x81c2c92eu, 0x92722c85u, 0xa2bfe8a1u, 0xa81a664bu,
        0xc24b8b70u, 0xc76c51a3u, 0xd192e819u, 0xd6990624u, 0xf40e3585u, 0x106aa070u,
        0x19a4c116u, 0x1e376c08u, 0x2748774cu, 0x34b0bcb5u, 0x391c0cb3u, 0x4ed8aa4au,
        0x5b9cca4fu, 0x682e6ff3u, 0x748f82eeu, 0x78a5636fu, 0x84c87814u, 0x8cc70208u,
        0x90befffau, 0xa4506cebu, 0xbef9a3f7u, 0xc67178f2u};

inline uint32_t rotr(uint32_t value, int bits) {
    return (value >> bits) | (value << (32 - bits));
}

}  // namespace

Sha256::Sha256() : bitLength_(0), bufferLength_(0) {
    state_[0] = 0x6a09e667u;
    state_[1] = 0xbb67ae85u;
    state_[2] = 0x3c6ef372u;
    state_[3] = 0xa54ff53au;
    state_[4] = 0x510e527fu;
    state_[5] = 0x9b05688cu;
    state_[6] = 0x1f83d9abu;
    state_[7] = 0x5be0cd19u;
    std::memset(buffer_, 0, sizeof(buffer_));
}

void Sha256::transform(const uint8_t block[64]) {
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

    uint32_t a = state_[0];
    uint32_t b = state_[1];
    uint32_t c = state_[2];
    uint32_t d = state_[3];
    uint32_t e = state_[4];
    uint32_t f = state_[5];
    uint32_t g = state_[6];
    uint32_t h = state_[7];

    for (int i = 0; i < 64; ++i) {
        uint32_t s1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25);
        uint32_t ch = (e & f) ^ ((~e) & g);
        uint32_t temp1 = h + s1 + ch + kRound[i] + w[i];
        uint32_t s0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22);
        uint32_t maj = (a & b) ^ (a & c) ^ (b & c);
        uint32_t temp2 = s0 + maj;
        h = g;
        g = f;
        f = e;
        e = d + temp1;
        d = c;
        c = b;
        b = a;
        a = temp1 + temp2;
    }

    state_[0] += a;
    state_[1] += b;
    state_[2] += c;
    state_[3] += d;
    state_[4] += e;
    state_[5] += f;
    state_[6] += g;
    state_[7] += h;
}

void Sha256::update(const void* data, size_t length) {
    const uint8_t* input = static_cast<const uint8_t*>(data);
    bitLength_ += static_cast<uint64_t>(length) * 8u;

    while (length > 0) {
        size_t space = 64 - bufferLength_;
        size_t take = length < space ? length : space;
        std::memcpy(buffer_ + bufferLength_, input, take);
        bufferLength_ += take;
        input += take;
        length -= take;
        if (bufferLength_ == 64) {
            transform(buffer_);
            bufferLength_ = 0;
        }
    }
}

void Sha256::finish(uint8_t out[32]) {
    uint64_t bitLength = bitLength_;
    uint8_t pad = 0x80;
    update(&pad, 1);

    uint8_t zero = 0;
    while (bufferLength_ != 56) {
        update(&zero, 1);
    }

    uint8_t lengthBytes[8];
    for (int i = 0; i < 8; ++i) {
        lengthBytes[i] = static_cast<uint8_t>((bitLength >> (56 - i * 8)) & 0xffu);
    }
    update(lengthBytes, sizeof(lengthBytes));
    // update() altera bitLength_, por eso se guardó el valor original arriba.

    for (int i = 0; i < 8; ++i) {
        out[i * 4] = static_cast<uint8_t>((state_[i] >> 24) & 0xffu);
        out[i * 4 + 1] = static_cast<uint8_t>((state_[i] >> 16) & 0xffu);
        out[i * 4 + 2] = static_cast<uint8_t>((state_[i] >> 8) & 0xffu);
        out[i * 4 + 3] = static_cast<uint8_t>(state_[i] & 0xffu);
    }
}

std::string Sha256::hex(const uint8_t digest[32]) {
    static const char* kHex = "0123456789abcdef";
    std::string out;
    out.reserve(64);
    for (int i = 0; i < 32; ++i) {
        out.push_back(kHex[digest[i] >> 4]);
        out.push_back(kHex[digest[i] & 0x0f]);
    }
    return out;
}

std::string Sha256::hashString(const std::string& text) {
    Sha256 sha;
    sha.update(text.data(), text.size());
    uint8_t digest[32];
    sha.finish(digest);
    return hex(digest);
}

bool Sha256::hashFile(const std::string& path, std::string* outHex) {
    FILE* file = std::fopen(path.c_str(), "rb");
    if (file == nullptr) {
        return false;
    }

    Sha256 sha;
    uint8_t buffer[64 * 1024];
    size_t read = 0;
    while ((read = std::fread(buffer, 1, sizeof(buffer), file)) > 0) {
        sha.update(buffer, read);
    }
    bool ok = std::ferror(file) == 0;
    std::fclose(file);
    if (!ok) {
        return false;
    }

    uint8_t digest[32];
    sha.finish(digest);
    if (outHex != nullptr) {
        *outHex = hex(digest);
    }
    return true;
}

}  // namespace cpic
