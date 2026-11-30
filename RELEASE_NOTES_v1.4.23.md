# C PIC Compiler v1.4.23 (versionCode 43) — Compra segura fuera de Play

Fecha / Date: 30 de noviembre de 2026 / November 30, 2026

## Español

### Resumen
Se bloquea el flujo de compra cuando la app no fue instalada desde Google
Play. En APK sideloaded (ADB, GitHub, etc.) Play Billing puede devolver un
`PendingIntent` nulo y `ProxyBillingActivity.onCreate` lanzaba
`NullPointerException`, cerrando la app antes de poder capturarlo.

### Cambios
- `BillingManager.isPlayInstallAvailable()`: verifica el instalador
  (`com.android.vending`) y que Play Store esté habilitado.
- `launchPurchaseFlow()` no se ejecuta si la app no proviene de Google Play.
- El menú "Quitar Anuncios" muestra un aviso claro en ese caso.
- Sin cambios en el editor, compilador, emuladores ni herramientas.
- `versionCode`: 43. `versionName`: 1.4.23.

## English

### Overview
The purchase flow is now blocked when the app was not installed from Google
Play. On sideloaded APKs (ADB, GitHub, etc.) Play Billing can return a null
`PendingIntent`, and `ProxyBillingActivity.onCreate` threw
`NullPointerException`, crashing the app before it could be caught.

### Changes
- `BillingManager.isPlayInstallAvailable()`: checks the installer
  (`com.android.vending`) and that Play Store is enabled.
- `launchPurchaseFlow()` does not run when the app is not from Google Play.
- The "Remove Ads" menu shows a clear message in that case.
- No changes to the editor, compiler, emulators, or tools.
- `versionCode`: 43. `versionName`: 1.4.23.
