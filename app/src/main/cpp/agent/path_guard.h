/*
 * Guardas de rutas para el espejo local del proyecto remoto.
 *
 * Todo nombre que llega por SFTP/ACP pasa por aquí antes de tocar el disco:
 * un agente comprometido o un servidor malicioso podría enviar "../../.." y
 * escribir fuera del espacio privado de la app.
 */
#ifndef C_PIC_AGENT_PATH_GUARD_H
#define C_PIC_AGENT_PATH_GUARD_H

#include <string>

namespace cpic {

bool isSafeRelativePath(const std::string& path);
std::string sanitizeRelativePath(const std::string& path);

}  // namespace cpic

#endif  // C_PIC_AGENT_PATH_GUARD_H
