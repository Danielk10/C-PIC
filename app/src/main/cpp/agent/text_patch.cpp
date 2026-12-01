#include "text_patch.h"

#include <algorithm>
#include <cstdint>

namespace cpic {
namespace {

constexpr size_t kMaxLcsCells = 4u * 1000u * 1000u;

void trimCommonSuffix(const std::vector<std::string>& a,
                      const std::vector<std::string>& b,
                      size_t* aEnd,
                      size_t* bEnd) {
    while (*aEnd > 0 && *bEnd > 0 && a[*aEnd - 1] == b[*bEnd - 1]) {
        --(*aEnd);
        --(*bEnd);
    }
}

void trimCommonPrefix(const std::vector<std::string>& a,
                      const std::vector<std::string>& b,
                      size_t* aStart,
                      size_t* bStart) {
    while (*aStart < a.size() && *bStart < b.size() && a[*aStart] == b[*bStart]) {
        ++(*aStart);
        ++(*bStart);
    }
}

}  // namespace

std::vector<std::string> splitLines(const std::string& text) {
    std::vector<std::string> lines;
    size_t start = 0;
    while (start <= text.size()) {
        size_t newline = text.find('\n', start);
        if (newline == std::string::npos) {
            lines.push_back(text.substr(start));
            break;
        }
        // Se conserva el '\n' para poder reconstruir el archivo sin ambigüedad.
        lines.push_back(text.substr(start, newline - start + 1));
        start = newline + 1;
    }
    if (!lines.empty() && lines.back().empty()) {
        lines.pop_back();
    }
    return lines;
}

std::vector<LineHunk> computeLineHunks(const std::string& oldText, const std::string& newText) {
    std::vector<std::string> a = splitLines(oldText);
    std::vector<std::string> b = splitLines(newText);

    size_t aStart = 0;
    size_t bStart = 0;
    trimCommonPrefix(a, b, &aStart, &bStart);

    size_t aEnd = a.size();
    size_t bEnd = b.size();
    trimCommonSuffix(a, b, &aEnd, &bEnd);

    std::vector<LineHunk> hunks;
    if (aStart >= aEnd && bStart >= bEnd) {
        return hunks;
    }

    if (aStart == bStart && aEnd == bEnd) {
        for (size_t i = aStart; i < aEnd; ++i) {
            if (a[i] != b[i]) {
                hunks.push_back({static_cast<int>(i), 1, static_cast<int>(i), 1});
            }
        }
        return hunks;
    }

    size_t n = aEnd - aStart;
    size_t m = bEnd - bStart;
    if (n * m > kMaxLcsCells) {
        hunks.push_back({static_cast<int>(aStart), static_cast<int>(n), static_cast<int>(bStart),
                         static_cast<int>(m)});
        return hunks;
    }

    // LCS clásico con una sola matriz uint32_t. Para archivos de cientos de
    // líneas ocupa pocos cientos de KB y evita el coste de un algoritmo
    // recursivo en cada refresco del editor.
    const size_t width = m + 1;
    std::vector<uint32_t> table((n + 1) * width, 0);
    for (size_t i = n; i-- > 0;) {
        for (size_t j = m; j-- > 0;) {
            if (a[aStart + i] == b[bStart + j]) {
                table[i * width + j] = table[(i + 1) * width + (j + 1)] + 1;
            } else {
                table[i * width + j] = std::max(table[(i + 1) * width + j], table[i * width + (j + 1)]);
            }
        }
    }

    size_t i = 0;
    size_t j = 0;
    int matchBlockStartA = -1;
    int matchBlockStartB = -1;

    auto flushPending = [&](int nextMatchA, int nextMatchB) {
        if (matchBlockStartA < 0) {
            return;
        }
        int oldCount = static_cast<int>(nextMatchA) - matchBlockStartA;
        int newCount = static_cast<int>(nextMatchB) - matchBlockStartB;
        if (oldCount != newCount || oldCount > 0) {
            hunks.push_back({static_cast<int>(aStart) + matchBlockStartA, oldCount,
                             static_cast<int>(bStart) + matchBlockStartB, newCount});
        }
        matchBlockStartA = -1;
        matchBlockStartB = -1;
    };

    while (i < n && j < m) {
        if (a[aStart + i] == b[bStart + j]) {
            flushPending(static_cast<int>(i), static_cast<int>(j));
            ++i;
            ++j;
        } else if (table[(i + 1) * width + j] >= table[i * width + (j + 1)]) {
            if (matchBlockStartA < 0) {
                matchBlockStartA = static_cast<int>(i);
                matchBlockStartB = static_cast<int>(j);
            }
            ++i;
        } else {
            if (matchBlockStartA < 0) {
                matchBlockStartA = static_cast<int>(i);
                matchBlockStartB = static_cast<int>(j);
            }
            ++j;
        }
    }

    if (i < n || j < m) {
        if (matchBlockStartA < 0) {
            matchBlockStartA = static_cast<int>(i);
            matchBlockStartB = static_cast<int>(j);
        }
        i = n;
        j = m;
    }
    flushPending(static_cast<int>(i), static_cast<int>(j));

    return hunks;
}

std::vector<int> flattenHunks(const std::vector<LineHunk>& hunks) {
    std::vector<int> flat;
    flat.reserve(hunks.size() * 4);
    for (const LineHunk& hunk : hunks) {
        flat.push_back(hunk.oldStart);
        flat.push_back(hunk.oldCount);
        flat.push_back(hunk.newStart);
        flat.push_back(hunk.newCount);
    }
    return flat;
}

bool commonChangeRange(const std::string& oldText,
                       const std::string& newText,
                       size_t* oldStart,
                       size_t* oldEnd,
                       size_t* newStart,
                       size_t* newEnd) {
    size_t maxPrefix = std::min(oldText.size(), newText.size());
    size_t prefix = 0;
    while (prefix < maxPrefix && oldText[prefix] == newText[prefix]) {
        ++prefix;
    }

    size_t suffix = 0;
    while (suffix < maxPrefix - prefix &&
           oldText[oldText.size() - 1 - suffix] == newText[newText.size() - 1 - suffix]) {
        ++suffix;
    }

    if (oldText.size() == newText.size() && prefix == oldText.size()) {
        return false;
    }

    if (oldStart != nullptr) {
        *oldStart = prefix;
    }
    if (oldEnd != nullptr) {
        *oldEnd = oldText.size() - suffix;
    }
    if (newStart != nullptr) {
        *newStart = prefix;
    }
    if (newEnd != nullptr) {
        *newEnd = newText.size() - suffix;
    }
    return true;
}

}  // namespace cpic
