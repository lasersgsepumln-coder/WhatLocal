# WhatLocal

**WhatLocal** es una aplicación Android nativa de mensajería privada diseñada para funcionar **completamente sin Internet**, sin servidores centrales, sin cuentas y sin servicios en la nube.

Los dispositivos se descubren, se emparejan, chatean, crean grupos, comparten archivos y realizan llamadas de voz y vídeo directamente a través de la red local (Wi-Fi o punto de acceso móvil) mediante conexiones cifradas con **TLS 1.2/1.3**.

---

## Características principales

- **100 % local y privado**: Sin Firebase, sin Supabase, sin analíticas y sin servidores externos.
- **Descubrimiento y emparejamiento (4 métodos)**:
  - Detección automática en red local con **mDNS / DNS-SD** (`_whatlocal._tcp.`).
  - **Código QR real** (generación y escaneo con CameraX + ZXing offline) incluyendo huella TLS.
  - **Código temporal de emparejamiento** (6 caracteres con expiración de 10 minutos).
  - **Conexión directa por IP y puerto** sobre TLS.
- **Mensajería individual y grupal**:
  - Burbujas diferenciadas, hora, estados de envío/entrega, mensajes no leídos y búsqueda.
  - Responder mensajes, copiar, eliminar, compartir y reacciones con emojis.
  - Grupos locales con selección de dispositivos emparejados, imagen, estado de miembros y envío grupal.
- **Archivos y multimedia**:
  - Compatible con JPG, PNG, WEBP, GIF, MP4, MP3, WAV, PDF, ZIP, APK y cualquier documento mediante Photo Picker y Storage Access Framework (SAF).
  - Progreso real, velocidad de transferencia, cancelación, reintento y verificación de integridad **SHA-256**.
  - Los **APK recibidos nunca se instalan automáticamente**: muestran una advertencia de seguridad con huella SHA-256 y permiten abrir su ubicación para que el usuario decida.
- **Llamadas de voz y videollamadas locales**:
  - Audio PCM 16 kHz bidireccional (`AudioRecord`/`AudioTrack` con cancelación de eco y supresión de ruido cuando el hardware lo admite).
  - Videollamada con `CameraX` en streaming JPEG sobre el canal cifrado TLS local (sin depender de servidores STUN/TURN externos).
  - Controles de silencio, altavoz, cámara, cambio frontal/trasera, duración e historial.
- **Seguridad y almacenamiento local**:
  - Certificados X.509v3 ECDSA P-256 autofirmados generados en el dispositivo.
  - Clave privada protegida dentro de un contenedor PKCS#12 sellado con **Android Keystore (AES-256-GCM)**.
  - Verificación de huella TLS (**fingerprint pinning**) tras el emparejamiento.
  - Confirmación explícita para nuevas conexiones y recepción de archivos.
  - Persistencia estrictamente local con **Room (SQLite)** y **DataStore**. Copias de seguridad en la nube desactivadas (`allowBackup="false"`).
- **Personalización**:
  - Tema oscuro (predeterminado), claro y automático.
  - 5 colores de acento (Morado eléctrico por defecto).
  - Perfil local con nombre y avatar (sin número telefónico).

---

## Requisitos

- **Android 7.0 (API 24) o superior** (objetivo: API 37).
- Ambos dispositivos conectados a la misma red Wi-Fi local o punto de acceso móvil (hotspot).
- Permisos solicitados solo cuando se necesitan:
  - `CAMERA` (escaneo de QR y videollamadas).
  - `RECORD_AUDIO` (llamadas de voz y videollamadas).
  - `POST_NOTIFICATIONS` (Android 13+, si se habilitan notificaciones).
- No requiere permisos de almacenamiento amplio ni ubicación.

---

## Arquitectura del proyecto

```
app/src/main/java/com/example/
├── WhatLocalApp.kt                # Inicialización del contenedor DI manual
├── AppContainer.kt                # Dependencias compartidas
├── MainActivity.kt                # Actividad principal edge-to-edge
├── core/
│   ├── crypto/
│   │   ├── SelfSignedCertGenerator.kt  # Generador DER X.509v3 ECDSA P-256
│   │   └── CryptoIdentityManager.kt    # Keystore + TLS 1.2/1.3 + SHA-256 pinning
│   ├── network/
│   │   ├── ProtocolModels.kt           # Envelopes y tramas WL1
│   │   ├── NetworkUtils.kt             # IPv4 local, saneamiento y SHA-256
│   │   ├── NsdDiscoveryManager.kt      # Descubrimiento mDNS/DNS-SD
│   │   ├── PeerNetworkManager.kt       # Servidor/cliente SSLSocket multiplexado
│   │   └── FileTransferManager.kt      # Transferencias por bloques y seguridad APK
│   ├── call/
│   │   └── CallEngine.kt               # Audio PCM + vídeo CameraX sobre TLS
│   ├── qr/
│   │   └── QrCodeUtil.kt               # ZXing offline (generación y escaneo)
│   └── util/
│       └── LocalNotificationHelper.kt  # Canales de notificaciones locales
├── data/
│   ├── db/                             # Entidades Room, DAOs y WhatLocalDatabase
│   ├── prefs/                          # DataStore Preferences
│   └── repository/                     # WhatLocalRepository y uso de almacenamiento
└── ui/
    ├── MainViewModel.kt                # Coordinación reactiva con StateFlow
    ├── theme/                          # Color, Type (fuentes locales), Theme
    ├── components/                     # Logotipo original, avatares y badges
    ├── navigation/                     # WhatLocalNavHost y diálogos de seguridad
    └── screens/                        # Chats, ChatDetail, Connect, Calls, ActiveCall,
                                        # Contacts, GroupScreens, FilesHistory, Settings
```

---

## Compilación e instalación

```bash
# Clonar el repositorio
git clone https://github.com/TU_USUARIO/WhatLocal.git
cd WhatLocal

# Compilar APK de depuración
./gradlew assembleDebug

# Ruta del APK generado:
# app/build/outputs/apk/debug/app-debug.apk
```

Para instalar en un dispositivo físico mediante ADB:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Subir y publicar el APK rápido (sin crear keystore)

El repositorio incluye el flujo automático [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml):

1. Sube este proyecto a tu repositorio de GitHub.
2. En GitHub, ve a **Actions → Build & Publish APK (Sin Keystore) → Run workflow** (o crea un tag como `v1.0.0`).
3. El flujo genera una clave de depuración temporal solo durante la compilación (no tienes que crear ni guardar ninguna keystore), compila el APK y lo sube automáticamente como **Artifact** (`WhatLocal-APK`) y en **Releases** listo para descargar e instalar.

---

## Protocolo local (Windows / Linux)

Consulta [PROTOCOL.md](PROTOCOL.md) para implementar clientes compatibles en Windows, Linux u otras plataformas usando el mismo formato de tramas `WL1` sobre TLS.

---

## Capturas de pantalla

> Agrega aquí capturas de pantalla reales tomadas en tus dispositivos Android antes de publicar la versión final.

---

## Notas honestas sobre alcance técnico

- Las llamadas de voz y vídeo utilizan **streaming cifrado directo sobre TLS local** (`AudioRecord`/`AudioTrack` + `CameraX`) en lugar de `libwebrtc`, lo que mantiene el APK ligero, evita dependencias externas de señalización/STUN/TURN y facilita la interoperabilidad con futuros clientes de escritorio.
- La compatibilidad de hardware con `AcousticEchoCanceler` y `NoiseSuppressor` depende de cada dispositivo Android.
- Este proyecto está preparado para subirse a GitHub, pero **no ha sido publicado automáticamente** en ningún repositorio remoto.

---

## Licencia

Distribuido bajo licencia [MIT](LICENSE).
