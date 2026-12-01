#include "manifest.h"

#include <dirent.h>
#include <sys/stat.h>

#include <algorithm>
#include <cstdio>
#include <cstring>
#include <map>

#include "sha256.h"

namespace cpic {
namespace {

bool globMatch(const char* pattern, const char* text) {
    // Coincidencia con '*' y '?' sin dependencias externas.
    const char* star = nullptr;
    const char* starText = nullptr;
    while (*text != '\0') {
        if (*pattern == '?' || *pattern == *text) {
            ++pattern;
            ++text;
        } else if (*pattern == '*') {
            star = pattern++;
            starText = text;
        } else if (star != nullptr) {
            pattern = star + 1;
            text = ++starText;
        } else {
            return false;
        }
    }
    while (*pattern == '*') {
        ++pattern;
    }
    return *pattern == '\0';
}

bool isPatternDirectory(const std::string& pattern) {
    return !pattern.empty() && pattern.back() == '/';
}

std::string stripTrailingSlash(const std::string& value) {
    if (!value.empty() && value.back() == '/') {
        return value.substr(0, value.size() - 1);
    }
    return value;
}

bool joinPath(const std::string& base, const std::string& name, std::string* out) {
    if (base.empty() || name.empty()) {
        return false;
    }
    if (base.back() == '/') {
        *out = base + name;
    } else {
        *out = base + "/" + name;
    }
    return true;
}

}  // namespace

std::string formatManifestEntry(const ManifestEntry& entry) {
    std::string line = entry.path;
    line.push_back('|');
    line += std::to_string(entry.size);
    line.push_back('|');
    line += std::to_string(entry.mtimeSeconds);
    line.push_back('|');
    line += entry.sha256;
    return line;
}

bool parseManifestEntry(const std::string& line, ManifestEntry* out) {
    if (out == nullptr) {
        return false;
    }
    // La ruta puede contener '|' en casos raros, por eso se separa por la
    // derecha: los tres últimos campos siempre son numéricos o hash.
    size_t hashSep = line.rfind('|');
    if (hashSep == std::string::npos) {
        return false;
    }
    size_t mtimeSep = line.rfind('|', hashSep - 1);
    if (mtimeSep == std::string::npos) {
        return false;
    }
    size_t sizeSep = line.rfind('|', mtimeSep - 1);
    if (sizeSep == std::string::npos || sizeSep == 0) {
        return false;
    }

    out->path = line.substr(0, sizeSep);
    out->size = std::atoll(line.substr(sizeSep + 1, mtimeSep - sizeSep - 1).c_str());
    out->mtimeSeconds = std::atoll(line.substr(mtimeSep + 1, hashSep - mtimeSep - 1).c_str());
    out->sha256 = line.substr(hashSep + 1);
    return !out->path.empty();
}

bool matchesExclude(const std::string& relativePath,
                    const std::string& baseName,
                    bool isDirectory,
                    const std::vector<std::string>& patterns) {
    for (const std::string& raw : patterns) {
        if (raw.empty() || raw == "#") {
            continue;
        }
        std::string pattern = stripTrailingSlash(raw);
        bool directoryOnly = isPatternDirectory(raw);

        if (directoryOnly && !isDirectory) {
            continue;
        }

        if (pattern.find('/') == std::string::npos) {
            if (globMatch(pattern.c_str(), baseName.c_str())) {
                return true;
            }
            // ".git" también debe excluir subrutas cuando el patrón no lleva
            // barra; el recorrido ya poda el directorio, esto cubre archivos.
            if (directoryOnly && relativePath.find(pattern + "/") != std::string::npos) {
                return true;
            }
            continue;
        }

        if (globMatch(pattern.c_str(), relativePath.c_str())) {
            return true;
        }
    }
    return false;
}

std::vector<ManifestEntry> buildManifest(const std::string& rootPath,
                                         const std::vector<std::string>& excludePatterns) {
    std::vector<ManifestEntry> entries;
    if (rootPath.empty()) {
        return entries;
    }

    struct Frame {
        std::string absolute;
        std::string relative;
    };

    std::vector<Frame> pending;
    pending.push_back({rootPath, ""});

    while (!pending.empty()) {
        Frame frame = pending.back();
        pending.pop_back();

        DIR* directory = opendir(frame.absolute.c_str());
        if (directory == nullptr) {
            continue;
        }

        struct dirent* item = nullptr;
        while ((item = readdir(directory)) != nullptr) {
            const char* name = item->d_name;
            if (std::strcmp(name, ".") == 0 || std::strcmp(name, "..") == 0) {
                continue;
            }

            std::string absolute;
            if (!joinPath(frame.absolute, name, &absolute)) {
                continue;
            }
            std::string relative = frame.relative.empty() ? std::string(name)
                                                          : frame.relative + "/" + name;

            struct stat info;
            if (lstat(absolute.c_str(), &info) != 0) {
                continue;
            }
            // Los symlinks se ignoran: pueden apuntar fuera del proyecto y
            // descargar contenido arbitrario del host.
            if (S_ISLNK(info.st_mode)) {
                continue;
            }

            bool isDirectory = S_ISDIR(info.st_mode);
            if (matchesExclude(relative, name, isDirectory, excludePatterns)) {
                continue;
            }

            if (isDirectory) {
                pending.push_back({absolute, relative});
                continue;
            }
            if (!S_ISREG(info.st_mode)) {
                continue;
            }

            ManifestEntry entry;
            entry.path = relative;
            entry.size = static_cast<long long>(info.st_size);
            entry.mtimeSeconds = static_cast<long long>(info.st_mtime);
            if (!Sha256::hashFile(absolute, &entry.sha256)) {
                continue;
            }
            entries.push_back(entry);
        }
        closedir(directory);
    }

    std::sort(entries.begin(), entries.end(),
              [](const ManifestEntry& left, const ManifestEntry& right) {
                  return left.path < right.path;
              });
    return entries;
}

std::vector<std::string> diffManifest(const std::vector<std::string>& before,
                                      const std::vector<std::string>& after) {
    struct Signature {
        std::string sha256;
        long long size;
    };

    std::map<std::string, Signature> previous;
    for (const std::string& line : before) {
        ManifestEntry entry;
        if (parseManifestEntry(line, &entry)) {
            previous[entry.path] = {entry.sha256, entry.size};
        }
    }

    std::vector<std::string> changes;
    std::map<std::string, bool> seen;

    for (const std::string& line : after) {
        ManifestEntry entry;
        if (!parseManifestEntry(line, &entry)) {
            continue;
        }
        seen[entry.path] = true;
        auto found = previous.find(entry.path);
        if (found == previous.end()) {
            changes.push_back("A|" + entry.path);
            continue;
        }
        // mtime cambia con solo tocar el archivo; se compara el hash para no
        // descargar ruido cuando el agente guarda sin modificar contenido.
        if (entry.sha256 != found->second.sha256 || entry.size != found->second.size) {
            changes.push_back("M|" + entry.path);
        }
    }

    for (const auto& item : previous) {
        if (seen.find(item.first) == seen.end()) {
            changes.push_back("D|" + item.first);
        }
    }

    std::sort(changes.begin(), changes.end());
    return changes;
}

}  // namespace cpic
