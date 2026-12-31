# Protocolo Local de WhatLocal — WL1 (v1)

Este documento describe el protocolo binario/JSON utilizado por WhatLocal para descubrir dispositivos, autenticar conexiones y transmitir mensajes, archivos, audio y vídeo directamente en red local sin servidores centrales. Está diseñado para que futuros clientes de **Windows** y **Linux** puedan interoperar con Android.

---

## 1. Descubrimiento en red local (mDNS / DNS-SD)

- **Tipo de servicio**: `_whatlocal._tcp.`
- **Nombre de instancia**: `WhatLocal-<primeros 6 caracteres del deviceId>`
- **Puerto**: Puerto TCP TLS de escucha (por defecto `45454`).
- **Registros TXT**:
  - `id`: UUID del dispositivo (UTF-8).
  - `name`: Nombre visible del dispositivo (máx. 32 bytes).
  - `fp`: Primeros 16 caracteres hexadecimales de la huella SHA-256 del certificado X.509.

---

## 2. Transporte y seguridad

- **Transporte**: TCP con **TLS 1.2 o TLS 1.3** obligatorio (sin tráfico en texto plano).
- **Identidad**: Certificado X.509v3 autofirmado (`ECDSA P-256`, `SHA256withECDSA`).
- **Autenticación**:
  - No se utiliza una CA externa.
  - En el primer emparejamiento, ambos extremos verifican la huella SHA-256 del certificado (por código QR, código temporal o confirmación manual).
  - En reconexiones posteriores, se aplica **certificate fingerprint pinning**: si la huella del certificado cambia, la conexión se rechaza.

---

## 3. Formato de tramas (Framing)

Cada mensaje en el flujo TLS usa un encabezado fijo de 5 bytes:

```
+---------------+----------------------+---------------------------+
| frameType (1) | payloadLength (4 BE) | payload (N bytes)         |
+---------------+----------------------+---------------------------+
```

- `frameType = 0x01`: **JSON de control / mensajería** (UTF-8, máx. 2 MB).
- `frameType = 0x02`: **Bloque binario de archivo**:
  `[4B idLen BE][idLen bytes attachmentId UTF-8][8B offset BE][bytes del bloque]`
- `frameType = 0x03`: **Audio PCM en tiempo real** (16 kHz, mono, 16-bit LE):
  `[4B seq BE][4B callIdLen BE][callIdLen bytes callId UTF-8][bytes PCM]`
- `frameType = 0x04`: **Fotograma de vídeo JPEG**:
  `[4B seq BE][4B rotationDegrees BE][4B callIdLen BE][callIdLen bytes callId UTF-8][bytes JPEG]`

---

## 4. Estructura del sobre JSON (`0x01`)

```json
{
  "v": 1,
  "type": "CHAT_TEXT",
  "id": "uuid-del-mensaje",
  "senderId": "uuid-del-dispositivo-emisor",
  "senderName": "Mi Dispositivo",
  "ts": 1735689600000,
  "payload": {
    "text": "Hola desde la red local"
  }
}
```

### Tipos de mensaje (`type`)

| Tipo | Dirección | Descripción / Payload |
|------|-----------|------------------------|
| `HELLO` | Ambos | Primer mensaje obligatorio tras el handshake TLS (`port`, `fp`, `code` opcional). |
| `PAIR_REQUEST` | Cliente → Servidor | Solicita emparejamiento (`port`, `code`, `fp`). |
| `PAIR_ACCEPT` | Servidor → Cliente | Aprueba emparejamiento (`port`, `fp`). |
| `PAIR_REJECT` | Servidor → Cliente | Rechaza emparejamiento. |
| `PING` / `PONG` | Ambos | Comprobación de vida de la sesión. |
| `CHAT_TEXT` | Ambos | Mensaje individual (`text`, `replyToId?`, `replyPreview?`). |
| `CHAT_ACK` | Ambos | Acuse de entrega/lectura (`messageId`, `status`). |
| `CHAT_REACTION` | Ambos | Reacción con emoji (`messageId`, `emoji`). |
| `CHAT_DELETE` | Ambos | Elimina un mensaje propio (`messageId`). |
| `GROUP_CREATE` | Ambos | Crea grupo local (`groupId`, `name`, `memberIds[]`, `memberNames[]`). |
| `GROUP_UPDATE` | Ambos | Actualiza participantes o nombre del grupo. |
| `GROUP_TEXT` | Ambos | Mensaje en grupo (`groupId`, `text`, `replyToId?`, `replyPreview?`). |
| `FILE_OFFER` | Ambos | Oferta de archivo (`attachmentId`, `conversationId`, `isGroup`, `fileName`, `mimeType`, `sizeBytes`, `sha256`, `isApk`). |
| `FILE_ACCEPT` | Ambos | Autoriza inicio de envío binario `0x02` (`attachmentId`). |
| `FILE_REJECT` | Ambos | Rechaza archivo entrante (`attachmentId`). |
| `FILE_COMPLETE` | Ambos | Finaliza transferencia (`attachmentId`, `sizeBytes`, `sha256`). |
| `FILE_CANCEL` | Ambos | Cancela transferencia activa (`attachmentId`). |
| `CALL_OFFER` | Ambos | Inicia llamada (`callId`, `isVideo`). |
| `CALL_RINGING` | Ambos | Notifica que está sonando (`callId`). |
| `CALL_ACCEPT` | Ambos | Acepta la llamada (`callId`). |
| `CALL_REJECT` | Ambos | Rechaza o informa ocupado (`callId`, `reason?`). |
| `CALL_END` | Ambos | Finaliza la llamada (`callId`). |
| `CALL_MEDIA_STATE` | Ambos | Actualiza silencio/cámara (`callId`, `muted`, `video`). |

---

## 5. Código QR de emparejamiento

El contenido del código QR es un objeto JSON compacto:

```json
{
  "wl": 1,
  "id": "uuid-del-dispositivo",
  "name": "Nombre visible",
  "ip": "192.168.1.45",
  "port": 45454,
  "fp": "AA:BB:CC:...",
  "code": "AB12CD"
}
```

El cliente que escanea el QR se conecta a `ip:port` por TLS y valida que la huella real del certificado coincida exactamente con `fp` antes de enviar `HELLO` y `PAIR_REQUEST`.
