# DESPERTAR — Game Turbo Universal para Android

**Eslogan:** `AWAKEN YOUR POWER.`  
**Paquete:** `com.despertar.gameturbo`  
**Compatibilidad:** Android 10 (API 29) hasta Android 16 (API 36), `targetSdk 35`  
**APK firmado (R8, 2.8 MB):** [`DESPERTAR-v1.0.0-release.apk`](https://raw.githubusercontent.com/launcheripone-droid/DESPERTAR-Game-Turbo/main/releases/DESPERTAR-v1.0.0-release.apk)

## Descarga directa (Android / HONOR 400 Lite)

- **Descarga inmediata (sin iniciar sesión):** https://raw.githubusercontent.com/launcheripone-droid/DESPERTAR-Game-Turbo/main/releases/DESPERTAR-v1.0.0-release.apk
- **Página del archivo en GitHub:** https://github.com/launcheripone-droid/DESPERTAR-Game-Turbo/blob/main/releases/DESPERTAR-v1.0.0-release.apk
- **SHA-256:** `d9232cc14f1686c01999b103f818db8f3c035ad4e0f91ecc5b3c9459e8c9d2a1`

DESPERTAR es un **centro de control gamer flotante universal** en Kotlin (no es despertador, alarma, reloj ni launcher).

## Arquitectura Modular

```
app/src/main/java/com/despertar/gameturbo/
├── DespertarApp.kt                     # Canales de notificación y preferencias
├── data/
│   ├── Models.kt                       # Modelos de telemetría, perfiles y compatibilidad
│   └── DespertarPrefs.kt               # Persistencia local + CRUD JSON de perfiles
├── core/
│   ├── CompatibilityDetector.kt        # Detección OEM (MagicOS, HiOS, HyperOS, One UI, etc.)
│   ├── TelemetryEngine.kt              # RAM, batería, temp., thermalStatus, TCP ping y FPS honestos
│   ├── PerformanceController.kt        # OPTIMIZAR AHORA con acciones reales permitidas
│   ├── SensitivityController.kt        # Respuesta táctil del dispositivo (NO juegos específicos)
│   ├── FocusModeController.kt          # No Molestar real y restauración de estado
│   ├── QuickToolsController.kt         # Brillo, rotación, volúmenes y accesos directos
│   ├── PopupWindowManager.kt           # Apps instaladas + Freeform + fallback Mini-Ventana
│   └── ProfileApplier.kt               # Aplicación real de perfiles gamer con reporte honesto
├── service/
│   ├── DespertarOverlayService.kt      # Barra lateral flotante, orbe, monitor, touch lock y mini-ventanas
│   ├── ScreenRecordService.kt          # Grabación MP4 y captura PNG vía MediaProjection
│   ├── DespertarAccessibilityService.kt# Captura rápida opcional (Android 11+)
│   └── DespertarNotificationListener.kt# Conteo/gestión de distracciones en Concentración
├── ui/
│   ├── MainActivity.kt                 # Panel completo con las 8 categorías independientes
│   ├── OverlaySubpanelBuilder.kt       # Subpaneles funcionales dentro de la barra flotante
│   ├── MediaProjectionRequestActivity.kt
│   └── views/
│       ├── DespertarLogoView.kt
│       ├── CyberFrameLayout.kt
│       ├── VerticalSensitivitySlider.kt# Deslizador vertical real para Sensibilidad Y
│       └── TouchTestPadView.kt         # Prueba táctil real ΔX, ΔY y velocidad
└── util/
    └── MediaSaveHelper.kt              # Guardado real en MediaStore (Pictures / Movies)
```

## Transparencia técnica (sin funciones falsas)

- **FPS:** Nunca se inventan ni se sustituyen por los `Hz` de la pantalla. Se muestra `N/D` cuando Android estándar bloquea la lectura GPU entre apps, y los `Hz` se muestran etiquetados aparte.
- **Sensibilidad X / Y:** Exclusivo del dispositivo (sin sensibilidades de juegos). Cuando se otorga `WRITE_SETTINGS`, se ajusta `Settings.System.POINTER_SPEED` (-7 a +7). La sensibilidad física independiente del digitalizador X/Y requiere API del fabricante o root y se indica claramente.
- **Optimizar ahora:** Ejecuta únicamente `killBackgroundProcesses`, limpieza de caché propia de DESPERTAR y recolección de memoria interna (`System.gc()`), sin afirmar overclocking del procesador.
- **Ventanas emergentes:** Solicita ventana libre nativa (`WINDOWING_MODE_FREEFORM`) cuando es compatible, y además ofrece **Mini-Ventanas flotantes DESPERTAR** (mover, redimensionar, minimizar, maximizar y cerrar) funcionales en cualquier teléfono Android.

## Compilación

```bash
gradle --no-daemon assembleRelease
```

El APK firmado de producción se genera en `app/build/outputs/apk/release/app-release.apk` (copiado a `DESPERTAR-v1.0.0-release.apk`) utilizando el keystore `keystore/despertar-release.jks`.
