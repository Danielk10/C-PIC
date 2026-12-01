/*
 * SHA-256 mínimo para el motor de sincronización remota.
 *
 * Se usa para calcular huellas de archivos sin depender de OpenSSL, que no
 * siempre está disponible en el NDK. La implementación sigue FIPS 180-4.
 */
#ifndef C_PIC_AGENT_SHA256_H
#define C_PIC_AGENT_SHA256_H

#include <cstddef>
#include <cstdint>
#include <string>

namespace cpic {

class Sha256 {
public:
    Sha256();

    void update(const void* data, size_t length);
    void finish(uint8_t out[32]);

    static std::string hex(const uint8_t digest[32]);
    static std::string hashString(const std::string& text);
    static bool hashFile(const std::string& path, std::string* outHex);

private:
    void transform(const uint8_t block[64]);

    uint32_t state_[8];
    uint64_t bitLength_;
    uint8_t buffer_[64];
    size_t bufferLength_;
};

}  // namespace cpic

#endif  // C_PIC_AGENT_SHA256_H
