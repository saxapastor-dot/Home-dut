# Home Hub (domotica-hub-android)

Centro de control domótico para Android: WiZ, Tuya / Smart Life, Xiaomi, webhooks HTTP y MQTT en una sola app.
Kotlin · Jetpack Compose · Material 3 · MVVM · Room · EncryptedSharedPreferences.

## Descargar el APK
Cada push a `main` ejecuta `.github/workflows/build.yml`, pasa los tests y publica el APK en
**Releases** (y como artifact de la ejecución). Ábrelo desde el móvil y permite instalar apps desconocidas.

## Integraciones
| Ecosistema | Conexión | Funciones |
|---|---|---|
| Demo | Ninguna | 6 dispositivos virtuales |
| WiZ | UDP local 38899 | Descubrir, estado, encendido, brillo, RGB, blanco |
| Tuya / Smart Life | OpenAPI (nube), HMAC-SHA256 | Importar, estado, encendido, brillo, RGB, blanco |
| Xiaomi | miio local UDP 54321 | Encendido y brillo; color en modelos clásicos compatibles |
| HTTP | GET / POST | Acciones, brillo, color, estado opcional |
| MQTT | 3.1.1, QoS 0, sin TLS | Publicar comandos |

### Limitaciones
- El control **local** de Tuya no está implementado: Tuya funciona por la nube.
- Xiaomi: los modelos usan métodos distintos. En perfil MIoT se asume `siid=2` (`piid` 1 encendido, 2 brillo).
- El APK es de depuración.

## Arquitectura
- `control/`: interfaz `SmartDeviceController` y un adaptador por ecosistema.
- `net/`: protocolos (WiZ, miio, Tuya, MQTT).
- `data/`: Room, credenciales cifradas y `HomeRepository`.
- `backup/`: exportación e importación JSON.
- `ui/`: pantallas Compose y ViewModels.

Para añadir un ecosistema, implementa `SmartDeviceController` y regístralo en `HubApp`.

## Compilar en local
JDK 17 y Android SDK 34: `./gradlew assembleDebug`
