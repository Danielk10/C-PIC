package com.diamon.ptc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Pruebas del almacén de proyectos por arquitectura. */
public class ProjectStoreTest {

    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    private ProjectStore store() throws Exception {
        return new ProjectStore(new File(temp.getRoot(), "workspace"));
    }

    @Test
    public void templateSeCreaUnaSolaVezYConservaSusFuentes() throws Exception {
        ProjectStore store = store();
        ProjectStore.Project template = store.getOrCreateTemplate(
                "pic14", "Plantilla", 0,
                "void main(void) {}", "; asm");

        assertNotNull(template);
        assertTrue(template.template);
        assertEquals(ProjectStore.TEMPLATE_ID, template.id);

        ProjectStore.Snapshot first = store.load(template);
        assertEquals("void main(void) {}", first.cFiles.get("Plantilla.c"));
        assertEquals("; asm", first.asmFiles.get("Plantilla.asm"));

        first.cFiles.put("board.h", "#define LED 1");
        assertTrue(store.save(template, first));

        ProjectStore.Project again = store.getOrCreateTemplate(
                "pic14", "Plantilla", 0, "otro", "; otro");
        ProjectStore.Snapshot second = store.load(again);
        assertEquals("void main(void) {}", second.cFiles.get("Plantilla.c"));
        assertEquals("#define LED 1", second.cFiles.get("board.h"));
    }

    @Test
    public void crearProyectoGuardaFuentesYNombreVisible() throws Exception {
        ProjectStore store = store();
        ProjectStore.Snapshot seed = new ProjectStore.Snapshot();
        seed.cFiles.put("template.c", "int main(void) { return 0; }");
        seed.cFiles.put("pic.h", "#define P1 1");
        seed.asmFiles.put("template.asm", "; asm");
        seed.activeC = "template.c";
        seed.activeAsm = "template.asm";
        seed.mode = ProjectStore.MODE_C;

        ProjectStore.Project project = store.create("pic14", "blink", seed);
        assertNotNull(project);
        assertEquals("blink", project.id);
        assertEquals("blink", project.name);
        assertFalse(project.template);

        ProjectStore.Snapshot loaded = store.load(project);
        assertEquals("int main(void) { return 0; }", loaded.cFiles.get("template.c"));
        assertEquals("#define P1 1", loaded.cFiles.get("pic.h"));
        assertEquals("; asm", loaded.asmFiles.get("template.asm"));
        assertEquals(ProjectStore.MODE_C, loaded.mode);
    }

    @Test
    public void renombrarSoloCambiaMetadatosYNoLaCarpeta() throws Exception {
        ProjectStore store = store();
        ProjectStore.Snapshot seed = new ProjectStore.Snapshot();
        seed.cFiles.put("blink.c", "int main(void) { return 0; }");
        seed.activeC = "blink.c";
        ProjectStore.Project project = store.create("pic14", "blink", seed);
        assertNotNull(project);
        File originalDir = project.dir;

        project.name = "semaforo";
        assertTrue(store.save(project, store.load(project)));

        ProjectStore.Project reloaded = store.get("pic14", "blink");
        assertNotNull(reloaded);
        assertEquals("semaforo", reloaded.name);
        assertEquals(originalDir.getAbsolutePath(), reloaded.dir.getAbsolutePath());
        assertNull(store.get("pic14", "semaforo"));
    }

    @Test
    public void plantillaSeComportaComoProyectoNormal() throws Exception {
        ProjectStore store = store();
        ProjectStore.Project template = store.getOrCreateTemplate(
                "pic14", "Plantilla", 0, "void main(void) {}", "");
        template.name = "base";
        assertTrue(store.save(template, store.load(template)));
        ProjectStore.Project renamed = store.get("pic14", ProjectStore.TEMPLATE_ID);
        assertNotNull(renamed);
        assertEquals("base", renamed.name);

        // Al recuperar la plantilla no se pisa el nombre personalizado.
        ProjectStore.Project again = store.getOrCreateTemplate(
                "pic14", "Plantilla", 0, "otro", "");
        assertEquals("base", again.name);

        // Como cualquier proyecto, la plantilla también se puede borrar.
        assertTrue(store.delete(again));
        assertFalse(again.dir.exists());

        // Si se borra, se puede volver a crear una base con código de ejemplo.
        ProjectStore.Project recreated = store.getOrCreateTemplate(
                "pic14", "Plantilla", 0, "void main(void) {}", "");
        assertNotNull(recreated);
        assertTrue(recreated.dir.isDirectory());

        ProjectStore.Snapshot seed = new ProjectStore.Snapshot();
        seed.cFiles.put("demo.c", "");
        seed.activeC = "demo.c";
        ProjectStore.Project project = store.create("pic14", "demo", seed);
        assertNotNull(project);
        assertTrue(store.delete(project));
        assertFalse(project.dir.exists());
    }

    @Test
    public void cadaArquitecturaTieneSuPropiaLista() throws Exception {
        ProjectStore store = store();
        ProjectStore.Snapshot seed = new ProjectStore.Snapshot();
        seed.cFiles.put("main.c", "int main(void){return 0;}");
        seed.activeC = "main.c";

        assertNotNull(store.create("pic14", "pic_project", seed));
        assertNotNull(store.create("mcs51", "mcs_project", seed));

        List<ProjectStore.Project> pic = store.list("pic14");
        List<ProjectStore.Project> mcs = store.list("mcs51");
        assertEquals(1, pic.size());
        assertEquals("pic_project", pic.get(0).id);
        assertEquals(1, mcs.size());
        assertEquals("mcs_project", mcs.get(0).id);
    }

    @Test
    public void picSeparaProyectosYPlantillasDeCYAsm() throws Exception {
        ProjectStore store = store();

        ProjectStore.Snapshot cSeed = new ProjectStore.Snapshot();
        cSeed.cFiles.put("motor.c", "void main(void) {}");
        cSeed.activeC = "motor.c";
        cSeed.mode = ProjectStore.MODE_C;

        ProjectStore.Snapshot asmSeed = new ProjectStore.Snapshot();
        asmSeed.asmFiles.put("motor.asm", "; asm");
        asmSeed.activeAsm = "motor.asm";
        asmSeed.mode = ProjectStore.MODE_ASM;

        // El mismo nombre puede existir en C y en ASM sin colisionar.
        assertNotNull(store.create("pic14_c", "motor", cSeed));
        assertNotNull(store.create("pic14_asm", "motor", asmSeed));

        ProjectStore.Project cTemplate = store.getOrCreateTemplate(
                "pic14_c", "Base C", 0, "void main(void) {}", "");
        ProjectStore.Project asmTemplate = store.getOrCreateTemplate(
                "pic14_asm", "Base ASM", 0, "", "; asm");

        assertEquals("Base C", cTemplate.name);
        assertEquals("Base ASM", asmTemplate.name);

        ProjectStore.Snapshot cFiles = store.load(cTemplate);
        ProjectStore.Snapshot asmFiles = store.load(asmTemplate);
        assertFalse(cFiles.cFiles.isEmpty());
        assertTrue(cFiles.asmFiles.isEmpty());
        assertFalse(asmFiles.asmFiles.isEmpty());
        assertTrue(asmFiles.cFiles.isEmpty());

        assertEquals(2, store.list("pic14_c").size());
        assertEquals(2, store.list("pic14_asm").size());

        // Borrar la base de un lenguaje no afecta al otro.
        assertTrue(store.delete(cTemplate));
        assertFalse(cTemplate.dir.exists());
        assertEquals("Base ASM", store.getOrCreateTemplate(
                "pic14_asm", "Base ASM", 0, "", "; asm").name);
    }

    @Test
    public void migraProyectosAntiguosUnaSolaVez() throws Exception {
        File legacy = temp.newFolder("projects");
        File asmProject = new File(legacy, "asm_project1");
        assertTrue(asmProject.mkdirs());
        write(new File(asmProject, "asm_project1.asm"), "; old asm");
        File cProject = new File(legacy, "motor");
        assertTrue(cProject.mkdirs());
        write(new File(cProject, "motor.c"), "void main(void) {}");
        write(new File(cProject, "motor.h"), "#define M 1");

        ProjectStore store = new ProjectStore(new File(temp.getRoot(), "workspace"), legacy);
        assertEquals(2, store.migrateLegacy("pic14_c", "pic14_asm"));
        assertEquals(0, store.migrateLegacy("pic14_c", "pic14_asm"));

        ProjectStore.Project motor = store.get("pic14_c", "motor");
        assertNotNull(motor);
        ProjectStore.Snapshot motorFiles = store.load(motor);
        assertEquals("void main(void) {}", motorFiles.cFiles.get("motor.c"));
        assertEquals("#define M 1", motorFiles.cFiles.get("motor.h"));
        assertEquals("motor.c", motorFiles.activeC);

        ProjectStore.Project asm = store.get("pic14_asm", "asm_project1");
        assertNotNull(asm);
        assertEquals("; old asm", store.load(asm).asmFiles.get("asm_project1.asm"));
    }

    @Test
    public void noPermiteProyectosDuplicadosAunqueCambieMayusculas() throws Exception {
        ProjectStore store = store();
        ProjectStore.Snapshot seed = new ProjectStore.Snapshot();
        seed.cFiles.put("main.c", "");
        seed.activeC = "main.c";

        assertNotNull(store.create("pic14", "blink", seed));
        assertNull(store.create("pic14", "Blink", seed));
        assertNull(store.create("pic14", "BLINK", seed));
        assertEquals(1, store.list("pic14").size());
    }

    @Test
    public void sanitizaIdentificadoresDeCarpeta() {
        assertEquals("mi_proyecto", ProjectStore.sanitizeId("mi proyecto"));
        assertEquals("a_b", ProjectStore.sanitizeId("a/b"));
        assertEquals("", ProjectStore.sanitizeId("   "));
        assertEquals("", ProjectStore.sanitizeId(null));
        assertEquals("", ProjectStore.sanitizeId("!!!"));
        assertEquals("", ProjectStore.sanitizeId("___"));
    }

    private static void write(File file, String content) throws Exception {
        try (FileOutputStream output = new FileOutputStream(file)) {
            output.write(content.getBytes(StandardCharsets.UTF_8));
        }
    }
}
