# Cambios hechos a OidoBT

## 1. Altavoz bloqueado, solo Bluetooth
- `AppPreferencesRepository.setOnlyWhenBluetoothConnected()` ahora **ignora el parámetro** y siempre
  guarda/devuelve `true`. No hay forma de activar el altavoz desde ningún lado de la app.
- Se quitaron los switches de "Notificaciones en altavoz" y "Solo con audífonos Bluetooth" de
  `HomeScreen.kt` y `SettingsScreen.kt`. Quedó un aviso fijo, no interactivo.

## 2. Reenvío a un correo específico
- Nuevos ajustes: activar/desactivar reenvío, y correo de destino (pantalla Ajustes, protegida
  por contraseña — ver punto 4).
- Las credenciales del correo **remitente** (SMTP) se guardan **cifradas** con Android Keystore
  (`SecureCredentialStore.kt`), nunca en texto plano ni junto a las demás preferencias.
- `EmailForwarder.kt` envía un correo por cada mensaje, nota de voz o llamada detectada, con
  remitente/hora/texto. No bloquea ni retrasa la lectura por voz (corre en paralelo).

### Cómo configurar el correo remitente con Gmail
1. Crea o usa una cuenta de Gmail dedicada para esto (recomendado, no tu cuenta principal).
2. Activa la verificación en dos pasos en esa cuenta (obligatorio para el siguiente paso).
3. Ve a https://myaccount.google.com/apppasswords y genera una "contraseña de aplicación".
4. En la app, pestaña Ajustes → "Reenviar a un correo": pon el correo remitente y pega ahí esa
   contraseña de aplicación (no la contraseña normal de la cuenta). Servidor: `smtp.gmail.com`,
   puerto `587`.
5. Pon el correo de destino (adonde quieres que lleguen los avisos) y activa el interruptor.

Si usas otro proveedor (Outlook, Zoho, tu propio dominio), cambia solo el servidor/puerto SMTP;
el resto funciona igual.

## 3. Ocultar la notificación de WhatsApp tras leerla
- Nuevo interruptor en Ajustes: "Ocultar notificación de WhatsApp tras leerla". Al activarlo, la
  app quita la notificación de la barra y la pantalla de bloqueo una vez que ya la procesó.
- **Límite real e importante**: ninguna app de terceros puede evitar el aviso emergente
  ("heads-up", el que aparece unos segundos arriba de la pantalla) de otra app — eso solo lo
  controla el dueño del teléfono desde Ajustes de Android. Para quitarlo:
  **Ajustes de Android → Apps → WhatsApp → Notificaciones → (el canal que uses) → desactivar
  "Mostrar como ventana emergente" / bajar la importancia a "Silenciosa"**.
  Es un paso manual, de sistema, visible para quien tenga el teléfono en la mano.

## 4. Contraseña para entrar a Ajustes
- Pantalla de Ajustes protegida por una contraseña local (hash SHA-256 con salt, nunca texto
  plano) guardada en el propio dispositivo — no es una cuenta en línea.
- La primera vez no hay contraseña: hay que ponerla desde dentro de Ajustes ("Contraseña de
  Ajustes" → "Poner contraseña"). Una vez puesta, hay que escribirla cada vez que se entra a esa
  pestaña (se vuelve a pedir al salir y reentrar).
- Se puede cambiar o quitar desde la misma tarjeta.

## Dependencias nuevas (ya agregadas a build.gradle.kts / libs.versions.toml)
- `androidx.security:security-crypto:1.1.0` (credenciales SMTP cifradas)
- `com.sun.mail:android-mail:1.6.7` + `com.sun.mail:android-activation:1.6.7` (envío SMTP)

Compílalo en Android Studio con **Build → Make Project** y revisa que sincronice Gradle (necesita
descargar las dos dependencias nuevas, así que hace falta internet la primera vez).

## 5. Reenvío por WhatsApp (API de Whatabot) — reemplazo del correo
Como Gmail pedía verificación en 2 pasos y contraseña de aplicación (y esa cuenta no la tenía
activada), se agregó una alternativa: enviar los avisos como mensajes de WhatsApp usando la API
de **Whatabot** (`https://whatabot.io`), un servicio externo (no de Google ni de Anthropic).

- Nueva tarjeta en Ajustes: **"Reenviar por WhatsApp (Whatabot)"** — número de destino + ApiKey.
- La ApiKey se guarda cifrada en el mismo almacén seguro que ya se usaba para el correo.
- Implementado exactamente como se pidió: `POST` a
  `https://api.whatabot.io/Whatsapp/RequestSendMessage` con `{"ApiKey","Phone","Text"}` en el
  cuerpo, mensajes partidos en bloques de máx. 200 caracteres con 3.5s de espera entre partes,
  timeout de 7.5s, y reintentos (hasta 3, cada 4s) solo para 429/502/503 o timeout — 401/403 no
  reintenta (ApiKey inválida).
- No se agregó ninguna librería nueva (se usa `HttpURLConnection` + `org.json`, ya incluidas en
  Android) para no arriesgar otro fallo de compilación como el de la vez pasada.
- El correo (SMTP) se dejó funcionando también, por si luego consigues el app-password de Gmail;
  puedes activar los dos reenvíos a la vez, o solo uno.

**Nota de responsabilidad:** Whatabot es un servicio de terceros ajeno a esta app. Confirma tú
mismo que es un proveedor en el que confías antes de pegar tu ApiKey. Enviar WhatsApp por APIs
no oficiales puede ir contra los Términos de Servicio de WhatsApp.

## Nota sobre uso responsable
Esta app queda instalada con acceso a notificaciones (permiso que el dueño del teléfono debe
conceder a mano en Ajustes de Android) y, si configuras el reenvío, copia el contenido de tus
chats de WhatsApp a un correo externo. Úsalo solo en un teléfono tuyo y con tu propio
consentimiento informado; reenviar o interceptar mensajes de otra persona sin que lo sepa y
autorice puede ser ilegal según el lugar donde vivas.
