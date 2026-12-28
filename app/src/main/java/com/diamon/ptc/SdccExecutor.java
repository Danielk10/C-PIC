package com.diamon.ptc;

import android.content.Context;
import android.os.Build;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Ejecutor para el compilador SDCC.
 */
public class SdccExecutor {
    private static final String TAG = "SdccExecutor";
    private static final int MAX_PICSIM_CAPTURE = 16 * 1024;

    private final File workDir;
    private final File nativeLibDir;
    private final File sdccShareDir;
    private final File gpUtilsShareDir;

    public SdccExecutor(Context context) {
        this.workDir = context.getFilesDir();
        this.nativeLibDir = new File(context.getApplicationInfo().nativeLibraryDir);
        this.sdccShareDir = new File(workDir, "usr/share/sdcc");
        this.gpUtilsShareDir = new File(workDir, "usr/share/gputils");
    }

    public interface ProcessListener {
        void onProcessOutput(String chunk);
    }

    public int executeSdccStreaming(File workingDir, List<String> visibleArgs, List<String> extraArgs, ProcessListener listener) {
        File binaryFile = new File(nativeLibDir, "libsdcc.so");
        if (!binaryFile.exists()) {
            binaryFile = new File(workDir, "usr/bin/sdcc");
        }
        if (!binaryFile.exists()) {
            String err = "Error: No se encontro el binario " + binaryFile.getAbsolutePath() + "\n";
            Log.e(TAG, err);
            if (listener != null) listener.onProcessOutput(err);
            return -1;
        }

        List<String> command = new ArrayList<>();
        command.add(binaryFile.getAbsolutePath());

        // Internal include paths for SDCC (hidden from user terminal prompt)
        command.add("-I" + new File(sdccShareDir, "include").getAbsolutePath());
        command.add("-I" + new File(sdccShareDir, "non-free/include").getAbsolutePath());

        if (extraArgs != null) {
            command.addAll(extraArgs);
        }
        if (visibleArgs != null) {
            command.addAll(visibleArgs);
        }

        setupSymlinks();

        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.directory(workingDir != null ? workingDir : workDir);
            pb.redirectErrorStream(true);

            configureEnvironment(pb.environment());

            Process process = pb.start();

            try (java.io.InputStream in = process.getInputStream();
                 InputStreamReader reader = new InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)) {
                char[] buffer = new char[512];
                int read;
                while ((read = reader.read(buffer)) != -1) {
                    String chunk = new String(buffer, 0, read);
                    if (listener != null) {
                        listener.onProcessOutput(chunk);
                    }
                }
            }

            return waitForProcess(process, "sdcc", listener);
        } catch (Exception e) {
            Log.e(TAG, "Error ejecutando SDCC: " + e.getMessage(), e);
            if (listener != null) {
                listener.onProcessOutput("Error: " + e.getMessage() + "\n");
            }
            return -1;
        }
    }

    public int executeToolStreaming(File workingDir, String binaryName, List<String> args, ProcessListener listener) {
        File binaryFile = new File(nativeLibDir, "lib" + binaryName + ".so");
        if (!binaryFile.exists()) {
            binaryFile = new File(workDir, "usr/bin/" + binaryName);
        }
        if (!binaryFile.exists()) {
            String err = "Error: No se encontro el binario " + binaryName + "\n";
            Log.e(TAG, err);
            if (listener != null) listener.onProcessOutput(err);
            return -1;
        }

        List<String> command = new ArrayList<>();
        command.add(binaryFile.getAbsolutePath());
        if (args != null) {
            command.addAll(args);
        }

        setupSymlinks();

        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.directory(workingDir != null ? workingDir : workDir);
            pb.redirectErrorStream(true);

            configureEnvironment(pb.environment());

            Process process = pb.start();

            try (java.io.InputStream in = process.getInputStream();
                 InputStreamReader reader = new InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)) {
                char[] buffer = new char[512];
                int read;
                while ((read = reader.read(buffer)) != -1) {
                    String chunk = new String(buffer, 0, read);
                    if (listener != null) {
                        listener.onProcessOutput(chunk);
                    }
                }
            }

            return waitForProcess(process, binaryName, listener);
        } catch (Exception e) {
            Log.e(TAG, "Error ejecutando " + binaryName + ": " + e.getMessage(), e);
            if (listener != null) {
                listener.onProcessOutput("Error: " + e.getMessage() + "\n");
            }
            return -1;
        }
    }

    public int executePackihx(File workingDir, File inputFile, File outputFile, ProcessListener listener) {
        File binaryFile = new File(nativeLibDir, "libpackihx.so");
        if (!binaryFile.exists()) {
            binaryFile = new File(workDir, "usr/bin/packihx");
        }
        if (!binaryFile.exists()) {
            String err = "Error: No se encontro el binario packihx\n";
            Log.e(TAG, err);
            if (listener != null) listener.onProcessOutput(err);
            return -1;
        }

        setupSymlinks();

        List<String> command = new ArrayList<>();
        command.add(binaryFile.getAbsolutePath());
        command.add(inputFile.getAbsolutePath());

        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.directory(workingDir != null ? workingDir : workDir);
            pb.redirectErrorStream(false);

            configureEnvironment(pb.environment());

            Process process = pb.start();

            StringBuilder hexBuffer = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    hexBuffer.append(line).append("\n");
                }
            }

            try (BufferedReader errReader = new BufferedReader(new InputStreamReader(process.getErrorStream(), java.nio.charset.StandardCharsets.UTF_8))) {
                String line;
                while ((line = errReader.readLine()) != null) {
                    if (listener != null) {
                        listener.onProcessOutput(line + "\n");
                    }
                }
            }

            int exitCode = process.waitFor();
            if (exitCode == 0 && hexBuffer.length() > 0) {
                File target = (outputFile != null) ? outputFile : inputFile;
                try (java.io.FileOutputStream fos = new java.io.FileOutputStream(target)) {
                    fos.write(hexBuffer.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
            } else if (exitCode != 0) {
                String signalDesc = ProcessExitCodes.describeSignal(exitCode);
                if (signalDesc != null && listener != null) {
                    listener.onProcessOutput("Error nativo: packihx termino por " + signalDesc + "\n");
                }
            }
            return exitCode;
        } catch (Exception e) {
            Log.e(TAG, "Error ejecutando packihx: " + e.getMessage(), e);
            if (listener != null) listener.onProcessOutput("Error: " + e.getMessage() + "\n");
            return -1;
        }
    }

    public int executeMakebin(File workingDir, boolean isGameBoy, File inputFile, File outputFile, ProcessListener listener) {
        List<String> args = new ArrayList<>();
        if (isGameBoy) {
            args.add("-Z");
        } else {
            args.add("-p");
        }
        args.add(inputFile.getAbsolutePath());
        args.add(outputFile.getAbsolutePath());
        return executeToolStreaming(workingDir, "makebin", args, listener);
    }

    public int executeSimulator(File workingDir, String simBinary, File hexFile, String commandScript, ProcessListener listener) {
        String simName = (simBinary != null) ? simBinary.trim() : "";
        if (simName.isEmpty()) {
            String err = "Error: no hay simulador configurado para esta arquitectura.\n";
            if (listener != null) listener.onProcessOutput(err);
            return -1;
        }

        List<String> args = new ArrayList<>();
        args.add("-q");
        args.add("-e");
        args.add(commandScript != null && !commandScript.trim().isEmpty() ? commandScript : "step 20; state; quit");
        args.add(hexFile.getAbsolutePath());

        return executeToolStreaming(workingDir, simName, args, listener);
    }

    /**
     * Ejecuta PICsim (libpicsim.so) de forma no interactiva.
     * PICsim espera: "n" (n pasos), el número en hexadecimal y "q" para salir.
     * La salida incluye secuencias ANSI; se limpian antes de enviarla al log.
     *
     * <p>El CLI de PICsim devuelve 1 cuando la simulación termina bien y 0
     * cuando falla {@code pic_init()}. Por eso el valor de {@code waitFor()}
     * se traduce con {@link PicsimSupport#classifyExitCode(int, String)}.</p>
     */
    public int executePicsimStreaming(File workingDir, String processor, File hexFile, int steps, ProcessListener listener) {
        File binaryFile = new File(nativeLibDir, "libpicsim.so");
        if (!binaryFile.exists()) {
            binaryFile = new File(workDir, "usr/bin/picsim");
        }
        if (!binaryFile.exists()) {
            String err = "Error: no se encontro el binario PICsim (" + binaryFile.getAbsolutePath() + ")\n";
            Log.e(TAG, err);
            if (listener != null) listener.onProcessOutput(err);
            return PicsimSupport.RESULT_LAUNCH_ERROR;
        }

        String normalizedProcessor = PicsimSupport.normalizeProcessor(processor);
        if (!PicsimSupport.isSupported(normalizedProcessor)) {
            String err = "Error: PICsim no soporta el procesador " + processor + "\n";
            Log.e(TAG, err);
            if (listener != null) listener.onProcessOutput(err);
            return PicsimSupport.RESULT_INVALID_PROCESSOR;
        }

        List<String> command = new ArrayList<>();
        command.add(binaryFile.getAbsolutePath());
        command.add(normalizedProcessor);
        command.add(hexFile.getAbsolutePath());

        setupSymlinks();

        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.directory(workingDir != null ? workingDir : workDir);
            pb.redirectErrorStream(true);

            configureEnvironment(pb.environment());

            Process process = pb.start();

            // Entrada interactiva de PICsim: n -> pasos (hex) -> q
            try (OutputStream stdin = process.getOutputStream()) {
                String commands = "n\n" + Integer.toHexString(Math.max(1, steps)) + "\nq\n";
                stdin.write(commands.getBytes(StandardCharsets.US_ASCII));
                stdin.flush();
            } catch (Exception e) {
                Log.w(TAG, "No se pudo enviar la secuencia a PICsim: " + e.getMessage());
            }

            StringBuilder captured = new StringBuilder();
            try (java.io.InputStream in = process.getInputStream();
                 InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                char[] buffer = new char[512];
                int read;
                while ((read = reader.read(buffer)) != -1) {
                    String chunk = PicsimSupport.stripSerialNoise(
                            stripAnsi(new String(buffer, 0, read)));
                    if (chunk.isEmpty()) {
                        continue;
                    }
                    int remaining = MAX_PICSIM_CAPTURE - captured.length();
                    if (remaining > 0) {
                        captured.append(chunk, 0, Math.min(remaining, chunk.length()));
                    }
                    if (listener != null) {
                        listener.onProcessOutput(chunk);
                    }
                }
            }

            int rawExitCode = waitForProcess(process, "picsim", listener);
            return PicsimSupport.classifyExitCode(rawExitCode, captured.toString());
        } catch (Exception e) {
            Log.e(TAG, "Error ejecutando PICsim: " + e.getMessage(), e);
            if (listener != null) listener.onProcessOutput("Error: " + e.getMessage() + "\n");
            return PicsimSupport.RESULT_LAUNCH_ERROR;
        }
    }

    private static String stripAnsi(String text) {
        return text.replaceAll("\u001B\\[[0-9;]*[A-Za-z]", "");
    }

    /**
     * Espera a que un proceso termine e interpreta señales de terminación nativas (SIGSEGV, SIGABRT, etc.).
     */
    private int waitForProcess(Process process, String binaryName, ProcessListener listener) {
        try {
            int exitCode = process.waitFor();
            if (exitCode != 0) {
                String signalDesc = ProcessExitCodes.describeSignal(exitCode);
                if (signalDesc != null) {
                    String msg = "Error nativo: " + binaryName + " termino por " + signalDesc + " (codigo " + exitCode + ")\n";
                    Log.e(TAG, msg);
                    if (listener != null) listener.onProcessOutput(msg);
                }
            }
            return exitCode;
        } catch (InterruptedException e) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                process.destroyForcibly();
            } else {
                process.destroy();
            }
            Thread.currentThread().interrupt();
            Log.e(TAG, "Proceso interrumpido: " + binaryName);
            if (listener != null) listener.onProcessOutput("Error: proceso interrumpido\n");
            return -1;
        }
    }

    private void configureEnvironment(Map<String, String> env) {
        env.put("SDCC_HOME", new File(workDir, "usr").getAbsolutePath());
        env.put("SDCC_LIB", new File(sdccShareDir, "lib").getAbsolutePath());
        env.put("SDCC_INCLUDE", new File(sdccShareDir, "include").getAbsolutePath());

        File usrLibDir = new File(new File(workDir, "usr"), "lib");
        if (!usrLibDir.exists()) usrLibDir.mkdirs();
        env.put("LD_LIBRARY_PATH", usrLibDir.getAbsolutePath() + ":" + nativeLibDir.getAbsolutePath());

        env.put("GPUTILS_HEADER_PATH", new File(gpUtilsShareDir, "header").getAbsolutePath());
        env.put("GPUTILS_LKR_PATH", new File(gpUtilsShareDir, "lkr").getAbsolutePath());
        env.put("GPUTILS_LIB_PATH", new File(gpUtilsShareDir, "lib").getAbsolutePath());

        String path = env.get("PATH");
        String binPath = new File(workDir, "usr/bin").getAbsolutePath();
        env.put("PATH", binPath + ":" + nativeLibDir.getAbsolutePath() + (path != null ? ":" + path : ""));
    }

    public String executeSdcc(String... args) {
        return executeBinary(workDir, "sdcc", args);
    }

    public String executeSdcc(File workingDir, String... args) {
        return executeBinary(workingDir, "sdcc", args);
    }

    public String executeBinary(String binaryName, String... args) {
        return executeBinary(workDir, binaryName, args);
    }

    public String executeBinary(File workingDir, String binaryName, String... args) {
        File binaryFile = new File(nativeLibDir, "lib" + binaryName + ".so");
        if (!binaryFile.exists()) {
            return "Error: No se encontro el binario " + binaryFile.getAbsolutePath();
        }

        List<String> command = new ArrayList<>();
        command.add(binaryFile.getAbsolutePath());

        command.add("-I" + new File(sdccShareDir, "include").getAbsolutePath());
        command.add("-I" + new File(sdccShareDir, "non-free/include").getAbsolutePath());
        for (String arg : args) {
            command.add(arg);
        }

        setupSymlinks();

        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.directory(workingDir);
            pb.redirectErrorStream(true);

            configureEnvironment(pb.environment());

            Process process = pb.start();
            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                    Log.d(TAG, "SDCC > " + line);
                }
            }

            int exitCode = process.waitFor();
            String result = output.toString().trim();
            StringBuilder fullLog = new StringBuilder();
            fullLog.append("Comando: ").append(String.join(" ", command)).append("\n");
            fullLog.append("Código de salida: ").append(exitCode);
            if (!result.isEmpty()) {
                fullLog.append("\n").append(result);
            }
            if (exitCode != 0) {
                String signalDesc = ProcessExitCodes.describeSignal(exitCode);
                if (signalDesc != null) {
                    fullLog.append("\nError nativo: SDCC termino por ").append(signalDesc);
                } else if (result.isEmpty()) {
                    fullLog.append("\nError: SDCC termino con codigo ").append(exitCode).append(". Revisa Logcat para mas detalles.");
                }
            }
            return fullLog.toString().trim();

        } catch (Exception e) {
            Log.e(TAG, "Error ejecutando SDCC: " + e.getMessage());
            return "Error: " + e.getMessage();
        }
    }

    public List<String> getSetupIssues() {
        List<String> issues = new ArrayList<>();
        if (!new File(nativeLibDir, "libsdcc.so").exists()) issues.add("Falta libsdcc.so en jniLibs");
        if (!new File(nativeLibDir, "libcc1.so").exists()) issues.add("Falta libcc1.so en jniLibs");
        if (!new File(nativeLibDir, "libsdcpp.so").exists()) issues.add("Falta libsdcpp.so en jniLibs");
        if (!new File(sdccShareDir, "include").exists()) issues.add("Falta include de SDCC (usr/share/sdcc/include)");
        if (!new File(sdccShareDir, "lib").exists()) issues.add("Falta lib de SDCC (usr/share/sdcc/lib)");
        return issues;
    }

    /**
     * Crea enlaces simbolicos para que SDCC y herramientas internas encuentren sus componentes y librerias.
     */
    public void setupSymlinks() {
        try {
            File usrDir = new File(workDir, "usr");
            String targetTriple = getTargetTriple();
            File libexecBase = new File(usrDir, "libexec/sdcc/" + targetTriple + "/12.1.0");
            if (!libexecBase.exists()) libexecBase.mkdirs();

            File libexec450 = new File(usrDir, "libexec/sdcc/" + targetTriple + "/4.5.0");
            if (!libexec450.exists()) libexec450.mkdirs();

            File libexecArch = new File(usrDir, "libexec/sdcc/" + targetTriple);
            if (!libexecArch.exists()) libexecArch.mkdirs();

            File libexecGeneric = new File(usrDir, "libexec/sdcc");
            if (!libexecGeneric.exists()) libexecGeneric.mkdirs();

            File binDir = new File(usrDir, "bin");
            if (!binDir.exists()) binDir.mkdirs();

            File libDir = new File(usrDir, "lib");
            if (!libDir.exists()) libDir.mkdirs();

            // Enlazar ejecutables de nativeLibDir en usr/bin y libexec
            File[] nativeFiles = nativeLibDir.listFiles();
            if (nativeFiles != null) {
                for (File file : nativeFiles) {
                    String name = file.getName();
                    if (name.startsWith("lib") && name.endsWith(".so")) {
                        String baseName = name.substring(3, name.length() - 3);
                        if (!isSharedLibrary(baseName)) {
                            createSymlink(new File(binDir, baseName), file.getAbsolutePath());
                            createSymlink(new File(binDir, "sdcc-" + baseName), file.getAbsolutePath());
                            createSymlink(new File(libexecBase, baseName), file.getAbsolutePath());
                            createSymlink(new File(libexec450, baseName), file.getAbsolutePath());
                            createSymlink(new File(libexecArch, baseName), file.getAbsolutePath());
                            createSymlink(new File(libexecGeneric, baseName), file.getAbsolutePath());

                            // Alias para ensambladores: sdas8051 -> as8051, sdas6500 -> as6500, etc.
                            if (baseName.startsWith("sdas")) {
                                String asName = "as" + baseName.substring(4);
                                createSymlink(new File(binDir, asName), file.getAbsolutePath());
                                createSymlink(new File(libexecBase, asName), file.getAbsolutePath());
                                createSymlink(new File(libexec450, asName), file.getAbsolutePath());
                                createSymlink(new File(libexecArch, asName), file.getAbsolutePath());
                                createSymlink(new File(libexecGeneric, asName), file.getAbsolutePath());
                            }
                        }
                    }
                }
            }

            // Enlaces específicos requeridos por la suite SDCC/GPUTILS
            String libcc1 = new File(nativeLibDir, "libcc1.so").getAbsolutePath();
            String libsdcpp = new File(nativeLibDir, "libsdcpp.so").getAbsolutePath();
            String libsdld = new File(nativeLibDir, "libsdld.so").getAbsolutePath();
            String libgpasm = new File(nativeLibDir, "libgpasm.so").getAbsolutePath();
            String libgplink = new File(nativeLibDir, "libgplink.so").getAbsolutePath();

            createSymlink(new File(libexecBase, "cc1"), libcc1);
            createSymlink(new File(libexec450, "cc1"), libcc1);
            createSymlink(new File(libexecArch, "cc1"), libcc1);
            createSymlink(new File(libexecGeneric, "cc1"), libcc1);
            createSymlink(new File(binDir, "cc1"), libcc1);
            createSymlink(new File(binDir, "sdcc-cc1"), libcc1);
            createSymlink(new File(binDir, "sdcpp"), libsdcpp);
            createSymlink(new File(binDir, "sdcc-sdcpp"), libsdcpp);
            createSymlink(new File(libexecBase, "sdld"), libsdld);
            createSymlink(new File(libexec450, "sdld"), libsdld);
            createSymlink(new File(libexecArch, "sdld"), libsdld);
            createSymlink(new File(libexecGeneric, "sdld"), libsdld);
            createSymlink(new File(binDir, "sdld"), libsdld);
            createSymlink(new File(binDir, "sdcc-sdld"), libsdld);
            createSymlink(new File(binDir, "sdld8051"), libsdld);
            createSymlink(new File(binDir, "sdld-8051"), libsdld);
            createSymlink(new File(binDir, "gpasm"), libgpasm);
            createSymlink(new File(binDir, "gplink"), libgplink);

            // Librerías compartidas con versionado en usr/lib
            linkSharedLib(libDir, "libncursesw.so", "libncursesw.so.6");
            linkSharedLib(libDir, "libpanelw.so", "libpanelw.so.6");
            linkSharedLib(libDir, "libreadline.so", "libreadline.so.8");
            linkSharedLib(libDir, "libiconv.so", "libiconv.so");
            linkSharedLib(libDir, "libgc.so", "libgc.so");
            linkSharedLib(libDir, "libfl.so", "libfl.so");
            linkSharedLib(libDir, "libc++_shared.so", "libc++_shared.so");

            // Enlaces directos en usr para compatibilidad de rutas ($SDCC_HOME/sdcc y $SDCC_HOME/gputils)
            if (sdccShareDir.exists()) {
                createSymlink(new File(usrDir, "sdcc"), sdccShareDir.getAbsolutePath());
            }
            if (gpUtilsShareDir.exists()) {
                createSymlink(new File(usrDir, "gputils"), gpUtilsShareDir.getAbsolutePath());
            }
        } catch (Exception e) {
            Log.e(TAG, "Error al configurar symlinks: " + e.getMessage());
        }
    }

    /**
     * Triple usado por SDCC/cc1 dentro de usr/. Debe coincidir exactamente con
     * el valor de --host usado al compilar cada ABI con el NDK.
     */
    private static String getTargetTriple() {
        boolean is64 = android.os.Process.is64Bit();
        String[] abis = android.os.Build.SUPPORTED_ABIS;
        if (abis != null) {
            for (String abi : abis) {
                if (abi == null) continue;
                switch (abi) {
                    case "arm64-v8a":
                        if (is64) return "aarch64-linux-android";
                        break;
                    case "armeabi-v7a":
                        if (!is64) return "armv7a-linux-androideabi";
                        break;
                    case "x86_64":
                        if (is64) return "x86_64-linux-android";
                        break;
                    case "x86":
                        if (!is64) return "i686-linux-android";
                        break;
                    case "riscv64":
                        if (is64) return "riscv64-linux-android";
                        break;
                }
            }
        }
        return is64 ? "aarch64-linux-android" : "armv7a-linux-androideabi";
    }

    private boolean isSharedLibrary(String name) {
        return name.equals("c++_shared") || name.equals("fl") || name.equals("gc")
                || name.equals("iconv") || name.equals("ncursesw") || name.equals("panelw")
                || name.equals("readline") || name.equals("ptc")
                || name.startsWith("crashlytics") || name.equals("datastore_shared_counter");
    }

    private void linkSharedLib(File libDir, String libName, String symlinkName) {
        File target = new File(nativeLibDir, libName);
        if (target.exists()) {
            createSymlink(new File(libDir, symlinkName), target.getAbsolutePath());
            if (!symlinkName.equals(libName)) {
                createSymlink(new File(libDir, libName), target.getAbsolutePath());
            }
        }
    }

    private void createSymlink(File symlink, String targetPath) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                try {
                    Files.deleteIfExists(symlink.toPath());
                } catch (Exception ignored) {
                    symlink.delete();
                }
            } else {
                symlink.delete();
            }
            android.system.Os.symlink(targetPath, symlink.getAbsolutePath());
            Log.d(TAG, "Symlink creado: " + symlink.getName() + " -> " + targetPath);
        } catch (Exception e) {
            Log.e(TAG, "Error al crear enlace " + symlink.getName() + ": " + e.getMessage());
        }
    }
}
