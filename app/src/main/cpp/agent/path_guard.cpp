#include "path_guard.h"

#include <cctype>

namespace cpic {
namespace {

constexpr size_t kMaxPathLength = 4096;

bool isControlCharacter(char value) {
    unsigned char byte = static_cast<unsigned char>(value);
    return byte < 0x20 || byte == 0x7f;
}

}  // namespace

bool isSafeRelativePath(const std::string& path) {
    if (path.empty() || path.size() > kMaxPathLength) {
        return false;
    }
    if (path.front() == '/' || path.front() == '\\') {
        return false;
    }
    // "C:" o "C:\" no son rutas válidas del espacio privado.
    if (path.size() >= 2 && std::isalpha(static_cast<unsigned char>(path[0])) && path[1] == ':') {
        return false;
    }

    for (char value : path) {
        if (value == '\\' || value == '\0' || isControlCharacter(value)) {
            return false;
        }
    }

    size_t start = 0;
    while (start <= path.size()) {
        size_t slash = path.find('/', start);
        std::string segment = slash == std::string::npos
                                      ? path.substr(start)
                                      : path.substr(start, slash - start);
        if (segment.empty() || segment == "." || segment == "..") {
            return false;
        }
        if (slash == std::string::npos) {
            break;
        }
        start = slash + 1;
    }

    return true;
}

std::string sanitizeRelativePath(const std::string& path) {
    std::string cleaned;
    cleaned.reserve(path.size());

    size_t index = 0;
    while (index < path.size()) {
        while (index < path.size() && (path[index] == '/' || path[index] == '\\')) {
            ++index;
        }
        if (index >= path.size()) {
            break;
        }

        size_t slash = path.find_first_of("/\\", index);
        std::string segment =
                slash == std::string::npos ? path.substr(index) : path.substr(index, slash - index);
        index = slash == std::string::npos ? path.size() : slash;

        if (segment == ".." || segment == ".") {
            continue;
        }
        for (char& character : segment) {
            if (character == '\0' || isControlCharacter(character)) {
                character = '_';
            }
        }
        if (!cleaned.empty()) {
            cleaned.push_back('/');
        }
        cleaned += segment;
    }

    return cleaned;
}

}  // namespace cpic
