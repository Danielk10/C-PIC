package com.diamon.ptc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Registro estático de todas las familias de puertos SDCC soportadas.
 * Cada familia contiene la configuración completa para compilar, editar y mostrar la UI.
 */
public final class PortRegistry {

    private static final List<PortConfig> PORTS = new ArrayList<>();

    static {
        // ═══════════════════════════════════════════════════════════════
        // 1. PIC (Microchip) — Única familia con modo ASM (GPUTILS)
        // ═══════════════════════════════════════════════════════════════
        PORTS.add(new PortConfig.Builder("PIC (Microchip)", "pic14")
                .subArchitectures(
                        new String[]{"pic14", "pic16"},
                        new String[]{"PIC14 (PIC10/12/16)", "PIC16 (PIC18)"}
                )
                .hasAsmMode(true)
                .hasProcessorFlag(true)
                .headerIncludeDir("gputils/header")  // usa headers GPUTILS
                .headerExtension(".inc")
                .headerPrefix("p")
                .headerUpperCase(true)
                .useNonFree(true)
                .defaultDevice("16F628A")
                .outputFormat("")
                // PICsim: emulador PIC real (PIC16F628A, PIC16F84A, PIC18...).
                // El CLI se invoca como: libpicsim.so PIC16F628A archivo.hex
                .simulatorBinary("picsim")
                .defaultCCode(
                        "#include <pic14/pic16f628a.h>\n\n" +
                        "// Ejemplo básico para PIC16F628A\n" +
                        "void main(void) {\n" +
                        "    TRISB = 0x00; // Puerto B como salida\n" +
                        "    while(1) {\n" +
                        "        PORTB = 0xFF;\n" +
                        "        for(unsigned int i=0; i<1000; i++); // Retardo\n" +
                        "        PORTB = 0x00;\n" +
                        "        for(unsigned int i=0; i<1000; i++);\n" +
                        "    }\n" +
                        "}\n"
                )
                .defaultAsmCode(
                        "; Código de prueba para PIC16F628A\n" +
                        "    PROCESSOR 16F628A\n" +
                        "    INCLUDE \"p16f628a.inc\"\n\n" +
                        "    ORG 0x00\n" +
                        "START:\n" +
                        "    BANKSEL TRISB\n" +
                        "    CLRF TRISB\n" +
                        "LOOP:\n" +
                        "    MOVLW 0xFF\n" +
                        "    MOVWF PORTB\n" +
                        "    GOTO LOOP\n" +
                        "    END\n"
                )
                .editorHintC("// Write your C code here…")
                .editorHintAsm("; Write your code here…")
                .build());

        // ═══════════════════════════════════════════════════════════════
        // 2. MCS-51 (Intel 8051)
        // ═══════════════════════════════════════════════════════════════
        PORTS.add(new PortConfig.Builder("MCS-51 (8051)", "mcs51")
                .hasProcessorFlag(false)
                .headerIncludeDir("sdcc/include/mcs51")
                .headerExtension(".h")
                .headerPrefix("")
                .headerUpperCase(false)
                .defaultDevice("8052")
                .outputFormat("--out-fmt-ihx --iram-size 256")
                .simulatorBinary("s51")
                .defaultCCode(
                        "#include <8052.h>\n\n" +
                        "// Blink LED on P1.0 - 8051\n" +
                        "void delay(unsigned int ms) {\n" +
                        "    unsigned int i, j;\n" +
                        "    for(i = 0; i < ms; i++)\n" +
                        "        for(j = 0; j < 120; j++);\n" +
                        "}\n\n" +
                        "void main(void) {\n" +
                        "    while(1) {\n" +
                        "        P1 = 0xFF;\n" +
                        "        delay(500);\n" +
                        "        P1 = 0x00;\n" +
                        "        delay(500);\n" +
                        "    }\n" +
                        "}\n"
                )
                .editorHintC("// Write your 8051 C code here…")
                .build());

        // ═══════════════════════════════════════════════════════════════
        // 3. DS390 (Dallas 80C390)
        // ═══════════════════════════════════════════════════════════════
        PORTS.add(new PortConfig.Builder("DS390 (Dallas)", "ds390")
                .subArchitectures(
                        new String[]{"ds390", "ds400"},
                        new String[]{"DS390 (80C390)", "DS400"}
                )
                .outputFormat("--out-fmt-ihx -lliblong -llibsdcc -llibint -llibfloat")
                .headerIncludeDir("sdcc/include/ds390")
                .headerExtension(".h")
                .defaultDevice(null)
                .simulatorBinary("s51")
                .defaultCCode(
                        "#include <stdint.h>\n" +
                        "#include <ds80c390.h>\n\n" +
                        "// Ejemplo básico para Dallas DS390/DS400\n" +
                        "void putchar(char c) { (void)c; }\n\n" +
                        "void delay(uint16_t ms) {\n" +
                        "    uint16_t i, j;\n" +
                        "    for(i = 0; i < ms; i++)\n" +
                        "        for(j = 0; j < 100; j++);\n" +
                        "}\n\n" +
                        "void main(void) {\n" +
                        "    while(1) {\n" +
                        "        P4 ^= 0x01;\n" +
                        "        delay(500);\n" +
                        "    }\n" +
                        "}\n"
                )
                .editorHintC("// Write your DS390 C code here…")
                .build());

        // ═══════════════════════════════════════════════════════════════
        // 4. Z80 Family
        // ═══════════════════════════════════════════════════════════════
        PORTS.add(new PortConfig.Builder("Z80 Family", "z80")
                .subArchitectures(
                        new String[]{"z80", "z180", "z80n", "ez80", "r800"},
                        new String[]{"Z80", "Z180", "Z80N (ZX Spectrum Next)", "eZ80 (Z80 mode)", "R800 (MSX)"}
                )
                .defaultDevice(null)
                .simulatorBinary("ucsim_z80")
                .defaultCCode(
                        "#include <stdint.h>\n\n" +
                        "// Z80 example\n" +
                        "__sfr __at 0x01 IO_PORT;\n\n" +
                        "void main(void) {\n" +
                        "    IO_PORT = 0xFF;\n" +
                        "    while(1) {\n" +
                        "        IO_PORT ^= 0x01;\n" +
                        "        for(uint16_t i=0; i<10000; i++);\n" +
                        "    }\n" +
                        "}\n"
                )
                .editorHintC("// Write your Z80 C code here…")
                .build());

        // ═══════════════════════════════════════════════════════════════
        // 5. Rabbit (R2K-R6K)
        // ═══════════════════════════════════════════════════════════════
        PORTS.add(new PortConfig.Builder("Rabbit (R2K-R6K)", "r2k")
                .subArchitectures(
                        new String[]{"r2k", "r2ka", "r3ka", "r4k", "r5k", "r6k"},
                        new String[]{"Rabbit 2000", "Rabbit 2000A", "Rabbit 3000A", "Rabbit 4000", "Rabbit 5000", "Rabbit 6000"}
                )
                .headerIncludeDir("sdcc/include/rab")
                .headerExtension(".h")
                .defaultDevice(null)
                .simulatorBinary("ucsim_rxk")
                .defaultCCode(
                        "// Rabbit 2000 example\n" +
                        "#include <stdint.h>\n" +
                        "#include <rab/r2k.h>\n\n" +
                        "void main(void) {\n" +
                        "    while(1) {\n" +
                        "        // Your code here\n" +
                        "    }\n" +
                        "}\n"
                )
                .editorHintC("// Write your Rabbit C code here…")
                .build());

        // ═══════════════════════════════════════════════════════════════
        // 6. SM83 (Sharp LR35902 — Game Boy)
        // ═══════════════════════════════════════════════════════════════
        PORTS.add(new PortConfig.Builder("SM83 (Game Boy)", "sm83")
                .defaultDevice(null)
                .simulatorBinary("ucsim_z80")
                .defaultCCode(
                        "#include <stdint.h>\n\n" +
                        "// Game Boy SM83 example\n" +
                        "// Hardware registers\n" +
                        "__sfr __at 0x40 LCDC;\n" +
                        "__sfr __at 0x44 LY;\n\n" +
                        "void main(void) {\n" +
                        "    LCDC = 0x91; // Enable LCD\n" +
                        "    while(1) {\n" +
                        "        while(LY != 144); // Wait VBlank\n" +
                        "        // Your code here\n" +
                        "    }\n" +
                        "}\n"
                )
                .editorHintC("// Write your Game Boy C code here…")
                .build());

        // ═══════════════════════════════════════════════════════════════
        // 7. TLCS-90 (Toshiba)
        // ═══════════════════════════════════════════════════════════════
        PORTS.add(new PortConfig.Builder("TLCS-90 (Toshiba)", "tlcs90")
                .defaultDevice(null)
                .simulatorBinary("ucsim_tlcs")
                .defaultCCode(
                        "#include <stdint.h>\n\n" +
                        "// Ejemplo básico para Toshiba TLCS-90\n" +
                        "#define P0 (*(volatile uint8_t*)0x0000)\n\n" +
                        "void delay(uint16_t ms) {\n" +
                        "    uint16_t i;\n" +
                        "    while(ms--)\n" +
                        "        for(i = 0; i < 500; i++);\n" +
                        "}\n\n" +
                        "void main(void) {\n" +
                        "    while(1) {\n" +
                        "        P0 ^= 0x01;\n" +
                        "        delay(500);\n" +
                        "    }\n" +
                        "}\n"
                )
                .editorHintC("// Write your TLCS-90 C code here…")
                .build());

        // ═══════════════════════════════════════════════════════════════
        // 8. STM8 (STMicroelectronics)
        // ═══════════════════════════════════════════════════════════════
        PORTS.add(new PortConfig.Builder("STM8 (ST)", "stm8")
                .defaultDevice(null)
                .simulatorBinary("ucsim_stm8")
                .defaultCCode(
                        "#include <stdint.h>\n\n" +
                        "// Ejemplo básico para STM8 (STM8S103)\n" +
                        "#define PB_ODR *(volatile uint8_t*)0x5005\n" +
                        "#define PB_DDR *(volatile uint8_t*)0x5007\n" +
                        "#define PB_CR1 *(volatile uint8_t*)0x5008\n\n" +
                        "void delay(uint16_t ms) {\n" +
                        "    uint16_t i;\n" +
                        "    while(ms--)\n" +
                        "        for(i = 0; i < 500; i++);\n" +
                        "}\n\n" +
                        "void main(void) {\n" +
                        "    PB_DDR = 0x20; // PB5 como salida\n" +
                        "    PB_CR1 = 0x20; // Salida Push-pull\n" +
                        "    while(1) {\n" +
                        "        PB_ODR ^= 0x20;\n" +
                        "        delay(500);\n" +
                        "    }\n" +
                        "}\n"
                )
                .editorHintC("// Write your STM8 C code here…")
                .build());

        // ═══════════════════════════════════════════════════════════════
        // 9. HC08 / S08 (Freescale/NXP)
        // ═══════════════════════════════════════════════════════════════
        PORTS.add(new PortConfig.Builder("HC08/S08 (NXP)", "hc08")
                .subArchitectures(
                        new String[]{"hc08", "s08"},
                        new String[]{"HC08", "S08"}
                )
                .headerIncludeDir("sdcc/include/hc08")
                .headerExtension(".h")
                .defaultDevice(null)
                .simulatorBinary("ucsim_m68hc08")
                .defaultCCode(
                        "#include <hc08/mc68hc908gp32.h>\n\n" +
                        "// Ejemplo básico para HC08/S08\n" +
                        "void delay(unsigned int ms) {\n" +
                        "    unsigned int i, j;\n" +
                        "    for(i = 0; i < ms; i++)\n" +
                        "        for(j = 0; j < 100; j++);\n" +
                        "}\n\n" +
                        "void main(void) {\n" +
                        "    DDRA = 0xFF;  // Puerto A como salida\n" +
                        "    while(1) {\n" +
                        "        PTA = 0xFF;\n" +
                        "        delay(500);\n" +
                        "        PTA = 0x00;\n" +
                        "        delay(500);\n" +
                        "    }\n" +
                        "}\n"
                )
                .editorHintC("// Write your HC08/S08 C code here…")
                .build());

        // ═══════════════════════════════════════════════════════════════
        // 10. PDK (Padauk)
        // ═══════════════════════════════════════════════════════════════
        PORTS.add(new PortConfig.Builder("PDK (Padauk)", "pdk14")
                .subArchitectures(
                        new String[]{"pdk13", "pdk14", "pdk15"},
                        new String[]{"PDK13 (13-bit)", "PDK14 (14-bit)", "PDK15 (15-bit)"}
                )
                .defaultDevice(null)
                .simulatorBinary("ucsim_pdk")
                .defaultCCode(
                        "#include <stdint.h>\n\n" +
                        "// Ejemplo básico para Padauk PDK14\n" +
                        "__sfr __at (0x10) PA;\n" +
                        "__sfr __at (0x11) PAC;\n\n" +
                        "void delay(void) {\n" +
                        "    for(volatile uint8_t i = 0; i < 200; i++);\n" +
                        "}\n\n" +
                        "void main(void) {\n" +
                        "    PAC = 0x0F; // Puerto A (PA0-PA3) como salida\n" +
                        "    while(1) {\n" +
                        "        PA ^= 0x01;\n" +
                        "        delay();\n" +
                        "    }\n" +
                        "}\n"
                )
                .editorHintC("// Write your Padauk C code here…")
                .build());

        // ═══════════════════════════════════════════════════════════════
        // 11. MOS 6502
        // ═══════════════════════════════════════════════════════════════
        PORTS.add(new PortConfig.Builder("MOS 6502", "mos6502")
                .subArchitectures(
                        new String[]{"mos6502", "mos65c02"},
                        new String[]{"MOS 6502", "WDC 65C02"}
                )
                .defaultDevice(null)
                .simulatorBinary("ucsim_mos6502")
                .defaultCCode(
                        "#include <stdint.h>\n\n" +
                        "// Ejemplo básico para MOS 6502 / 65C02\n" +
                        "#define VIA_PORTB (*(volatile uint8_t*)0x6000)\n" +
                        "#define VIA_DDRB  (*(volatile uint8_t*)0x6002)\n\n" +
                        "void delay(void) {\n" +
                        "    uint16_t i;\n" +
                        "    for(i = 0; i < 5000; i++);\n" +
                        "}\n\n" +
                        "void main(void) {\n" +
                        "    VIA_DDRB = 0xFF;\n" +
                        "    while(1) {\n" +
                        "        VIA_PORTB ^= 0x01;\n" +
                        "        delay();\n" +
                        "    }\n" +
                        "}\n"
                )
                .editorHintC("// Write your 6502 C code here…")
                .build());

        // ═══════════════════════════════════════════════════════════════
        // 12. F8 (Fairchild)
        // ═══════════════════════════════════════════════════════════════
        PORTS.add(new PortConfig.Builder("F8 (Fairchild)", "f8")
                .subArchitectures(
                        new String[]{"f8", "f8l"},
                        new String[]{"F8", "F8L"}
                )
                .defaultDevice(null)
                .simulatorBinary("ucsim_f8")
                .defaultCCode(
                        "#include <stdint.h>\n\n" +
                        "// Ejemplo básico para Fairchild F8\n" +
                        "#define IO_PORT (*(volatile uint8_t*)0x0000)\n\n" +
                        "void delay(uint16_t count) {\n" +
                        "    while(count--) {\n" +
                        "        for(uint8_t i = 0; i < 200; i++);\n" +
                        "    }\n" +
                        "}\n\n" +
                        "void main(void) {\n" +
                        "    while(1) {\n" +
                        "        IO_PORT ^= 0x01;\n" +
                        "        delay(500);\n" +
                        "    }\n" +
                        "}\n"
                )
                .editorHintC("// Write your F8 C code here…")
                .build());
    }

    /** Devuelve la lista inmutable de puertos registrados */
    public static List<PortConfig> getAllPorts() {
        return Collections.unmodifiableList(PORTS);
    }

    /** Devuelve el puerto en el índice dado */
    public static PortConfig getPort(int index) {
        if (index < 0 || index >= PORTS.size()) return PORTS.get(0);
        return PORTS.get(index);
    }

    /** Devuelve el número de puertos registrados */
    public static int getPortCount() {
        return PORTS.size();
    }

    /** Devuelve los nombres de familia para un spinner */
    public static String[] getFamilyNames() {
        String[] names = new String[PORTS.size()];
        for (int i = 0; i < PORTS.size(); i++) {
            names[i] = PORTS.get(i).familyName;
        }
        return names;
    }

    /** Busca un puerto por su nombre de familia */
    public static int findIndexByFamily(String familyName) {
        for (int i = 0; i < PORTS.size(); i++) {
            if (PORTS.get(i).familyName.equals(familyName)) return i;
        }
        return 0;
    }

    /** Busca un puerto por su sdccArch */
    public static int findIndexByArch(String arch) {
        for (int i = 0; i < PORTS.size(); i++) {
            PortConfig port = PORTS.get(i);
            if (port.sdccArch.equals(arch)) return i;
            if (port.subArchitectures != null) {
                for (String sub : port.subArchitectures) {
                    if (sub.equals(arch)) return i;
                }
            }
        }
        return 0;
    }

    // ═══════════════════════════════════════════════════════════════
    // Plantillas de código dinámicas para familias y chips soportados
    // ═══════════════════════════════════════════════════════════════

    public static final String PIC18_DEFAULT_C =
            "#pragma config XINST = OFF\n\n" +
            "#include <pic16/pic18f4550.h>\n\n" +
            "// Ejemplo básico para PIC18F4550\n" +
            "void main(void) {\n" +
            "    TRISB = 0x00; // Puerto B como salida\n" +
            "    while(1) {\n" +
            "        PORTB = 0xFF;\n" +
            "        for(unsigned int i=0; i<1000; i++); // Retardo\n" +
            "        PORTB = 0x00;\n" +
            "        for(unsigned int i=0; i<1000; i++);\n" +
            "    }\n" +
            "}\n";

    public static final String PIC18_DEFAULT_ASM =
            "; Código de prueba para PIC18F4550\n" +
            "    PROCESSOR 18F4550\n" +
            "    INCLUDE \"p18f4550.inc\"\n\n" +
            "    ORG 0x00\n" +
            "START:\n" +
            "    CLRF TRISB\n" +
            "LOOP:\n" +
            "    MOVLW 0xFF\n" +
            "    MOVWF PORTB\n" +
            "    BRA LOOP\n" +
            "    END\n";

    public static final String PIC10_DEFAULT_ASM =
            "; Código de prueba para PIC10F200\n" +
            "    PROCESSOR 10F200\n" +
            "    INCLUDE \"p10f200.inc\"\n\n" +
            "    ORG 0x00\n" +
            "START:\n" +
            "    MOVLW 0x00\n" +
            "    TRIS GPIO\n" +
            "LOOP:\n" +
            "    MOVLW 0xFF\n" +
            "    MOVWF GPIO\n" +
            "    GOTO LOOP\n" +
            "    END\n";

    public static final String PIC12_MID_DEFAULT_ASM =
            "; Código de prueba para PIC12F675\n" +
            "    PROCESSOR 12F675\n" +
            "    INCLUDE \"p12f675.inc\"\n\n" +
            "    ORG 0x00\n" +
            "START:\n" +
            "    BANKSEL TRISIO\n" +
            "    CLRF TRISIO\n" +
            "LOOP:\n" +
            "    MOVLW 0xFF\n" +
            "    MOVWF GPIO\n" +
            "    GOTO LOOP\n" +
            "    END\n";

    public static final String PIC12_MID_DEFAULT_C =
            "#include <pic14/pic12f675.h>\n\n" +
            "// Ejemplo básico para PIC12F675\n" +
            "void main(void) {\n" +
            "    TRISIO = 0x00; // GPIO como salida\n" +
            "    while(1) {\n" +
            "        GPIO = 0xFF;\n" +
            "        for(unsigned int i=0; i<1000; i++); // Retardo\n" +
            "        GPIO = 0x00;\n" +
            "        for(unsigned int i=0; i<1000; i++);\n" +
            "    }\n" +
            "}\n";

    /** Detecta si un microcontrolador PIC pertenece a la familia baseline (núcleo de 12 bits) */
    public static boolean isBaselinePic(String dev) {
        if (dev == null) return false;
        String d = dev.toUpperCase(Locale.US);
        if (d.startsWith("10F2") || d.startsWith("10C2") || d.startsWith("10F20") || d.startsWith("10F22")) return true;
        if (d.startsWith("12F5") || d.startsWith("12C5") || d.startsWith("12CE5")) return true;
        if (d.startsWith("16F5") || d.startsWith("16C5") || d.startsWith("16CR5")) return true;
        return false;
    }

    /** Detecta si un microcontrolador PIC es de 8 pines con puerto A (PIC10F3xx o PIC12F1xxx) */
    public static boolean isPic10OrEnhancedPic12(String dev) {
        if (dev == null) return false;
        String d = dev.toUpperCase(Locale.US);
        if (d.startsWith("10F3") || d.startsWith("10LF3")) return true;
        if (d.startsWith("12F1") || d.startsWith("12LF1") || d.startsWith("12LF15") || d.startsWith("12F15") || d.startsWith("12F16")) return true;
        return false;
    }

    /** Detecta si un microcontrolador PIC12 pertenece a la familia mid-range clásica (GPIO / TRISIO) */
    public static boolean isMidrange12Pic(String dev) {
        if (dev == null) return false;
        String d = dev.toUpperCase(Locale.US);
        return d.startsWith("12") && !isBaselinePic(d) && !isPic10OrEnhancedPic12(d);
    }

    /** Detecta si un microcontrolador PIC pertenece a la arquitectura PIC18 (pic16 en SDCC) */
    public static boolean isPic18(String dev, int subArchIndex) {
        if (dev == null) return subArchIndex == 1;
        String d = dev.toUpperCase(Locale.US);
        return d.startsWith("18") || subArchIndex == 1;
    }

    /** Genera la plantilla de código C adecuada para un microcontrolador PIC específico */
    public static String getPicSampleCodeC(String dev, int subArchIndex) {
        String cleanDev = (dev != null && !dev.trim().isEmpty())
                ? dev.trim().toUpperCase(Locale.US)
                : (subArchIndex == 1 ? "18F4550" : "16F628A");
        if (isPic18(cleanDev, subArchIndex)) {
            return "#pragma config XINST = OFF\n\n" +
                   "#include <pic16/pic" + cleanDev.toLowerCase(Locale.US) + ".h>\n\n" +
                   "// Ejemplo básico para PIC" + cleanDev + "\n" +
                   "void main(void) {\n" +
                   "    TRISB = 0x00; // Puerto B como salida\n" +
                   "    while(1) {\n" +
                   "        PORTB = 0xFF;\n" +
                   "        for(unsigned int i=0; i<1000; i++); // Retardo\n" +
                   "        PORTB = 0x00;\n" +
                   "        for(unsigned int i=0; i<1000; i++);\n" +
                   "    }\n" +
                   "}\n";
        } else if (isPic10OrEnhancedPic12(cleanDev)) {
            return "#include <pic14/pic" + cleanDev.toLowerCase(Locale.US) + ".h>\n\n" +
                   "// Ejemplo básico para PIC" + cleanDev + "\n" +
                   "void main(void) {\n" +
                   "    TRISA = 0x00; // Puerto A como salida\n" +
                   "    while(1) {\n" +
                   "        PORTA = 0xFF;\n" +
                   "        for(unsigned int i=0; i<1000; i++); // Retardo\n" +
                   "        PORTA = 0x00;\n" +
                   "        for(unsigned int i=0; i<1000; i++);\n" +
                   "    }\n" +
                   "}\n";
        } else if (isMidrange12Pic(cleanDev)) {
            return "#include <pic14/pic" + cleanDev.toLowerCase(Locale.US) + ".h>\n\n" +
                   "// Ejemplo básico para PIC" + cleanDev + "\n" +
                   "void main(void) {\n" +
                   "    TRISIO = 0x00; // GPIO como salida\n" +
                   "    while(1) {\n" +
                   "        GPIO = 0xFF;\n" +
                   "        for(unsigned int i=0; i<1000; i++); // Retardo\n" +
                   "        GPIO = 0x00;\n" +
                   "        for(unsigned int i=0; i<1000; i++);\n" +
                   "    }\n" +
                   "}\n";
        } else {
            return "#include <pic14/pic" + cleanDev.toLowerCase(Locale.US) + ".h>\n\n" +
                   "// Ejemplo básico para PIC" + cleanDev + "\n" +
                   "void main(void) {\n" +
                   "    TRISB = 0x00; // Puerto B como salida\n" +
                   "    while(1) {\n" +
                   "        PORTB = 0xFF;\n" +
                   "        for(unsigned int i=0; i<1000; i++); // Retardo\n" +
                   "        PORTB = 0x00;\n" +
                   "        for(unsigned int i=0; i<1000; i++);\n" +
                   "    }\n" +
                   "}\n";
        }
    }

    /** Genera la plantilla de código ASM adecuada para un microcontrolador PIC específico */
    public static String getPicSampleCodeAsm(String dev, int subArchIndex) {
        String cleanDev = (dev != null && !dev.trim().isEmpty())
                ? dev.trim().toUpperCase(Locale.US)
                : (subArchIndex == 1 ? "18F4550" : "16F628A");
        String incFile = "p" + cleanDev.toLowerCase(Locale.US) + ".inc";
        if (isPic18(cleanDev, subArchIndex)) {
            return "; Código de prueba para PIC" + cleanDev + "\n" +
                   "    PROCESSOR " + cleanDev + "\n" +
                   "    INCLUDE \"" + incFile + "\"\n\n" +
                   "    ORG 0x00\n" +
                   "START:\n" +
                   "    CLRF TRISB\n" +
                   "LOOP:\n" +
                   "    MOVLW 0xFF\n" +
                   "    MOVWF PORTB\n" +
                   "    BRA LOOP\n" +
                   "    END\n";
        } else if (isBaselinePic(cleanDev)) {
            String port = cleanDev.startsWith("16") ? "PORTB" : "GPIO";
            return "; Código de prueba para PIC" + cleanDev + "\n" +
                   "    PROCESSOR " + cleanDev + "\n" +
                   "    INCLUDE \"" + incFile + "\"\n\n" +
                   "    ORG 0x00\n" +
                   "START:\n" +
                   "    MOVLW 0x00\n" +
                   "    TRIS " + port + "\n" +
                   "LOOP:\n" +
                   "    MOVLW 0xFF\n" +
                   "    MOVWF " + port + "\n" +
                   "    GOTO LOOP\n" +
                   "    END\n";
        } else if (isPic10OrEnhancedPic12(cleanDev)) {
            return "; Código de prueba para PIC" + cleanDev + "\n" +
                   "    PROCESSOR " + cleanDev + "\n" +
                   "    INCLUDE \"" + incFile + "\"\n\n" +
                   "    ORG 0x00\n" +
                   "START:\n" +
                   "    BANKSEL TRISA\n" +
                   "    CLRF TRISA\n" +
                   "LOOP:\n" +
                   "    MOVLW 0xFF\n" +
                   "    MOVWF PORTA\n" +
                   "    GOTO LOOP\n" +
                   "    END\n";
        } else if (isMidrange12Pic(cleanDev)) {
            return "; Código de prueba para PIC" + cleanDev + "\n" +
                   "    PROCESSOR " + cleanDev + "\n" +
                   "    INCLUDE \"" + incFile + "\"\n\n" +
                   "    ORG 0x00\n" +
                   "START:\n" +
                   "    BANKSEL TRISIO\n" +
                   "    CLRF TRISIO\n" +
                   "LOOP:\n" +
                   "    MOVLW 0xFF\n" +
                   "    MOVWF GPIO\n" +
                   "    GOTO LOOP\n" +
                   "    END\n";
        } else {
            return "; Código de prueba para PIC" + cleanDev + "\n" +
                   "    PROCESSOR " + cleanDev + "\n" +
                   "    INCLUDE \"" + incFile + "\"\n\n" +
                   "    ORG 0x00\n" +
                   "START:\n" +
                   "    BANKSEL TRISB\n" +
                   "    CLRF TRISB\n" +
                   "LOOP:\n" +
                   "    MOVLW 0xFF\n" +
                   "    MOVWF PORTB\n" +
                   "    GOTO LOOP\n" +
                   "    END\n";
        }
    }

    // Mapa canónico que preserva exactamente las mayúsculas/minúsculas de las cabeceras MCS-51 en disco
    private static final Map<String, String> MCS51_CANONICAL_HEADERS = new HashMap<>();
    static {
        String[] headers = {
            "8051", "8052", "ADuC84x", "AT89C513xA", "at89c51ed2", "at89c51id2", "at89c51snd1c",
            "at89c55", "at89s53", "at89S8252", "at89s8253", "at89Sx051", "at89x051", "at89x51",
            "at89x52", "ax8052", "ax8052f131", "ax8052f142", "ax8052f143", "ax8052f151",
            "C8051F000", "C8051F018", "C8051F020", "C8051F040", "C8051F060", "C8051F120",
            "C8051F200", "C8051F300", "C8051F310", "C8051F320", "C8051F326", "C8051F330",
            "C8051F336", "C8051F340", "C8051F350", "C8051F360", "C8051F410", "C8051F520",
            "C8051F920", "C8051T600", "C8051T610", "C8051T630", "cc1110", "cc2430",
            "cc2510fx", "cc2530", "compiler", "EFM8BB1", "lint", "mcs51reg", "msc1210",
            "msm8xc154s", "P89c51RD2", "p89c66x", "P89LPC901", "P89LPC922", "P89LPC925",
            "p89lpc9321", "P89LPC932", "p89lpc9331", "p89lpc933_4", "p89lpc9351",
            "p89lpc935_6", "p89lpc938", "p89v51rd2", "p89v66x", "reg51", "reg764",
            "regc515c", "sab80515", "ser", "serial", "serial_IO", "ser_ir", "SST89x5xRDx",
            "stc12", "stc89", "uPSD32xx", "uPSD33xx", "w7100", "XC866"
        };
        for (String h : headers) {
            MCS51_CANONICAL_HEADERS.put(h.toLowerCase(Locale.US), h);
        }
    }

    /**
     * Determina si una cabecera o dispositivo es un archivo de utilidad del SDK (no un microcontrolador real)
     * para excluirlo del selector de dispositivos en la UI.
     */
    public static boolean isNonDeviceHeader(PortConfig port, String headerOrDeviceName) {
        if (headerOrDeviceName == null || headerOrDeviceName.trim().isEmpty()) {
            return true;
        }
        String clean = headerOrDeviceName.trim().toLowerCase(Locale.US);
        if (clean.endsWith(".h")) {
            clean = clean.substring(0, clean.length() - 2);
        } else if (clean.endsWith(".inc")) {
            clean = clean.substring(0, clean.length() - 4);
        }
        if (port != null && "MCS-51 (8051)".equals(port.familyName)) {
            return clean.equals("compiler")
                    || clean.equals("lint")
                    || clean.equals("mcs51reg")
                    || clean.equals("ser")
                    || clean.equals("ser_ir")
                    || clean.equals("serial")
                    || clean.equals("serial_io")
                    || clean.equals("reg51");
        }
        if (port != null && port.hasAsmMode) {
            return clean.equals("14regs")
                    || clean.equals("18fam")
                    || clean.equals("coff")
                    || clean.equals("memory")
                    || clean.equals("migrate")
                    || clean.equals("mcp250xx");
        }
        return false;
    }

    /** Resuelve el nombre canónico y exacto de archivo para una cabecera MCS-51 */
    public static String getMcs51HeaderName(String device) {
        if (device == null || device.trim().isEmpty()) {
            return "8052";
        }
        String key = device.trim().toLowerCase(Locale.US);
        if (key.endsWith(".h")) {
            key = key.substring(0, key.length() - 2);
        }
        String canonical = MCS51_CANONICAL_HEADERS.get(key);
        if (canonical != null) {
            return canonical;
        }
        return device.trim();
    }

    /** Resuelve el código de plantilla para un puerto, sub-arquitectura, dispositivo y modo C/ASM */
    public static String getSampleCode(PortConfig port, int subArchIndex, String device, boolean isCMode) {
        if (port == null) return "";
        if (port.hasAsmMode) {
            String dev = (device != null && !device.trim().isEmpty())
                    ? device.trim().toUpperCase(Locale.US)
                    : (subArchIndex == 1 ? "18F4550" : "16F628A");
            return isCMode ? getPicSampleCodeC(dev, subArchIndex) : getPicSampleCodeAsm(dev, subArchIndex);
        }
        if (isCMode) {
            if ("MCS-51 (8051)".equals(port.familyName) && device != null && !device.trim().isEmpty()) {
                String headerName = getMcs51HeaderName(device);
                String upper = headerName.toUpperCase(Locale.US);

                StringBuilder sb = new StringBuilder();
                if ("AT89X51".equals(upper)) {
                    // at89x51.h en SDCC upstream define TR1 con E en vez de 6;
                    // definiendo E como 6 aseguramos compilación 100% limpia sin modificar assets.
                    sb.append("#ifndef E\n#define E 6\n#endif\n");
                } else if ("UPSD33XX".equals(upper)) {
                    // uPSD33xx requiere definir PSD_CSIOP
                    sb.append("#define PSD_CSIOP 0x0000\n");
                }

                if ("EFM8BB1".equals(upper)) {
                    sb.append("#include <stdint.h>\n");
                } else if (isNonDeviceHeader(port, headerName)) {
                    sb.append("#include <8051.h>\n");
                }

                sb.append("#include <").append(headerName).append(".h>\n\n");

                if ("SER_IR".equals(upper)) {
                    sb.append("void ser_handler(void) __interrupt(4) {}\n\n");
                }

                String portName = "P1";
                String pinName = "P1.0";
                if ("C8051F300".equals(upper) || "C8051T600".equals(upper)) {
                    portName = "P0";
                    pinName = "P0.0";
                } else if ("C8051F326".equals(upper)) {
                    portName = "P2";
                    pinName = "P2.0";
                } else if (upper.startsWith("AX8052")) {
                    portName = "PORTA";
                    pinName = "PORTA.0";
                } else if ("XC866".equals(upper)) {
                    portName = "P1_DATA";
                    pinName = "P1_DATA";
                }

                sb.append("// Blink LED on ").append(pinName).append(" - ").append(upper).append("\n");
                sb.append("void delay(unsigned int ms) {\n");
                sb.append("    unsigned int i, j;\n");
                sb.append("    for(i = 0; i < ms; i++)\n");
                sb.append("        for(j = 0; j < 120; j++);\n");
                sb.append("}\n\n");
                sb.append("void main(void) {\n");
                sb.append("    while(1) {\n");
                sb.append("        ").append(portName).append(" = 0xFF;\n");
                sb.append("        delay(500);\n");
                sb.append("        ").append(portName).append(" = 0x00;\n");
                sb.append("        delay(500);\n");
                sb.append("    }\n");
                sb.append("}\n");

                return sb.toString();
            }
            return port.defaultCCode != null ? port.defaultCCode : "";
        } else {
            return port.defaultAsmCode != null ? port.defaultAsmCode : "";
        }
    }

    /** Comprueba si el contenido coincide con una plantilla o código de ejemplo estándar */
    public static boolean isDefaultSampleCode(String content) {
        if (content == null || content.trim().isEmpty()) return true;
        if (content.contains("// Ejemplo básico para PIC")
                || content.contains("; Código de prueba para PIC")
                || content.contains("// Blink LED on")
                || content.contains("#pragma config XINST = OFF")
                || content.contains("// Ejemplo básico para Dallas DS390")
                || content.contains("// Z80 example")
                || content.contains("// Rabbit 2000 example")
                || content.contains("// Game Boy SM83 example")
                || content.contains("// Ejemplo básico para Toshiba TLCS-90")
                || content.contains("// Ejemplo básico para STM8")
                || content.contains("// Ejemplo básico para HC08/S08")
                || content.contains("// Ejemplo básico para Padauk")
                || content.contains("// Ejemplo básico para MOS 6502")
                || content.contains("// Ejemplo básico para Fairchild F8")) {
            return true;
        }
        for (PortConfig p : getAllPorts()) {
            if (content.equals(p.defaultCCode)) return true;
            if (p.defaultAsmCode != null && content.equals(p.defaultAsmCode)) return true;
        }
        return false;
    }
}
