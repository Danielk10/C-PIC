# Guía de Publicación Automatizada en Google Play Store 🚀

Esta guía detalla los pasos para compilar, firmar y publicar automáticamente nuevas versiones de **C PIC Compiler** (`com.diamon.ptc`) en la Google Play Store mediante la API oficial de Google Play Developer.

---

## 🛠 Requisitos Previos

1. **Dependencias de Python**:
   ```bash
   pip install google-api-python-client google-auth-httplib2 google-auth-oauthlib
   ```

2. **Credenciales de Servicio (JSON)**:
   - Archivo de cuenta de servicio de Google Cloud Console con permisos de publicación en Google Play Console:
     `/ruta/a/tu/google-play-api.json`

3. **Clave de Firma (Keystore)**:
   - Archivo: `/ruta/a/tu/keystore.jks`
   - Configurado automáticamente vía `keystore.properties` (excluido en `.gitignore`).

---

## Preparar las distribuciones firmadas

```bash
bash tools/build_distributions.sh
```

En `/tmp/c-pic-compiler/distributions/`, el script verifica y separa `play-4abi.aab` para Google Play y `github-5abi.apk` y `github-5abi.aab` para GitHub.

## Validar antes de enviar a producción

Conserva únicamente [la nota de la versión vigente](RELEASE_NOTES_v1.4.28.md). El script toma las viñetas en español e inglés de la sección Google Play y comprueba el código de versión del AAB. Para GitHub usa la sección GitHub Releases del mismo archivo.

Comprueba la versión en producción y la firma. Usa el validador con la cuenta de servicio local.

```bash
python3 upload_play_store.py \
  --package_name com.diamon.ptc \
  --aab_path /tmp/c-pic-compiler/distributions/play-4abi.aab \
  --service_account_json /ruta/a/tu/google-play-api.json \
  --track production --dry-run
```

Esta validación descarta la edición. Tras validar el paquete, y solo con autorización expresa, repite el comando sin `--dry-run` para enviarlo a producción.

## 📋 Parámetros del Script `upload_play_store.py`

| Parámetro | Obligatorio | Descripción | Ejemplo |
| :--- | :---: | :--- | :--- |
| `--package_name` | Sí | Nombre del paquete de la aplicación | `com.diamon.ptc` |
| `--aab_path` | Sí | Ruta al bundle compilado `.aab` | `/tmp/c-pic-compiler/distributions/play-4abi.aab` |
| `--service_account_json` | Sí | Ruta a la clave JSON de la cuenta de servicio | `/ruta/a/tu/google-play-api.json` |
| `--dry-run` | No | Validar y descartar la edición | `--dry-run` |
| `--track` | No | Canal de distribución (`production`, `beta`, `internal`) | `production` (por defecto) |
| `--release_notes` | No | Notas de versión en español (`es-419` y `es-ES`) | `"- Correcciones de estabilidad."` |
| `--release_notes_en` | No | Notas de versión en inglés (`en-US`) | `"- Stability fixes."` |

---

## 🧹 Paso 3: Limpieza posterior

Una vez concluida la publicación, puedes limpiar los archivos generados en `/tmp`:

```bash
rm -rf /tmp/c-pic-compiler/outputs/
```
