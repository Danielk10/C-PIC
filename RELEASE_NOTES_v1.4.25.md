# C PIC Compiler v1.4.25 (versionCode 45) — Proyectos por arquitectura + Git directo

Fecha / Date: 4 de diciembre de 2026 / December 4, 2026

## Español

### Resumen
Los proyectos dejan de ser nombres genéricos que aumentaban al reabrir la app.
Cada arquitectura guarda su propia lista de proyectos en carpetas separadas.
En PIC, los proyectos de C y de ensamblador son completamente independientes:
cada lenguaje tiene su lista, su plantilla y su proyecto activo. La plantilla
sigue siendo un proyecto más y ahora se crean proyectos con nombre propio desde
el botón **Gestión de proyectos**, sin cambiar el diseño general de la pantalla.

La ventana Git/GitHub elimina **Iniciar Git**. **Nuevo repositorio** crea el
repositorio, clona el espejo local, sube el proyecto activo y hace el primer
commit y push automáticamente. Esta ventana es una función Pro: se abre con el
pase de 15 minutos o con la compra de por vida.

Al conectar ACP/SSH, la app crea en el proyecto remoto el archivo de
instrucciones del agente CLI (`AGENTS.md`, `CLAUDE.md` o `GEMINI.md`, según el
agente) con el contexto del proyecto activo, el modo C/ASM, la arquitectura y
la explicación de que la compilación y el log se gestionan desde C PIC Compiler.

### Cambios
- **Proyectos persistentes por arquitectura**: cada familia SDCC tiene su
  carpeta `workspace/<arquitectura>/`. Los proyectos se listan, se abren, se
  crean y se eliminan desde el nuevo botón **Gestión de proyectos**, junto al
  nombre del proyecto.
- **Proyecto base editable**: la plantilla de cada arquitectura se comporta
  como un proyecto normal: se puede abrir, renombrar y borrar. Conserva el
  nombre técnico histórico en minúsculas, sin numeración: `asm_project` para
  ensamblador y `c_project` para C. Los proyectos nuevos copian su código de
  ejemplo, sus includes y su archivo principal con el nombre del proyecto nuevo;
  si la base se borra, se usa el código de ejemplo de la arquitectura.
- **Nombres estables**: el nombre visible se guarda en los metadatos del
  proyecto; la carpeta conserva un identificador fijo. Al renombrar un proyecto
  no se mueve la carpeta ni se pierde el repositorio Git asociado.
- **Sin contadores al reabrir**: se eliminaron los contadores
  `asm_project1`, `c_project1`, etc. La app recupera el último proyecto activo
  de cada arquitectura.
- **C y ASM independientes en PIC**: al cambiar entre C y ASM se cambia la
  lista completa de proyectos, la plantilla y el proyecto activo. Los proyectos
  de C solo guardan fuentes C y los de ASM solo guardan fuentes ASM; el espejo
  Git usa el espacio de trabajo completo para que dos proyectos con el mismo
  nombre no colisionen.
- **Migración automática**: los proyectos antiguos de `filesDir/projects` se
  copian una sola vez a la nueva estructura. Los `asm_project*` van al espacio
  ASM de PIC y el resto al espacio C.
- **Nuevo repositorio sube el proyecto**: al crear un repositorio se escribe el
  `.gitignore` local de C/ASM, se preparan las fuentes del proyecto activo, se
  crea el commit inicial y se hace push. Ya no se crea un repositorio vacío con
  solo README.
- **Git/GitHub es Pro**: la ventana se desbloquea con el pase de 15 minutos o
  con la compra de por vida, igual que el agente ACP/SSH.
- **Instrucciones para el agente**: al conectar ACP/SSH se crea o actualiza
  `AGENTS.md` (Codex, OpenCode, Antigravity), `CLAUDE.md` (Claude Code) o
  `GEMINI.md` (Gemini CLI) con el nombre del proyecto, el lenguaje C/ASM, la
  arquitectura, los archivos y las reglas de compilación y log. Las notas del
  usuario fuera del bloque gestionado se conservan.
- **Iniciar Git eliminado**: era redundante. La creación del repositorio ya
  deja el espejo clonado y listo; **Clonar** sigue disponible para repositorios
  existentes.
- **Espejo Git estable**: el directorio local de Git usa la arquitectura, el
  espacio de trabajo C/ASM y el identificador del proyecto, no el nombre
  visible, para que renombrar no cree un repositorio nuevo y dos espacios no
  compartan espejo.
- **README y licencia opcionales**: si se marca README, GitHub crea el contenido
  inicial y el proyecto se sube encima con un commit propio. Si no se marca, el
  primer commit ya contiene el proyecto.
- `versionCode`: 45. `versionName`: 1.4.25.

### Limitaciones conocidas
- Git opera sobre el espejo local de la app; un `push` no actualiza el `.git`
  del host donde corre el agente. El host debe hacer `git pull`.
- Android 15+ limita los servicios `dataSync` a 6 horas por 24 horas.
- OpenCode y Antigravity requieren autenticarse una vez en el host
  (`opencode auth login` / `agy acp --login`).

### Documentación
- [`docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md`](docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md)

---

## English

### Overview
Projects are no longer generic names that increased every time the app was
reopened. Each architecture keeps its own project list in separate folders.
In PIC, C and assembly projects are fully independent: each language has its own
list, template, and active project. The template remains a normal project, and
named projects are now created from the **Project management** button without
redesigning the main screen.

The Git/GitHub window removes **Init Git**. **New repository** creates the
repository, clones the local mirror, uploads the active project, and performs
the first commit and push automatically. This window is a Pro feature: it opens
with the 15-minute pass or the lifetime purchase.

When ACP/SSH connects, the app creates the CLI agent instruction file in the
remote project (`AGENTS.md`, `CLAUDE.md`, or `GEMINI.md`, depending on the
agent) with the active project context, C/ASM mode, architecture, and the note
that compilation and logs are handled from C PIC Compiler.

### Changes
- **Persistent projects per architecture**: every SDCC family has its own
  `workspace/<architecture>/` folder. Projects can be listed, opened, created,
  and deleted from the new **Project management** button next to the project
  name.
- **Editable base project**: each architecture template now behaves like a
  normal project: it can be opened, renamed, and deleted. It keeps the historic
  technical name in lowercase, without numbering: `asm_project` for assembly and
  `c_project` for C. New projects copy its sample code, includes, and main file
  with the new project name; if the base project is deleted, the architecture
  sample code is used.
- **Stable names**: the display name lives in project metadata while the folder
  keeps a fixed identifier. Renaming a project does not move the folder or lose
  its Git repository.
- **No reopening counters**: the old `asm_project1`, `c_project1`, etc. counters
  were removed. The app restores the last active project for each architecture.
- **Independent C and ASM in PIC**: switching between C and ASM switches the
  whole project list, template, and active project. C projects only keep C
  sources and ASM projects only keep ASM sources; the Git mirror uses the full
  workspace so two projects with the same name never collide.
- **Automatic migration**: old projects under `filesDir/projects` are copied
  once into the new structure. `asm_project*` projects go to the PIC ASM
  workspace and the rest to the C workspace.
- **New repository uploads the project**: creating a repository writes the
  local C/ASM `.gitignore`, stages the active project's sources, creates the
  initial commit, and pushes. It no longer creates an empty README-only
  repository.
- **Git/GitHub is Pro**: the window is unlocked with the 15-minute pass or the
  lifetime purchase, just like the ACP/SSH agent.
- **Agent instructions**: when ACP/SSH connects, the app creates or updates
  `AGENTS.md` (Codex, OpenCode, Antigravity), `CLAUDE.md` (Claude Code), or
  `GEMINI.md` (Gemini CLI) with the project name, C/ASM language, architecture,
  files, and the compilation/log rules. User notes outside the managed block are
  preserved.
- **Init Git removed**: it was redundant. Repository creation already leaves the
  mirror cloned and ready; **Clone** remains available for existing
  repositories.
- **Stable Git mirror**: the local Git directory uses the architecture, the C/ASM
  workspace, and the project identifier, not the display name, so renaming does
  not create a new repository and two workspaces never share a mirror.
- **Optional README and license**: if README is checked, GitHub creates the
  initial content and the project is uploaded on top with its own commit. If
  unchecked, the first commit already contains the project.
- `versionCode`: 45. `versionName`: 1.4.25.

### Known limitations
- Git works on the app's local mirror; a `push` does not update the `.git`
  repository on the host running the agent. The host must run `git pull`.
- Android 15+ limits `dataSync` services to 6 hours per 24 hours.
- OpenCode and Antigravity require signing in once on the host
  (`opencode auth login` / `agy acp --login`).

### Documentation
- [`docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md`](docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md)
