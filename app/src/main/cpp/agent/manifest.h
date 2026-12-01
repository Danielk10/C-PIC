/*
 * Manifiesto de archivos del proyecto remoto.
 *
 * Formato de una entrada:
 *   ruta/relativa|bytes|mtime_segundos|sha256
 *
 * Se calcula en C++ porque un proyecto PIC típico tiene decenas de archivos y
 * el sondeo de sincronización corre cada pocos segundos; hashear en Java con
 * MessageDigest multiplica las asignaciones y el GC en el hilo del servicio.
 */
#ifndef C_PIC_AGENT_MANIFEST_H
#define C_PIC_AGENT_MANIFEST_H

#include <string>
#include <vector>

namespace cpic {

struct ManifestEntry {
    std::string path;
    long long size = 0;
    long long mtimeSeconds = 0;
    std::string sha256;
};

std::string formatManifestEntry(const ManifestEntry& entry);
bool parseManifestEntry(const std::string& line, ManifestEntry* out);

bool matchesExclude(const std::string& relativePath,
                    const std::string& baseName,
                    bool isDirectory,
                    const std::vector<std::string>& patterns);

std::vector<ManifestEntry> buildManifest(const std::string& rootPath,
                                         const std::vector<std::string>& excludePatterns);

std::vector<std::string> diffManifest(const std::vector<std::string>& before,
                                      const std::vector<std::string>& after);

}  // namespace cpic

#endif  // C_PIC_AGENT_MANIFEST_H
