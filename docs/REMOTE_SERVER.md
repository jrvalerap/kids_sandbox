# Servidor de PetPal en otra máquina con Cloudflare Tunnel

Guía autocontenida para arrancar el backend (`server/`) en una máquina Windows distinta del PC de desarrollo (p. ej. 192.168.0.14, por Escritorio remoto) y exponerlo a internet con un **túnel rápido de Cloudflare**. Sirve para una persona o para cualquier asistente de IA que trabaje en esa máquina (Claude Code, Codex, ChatGPT…).

## Reglas (obligatorias)

- **Claves de IA** (OpenAI, Anthropic): solo en la memoria del proceso del servidor. Nunca en archivos, en el repositorio, en logs, en chats ni en el historial de la consola. Las escribe la persona en un aviso oculto.
- **`APP_TOKEN`**: lo genera el script y lo muestra una sola vez. No pegarlo en chats ni en tickets; solo en `local.properties` del PC de desarrollo, que no se sube al repositorio.
- **Logs**: nunca con contenido de las conversaciones (el público son niños).
- **Descargas**: `cloudflared` solo de la fuente oficial de Cloudflare (<https://github.com/cloudflare/cloudflared/releases>). No instalar nada más sin el OK de la persona.
- No subir al repositorio `local.properties`, claves ni `.env`.
- Política de la empresa: no usar la palabra "project"/"proyecto" en textos.
- Exponer un servicio desde la red corporativa requiere aprobación de IT/seguridad (it.support@smartmatic.com; incidentes a security@smartmatic.com). Ya se confirmó para esta máquina el 29 de noviembre de 2026.

## Requisitos en la máquina servidor

- Windows con PowerShell 5.1 o 7.
- **JDK 17** (Gradle 8.13 no funciona con versiones más nuevas). `JAVA_HOME` apuntando a él, o instalado en `C:\Program Files\Java\jdk-17*`.
- Salida a internet hacia Cloudflare (puerto 443). No hace falta abrir puertos de entrada.
- El puerto 8080 libre.

## 1. Copiar el repositorio

Una de estas opciones:

- `git clone https://github.com/jrvalerap/kids_sandbox.git` y `git checkout <rama>` (solo si la rama está subida).
- El zip `deploy/petpal-server.zip` del repositorio (o uno nuevo con `git archive -o deploy/petpal-server.zip HEAD`; no lleva archivos locales ni claves), copiado por Escritorio remoto y descomprimido:

  ```powershell
  Expand-Archive .\petpal-server.zip -DestinationPath C:\petpal
  cd C:\petpal
  ```

## 2. Arrancar servidor y túnel

Desde la raíz del repositorio:

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\remote-server.ps1 -Brains openai -OpenAiModel <modelo> -InstallCloudflared
```

- `-InstallCloudflared` descarga `cloudflared` de la página oficial a `%LOCALAPPDATA%\petpal\cloudflared.exe` y comprueba que esté firmado por Cloudflare. Si ya lo tienes, usa `-Cloudflared <ruta>` o ponlo en el PATH.
- Otros cerebros: `-Brains claude`, `-Brains claude,openai`, `-Brains local -LocalModel <tag de Ollama>`.

Qué hace el script:

1. Comprueba JDK 17 y `cloudflared`.
2. Define `JAVA_TOOL_OPTIONS=-Djdk.net.unixdomain.tmpdir=%USERPROFILE%\.gradle` (sin esto Gradle falla en Windows con "Unable to establish loopback connection").
3. Genera un `APP_TOKEN` aleatorio de 32 bytes y lo muestra **una vez**. Cópialo y pulsa Enter.
4. Abre **otra ventana** con `scripts\dev-server.ps1`, que pide las claves de IA de forma oculta. Esa ventana hereda `APP_TOKEN`, `TRUST_PROXY=true` y `HOST=127.0.0.1`.
5. Espera a que responda `http://localhost:8080/health` (la primera vez Gradle compila y tarda unos minutos).
6. Arranca `cloudflared tunnel --url http://localhost:8080` y muestra la URL pública `https://<algo>.trycloudflare.com`, comprobando `/health` a través de ella.

La URL **cambia cada vez** que se reinicia el túnel.

## 3. Apuntar la app (en el PC de desarrollo)

En `local.properties` (en la raíz del repositorio; no se sube):

```properties
petpal.backendUrl=https://<algo>.trycloudflare.com
petpal.appToken=<token que mostró el script>
```

Luego recompilar e instalar:

```powershell
.\gradlew.bat :composeApp:assembleDebug
adb install -r composeApp\build\outputs\apk\debug\composeApp-debug.apk
```

Con el túnel ya no hace falta `adb reverse`.

## 4. Comprobar

```powershell
curl.exe https://<algo>.trycloudflare.com/health
```

Debe responder `{"status":"ok","brains":[...]}`. Una petición a `/v1/chat` sin el token correcto debe dar `401`.

## 5. Parar todo

- Ctrl+C en la ventana del túnel: la URL deja de funcionar al momento.
- Ctrl+C en la ventana del servidor (o cerrarla).
- Si algo queda abierto: `Get-Process cloudflared | Stop-Process`.

## Problemas frecuentes

| Síntoma | Causa probable |
|---|---|
| `TRUST_PROXY está activo: APP_TOKEN es obligatorio…` | Falta el token, es `dev-token` o es corto. Usa el script, que lo genera. |
| `El puerto 8080 ya está en uso` | Otro servidor de PetPal abierto. Ciérralo. |
| `/health` no responde en local | Mira la ventana del servidor: clave o modelo incorrectos (`Error del proveedor brain=…`) o fallo de compilación. |
| `cloudflared no dio una URL` | La red bloquea la salida hacia Cloudflare. Mira `%TEMP%\petpal-tunnel\cloudflared.err.log`. |
| La app da error de conexión | URL o token mal copiados en `local.properties`, o el túnel se reinició y la URL cambió. |

## Cómo funciona por dentro

- `TRUST_PROXY=true`: el límite de peticiones identifica al cliente por `CF-Connecting-IP` (o la última entrada de `X-Forwarded-For`) en vez de por la IP de la conexión, que detrás del túnel siempre es localhost. Ver `server/.../ClientIp.kt`.
- Con `TRUST_PROXY` activo, el servidor exige un `APP_TOKEN` de al menos 32 caracteres y distinto de `dev-token`, o no arranca.
- `HOST=127.0.0.1`: el servidor solo escucha en la propia máquina, así que nadie de la red local puede llegar a él sin pasar por el túnel (ni falsear esas cabeceras).
- Todas las variables están en [server/README.md](../server/README.md).
