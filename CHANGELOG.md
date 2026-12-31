# Changelog

## [1.0.0] - 2026-12-31

### Añadido
- Arquitectura nativa Kotlin + Jetpack Compose + Material 3 para Android 7.0+ (API 24).
- Identidad visual propia WhatLocal (tema oscuro predeterminado, morado eléctrico, fuentes locales Outfit / Plus Jakarta Sans / JetBrains Mono y logotipo adaptable).
- Cifrado TLS 1.2/1.3 local con certificados X.509v3 ECDSA P-256 autofirmados y huella SHA-256 fijada por contacto.
- Contenedor de identidad PKCS#12 sellado con Android Keystore (AES-256-GCM).
- Descubrimiento automático mDNS/DNS-SD (`_whatlocal._tcp.`).
- Emparejamiento por código QR real (generación y escaneo con CameraX + ZXing offline), código temporal de 6 caracteres e IP directa.
- Confirmación obligatoria de conexiones desconocidas y de archivos entrantes.
- Chats individuales y grupos locales con respuestas, copia, borrado, reacciones, búsqueda y estados de envío/entrega.
- Transferencia real de archivos por bloques con barra de progreso, velocidad, cancelación, reintento y verificación SHA-256.
- Advertencia de seguridad para archivos APK recibidos (nunca se instalan automáticamente).
- Llamadas de voz (PCM 16 kHz) y videollamadas locales (`CameraX` sobre TLS) con silencio, altavoz, cambio de cámara e historial.
- Gestión de contactos emparejados sin requerir número telefónico.
- Ajustes completos de apariencia, privacidad, notificaciones, visibilidad en LAN y gestión de almacenamiento.
- Documentación lista para GitHub (`README.md`, `PROTOCOL.md`, `LICENSE`, `CHANGELOG.md`).
