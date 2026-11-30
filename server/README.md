# PetPal server

Backend de PetPal: recibe el historial de la conversación y responde en streaming (NDJSON) con la voz de Pipo. Puede usar **varios cerebros** (proveedores de IA): Claude y OpenAI hoy, con respaldo automático entre ellos.

## Cómo ejecutarlo

Desde la raíz del repositorio, en PowerShell (cada persona define sus propias claves; no se guardan en el repositorio).

Solo Claude (por defecto):

```powershell
$env:ANTHROPIC_API_KEY = "<tu clave>"
$env:APP_TOKEN = "<un token largo y aleatorio>"
.\gradlew.bat :server:run
```

Solo OpenAI:

```powershell
$env:PET_BRAINS = "openai"
$env:OPENAI_API_KEY = "<tu clave>"
$env:OPENAI_MODEL = "<modelo de OpenAI>"
.\gradlew.bat :server:run
```

Los dos, Claude como principal y OpenAI como respaldo:

```powershell
$env:PET_BRAINS = "claude,openai"
.\gradlew.bat :server:run
```

## Varios cerebros

- `PET_BRAINS` es una lista ordenada: el primero es el principal y el resto son respaldos.
- **Respaldo seguro**: si un cerebro falla por un problema del proveedor (límite de peticiones, error del servicio o de red) **antes de decir nada**, se prueba el siguiente. Si ya empezó a responder, el error llega a la app tal cual, para no mezclar dos respuestas.
- Un cerebro sin su clave o sin modelo se deshabilita con un aviso en el log. Si no queda ninguno, el servidor no arranca.
- La app puede pedir un cerebro concreto con el campo opcional `brain` de `ChatRequest` (`"claude"`, `"openai"`). Solo se respeta si está habilitado; los demás siguen como respaldo.
- Todos los cerebros comparten la misma personalidad (`Persona`), las mismas herramientas (`set_emotion`, `start_game`) y la misma validación (`ToolCalls`).
- **Añadir un proveedor**: implementar `PetBrainService` (ver `ClaudePetBrain` y `OpenAiPetBrain`) y registrarlo en `BrainFactory`.
- OpenAI usa la API Chat Completions del SDK oficial `com.openai:openai-java`.
- **`local`**: modelo gratuito en tu PC con Ollama (API compatible con OpenAI). Reutiliza `OpenAiPetBrain` apuntando a `LOCAL_LLM_URL`; la conversación no sale de tu red. Útil para desarrollo o como respaldo; con modelos abiertos conviene un filtro de contenido extra para niños.

Tests (no llaman a la API real):

```powershell
.\gradlew.bat :server:test
```

## Variables de entorno

| Variable | Por defecto | Uso |
|---|---|---|
| `PET_BRAINS` | `claude` | Cerebros habilitados, en orden de respaldo (`claude`, `openai`). |
| `ANTHROPIC_API_KEY` | (necesaria para `claude`) | La lee el SDK de Anthropic. Nunca se registra en logs. |
| `CLAUDE_MODEL` | `claude-opus-5-5` | Modelo de Claude (`PET_MODEL` se acepta por compatibilidad). |
| `OPENAI_API_KEY` | (necesaria para `openai`) | La lee el SDK de OpenAI. Nunca se registra en logs. |
| `OPENAI_MODEL` | (necesaria para `openai`) | Modelo de OpenAI. Sin valor por defecto a propósito: elígelo según la disponibilidad de tu cuenta. |
| `LOCAL_LLM_MODEL` | (necesaria para `local`) | Modelo local servido por Ollama u otro servidor compatible con la API de OpenAI (p. ej. el tag de Ollama). Sin clave. |
| `LOCAL_LLM_URL` | `http://localhost:11434/v1` | Dirección de ese servidor local. |
| `APP_TOKEN` | `dev-token` | Token bearer que debe enviar la app. Si falta, el servidor arranca en modo desarrollo y lo avisa en el log. |
| `RATE_LIMIT_PER_MINUTE` | `20` | Peticiones por minuto y por IP (token bucket en memoria). |
| `PORT` | `8080` | Puerto HTTP. |
| `HOST` | `0.0.0.0` | Interfaz de red. Detrás de un túnel, `127.0.0.1` (solo `cloudflared` llega al servidor). |
| `TRUST_PROXY` | `false` | `true` solo detrás de un proxy de confianza (Cloudflare Tunnel): el límite de peticiones usa `CF-Connecting-IP` o la última entrada de `X-Forwarded-For`. Exige `APP_TOKEN` de al menos 32 caracteres y distinto de `dev-token`; si no, el servidor no arranca. |

## Exponerlo a internet desde otra máquina (Cloudflare Tunnel)

Guía completa (también para asistentes de IA en la máquina remota): [docs/REMOTE_SERVER.md](../docs/REMOTE_SERVER.md).

Para pruebas con teléfonos fuera de la red local. `scripts/remote-server.ps1` se ejecuta **en la máquina que hará de servidor** (p. ej. por Escritorio remoto):

1. Copia el repositorio a esa máquina: `git clone`, o en el PC de desarrollo `git archive -o petpal-server.zip HEAD` y cópialo (no lleva `local.properties` ni claves).
2. Necesita JDK 17 y `cloudflared`, solo de la fuente oficial (<https://github.com/cloudflare/cloudflared/releases>). Con `-InstallCloudflared` el script lo descarga de ahí a `%LOCALAPPDATA%\petpal` y comprueba la firma de Cloudflare.
3. Ejecuta, por ejemplo: `.\scripts\remote-server.ps1 -Brains openai -OpenAiModel <modelo>`.
   - Genera un `APP_TOKEN` aleatorio (32 bytes) y lo muestra **una sola vez**; no se guarda en archivos ni en logs.
   - Abre otra ventana con `dev-server.ps1` (las claves de IA se escriben ahí, ocultas) con `TRUST_PROXY=true` y `HOST=127.0.0.1`.
   - Espera a `/health`, arranca `cloudflared tunnel --url http://localhost:8080` y muestra la URL `https://….trycloudflare.com` (cambia en cada arranque).
4. En el PC de desarrollo, en `local.properties` (no se sube): `petpal.backendUrl=<URL del túnel>` y `petpal.appToken=<token>`; recompila e instala el APK. Ya no hace falta `adb reverse`.
5. Para parar: Ctrl+C en la ventana del túnel y en la del servidor (o `Get-Process cloudflared | Stop-Process`).

El túnel rápido no tiene garantía de disponibilidad: es para pruebas. Antes de exponer algo desde la red corporativa, confirmar con IT/seguridad.

## Endpoints

- `GET /health` → `{"status":"ok","brains":["claude","openai"]}` (cerebros habilitados, en orden)
- `POST /v1/chat` con `Authorization: Bearer <APP_TOKEN>` y cuerpo `ChatRequest` (JSON, ver `protocol/`). Responde `application/x-ndjson`: una línea JSON por `ChatEvent` (`text`, `emotion`, `start_game`, `done`, `error`).
  - `400` entrada no válida, `401` token ausente o incorrecto, `413` cuerpo demasiado grande, `429` límite de peticiones.

Ejemplo rápido:

```powershell
curl.exe -N -H "Authorization: Bearer dev-token" -H "Content-Type: application/json" `
  -d '{\"history\":[{\"role\":\"user\",\"text\":\"Hola Pipo\"}],\"locale\":\"es-ES\"}' http://localhost:8080/v1/chat
```

## Idiomas y eventos de la app

- Pipo responde en el idioma del `locale` de la petición. Los textos que emite el propio servidor (errores, redirección tras un rechazo) están en `ServerTexts` (`es`, `en`; otros idiomas usan `en`).
- La app notifica resultados de juegos con un turno de usuario `[app_event] game=tic_tac_toe outcome=user_won` (`user_won`, `pet_won`, `draw`, `abandoned`). Si un turno lleva `[app_event]` sin cumplir exactamente ese formato, el servidor quita la etiqueta antes de enviarlo al modelo.

## Notas de seguridad

- El token de la app es un secreto compartido sencillo: en producción, usar HTTPS (detrás de un proxy o balanceador) y un `APP_TOKEN` largo y aleatorio. No es autenticación por usuario.
- El límite de peticiones es en memoria y por IP de conexión; detrás de un proxy todas las peticiones comparten IP, por eso existe `TRUST_PROXY` (ver la sección siguiente). No lo actives si el puerto es accesible sin pasar por el proxy: las cabeceras se podrían falsear.
- Validación de entrada: máximo 20 turnos (se conservan los últimos), 1000 caracteres por turno, último turno del usuario no vacío, `locale` BCP-47, nombre de usuario saneado.
- Los logs solo contienen tamaños, latencia y estado; nunca el contenido de la conversación ni cabeceras.
- Los errores devueltos al cliente son mensajes genéricos; nunca se filtra el texto de las excepciones.
- La personalidad de Pipo está pensada para público infantil, pero ningún filtro es perfecto: conviene supervisión de una persona adulta.
