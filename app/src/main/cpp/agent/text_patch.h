/*
 * Cálculo de hunks (bloques de líneas cambiadas) con LCS.
 *
 * La app usa estos hunks para aplicar el contenido que escribió el agente
 * sobre el EditText sin reemplazar todo el texto: así no se pierde el cursor,
 * el scroll ni el estado del IME. Cada hunk se expresa en índices de línea y
 * se aplica en orden inverso en Java.
 */
#ifndef C_PIC_AGENT_TEXT_PATCH_H
#define C_PIC_AGENT_TEXT_PATCH_H

#include <string>
#include <vector>

namespace cpic {

struct LineHunk {
    int oldStart;
    int oldCount;
    int newStart;
    int newCount;
};

std::vector<std::string> splitLines(const std::string& text);
std::vector<LineHunk> computeLineHunks(const std::string& oldText, const std::string& newText);

// Devuelve los hunks aplanados como [oldStart, oldCount, newStart, newCount].
std::vector<int> flattenHunks(const std::vector<LineHunk>& hunks);

// Recorta el prefijo y el sufijo comunes y devuelve el rango que cambió.
bool commonChangeRange(const std::string& oldText,
                       const std::string& newText,
                       size_t* oldStart,
                       size_t* oldEnd,
                       size_t* newStart,
                       size_t* newEnd);

}  // namespace cpic

#endif  // C_PIC_AGENT_TEXT_PATCH_H
