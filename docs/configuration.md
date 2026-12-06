# Configuración de TRAZO Android

La aplicación Android está en este repositorio. La API y el panel de administración Angular están en [jl-hita/Trazo](https://github.com/jl-hita/Trazo).

Esta guía cubre las propiedades de compilación disponibles actualmente, Google Sign-In, entornos de desarrollo y generación de APK/AAB. No contiene secretos reales.

## 1. Requisitos

- Android Studio compatible con Android Gradle Plugin (AGP) 8.13.2.
- JDK 17.
- Android SDK 36.
- Gradle Wrapper del proyecto (preferido) o Gradle compatible con el wrapper.
- Una API TRAZO accesible desde el dispositivo/emulador.

Compilación de comprobación:

```bash
./gradlew --no-daemon :app:assembleDebug
```

En Windows:

```powershell
.\gradlew.bat --no-daemon :app:assembleDebug
```

## 2. Propiedades de configuración de la API

El módulo `app` admite estas propiedades Gradle. Las propiedades de API y OAuth se leen desde `~/.gradle/gradle.properties` o mediante `-Pnombre=valor` en la línea de comandos; las credenciales de firma release también pueden estar en `local.properties` o en variables de entorno. No pongas propiedades de aplicación en `gradle/wrapper/gradle-wrapper.properties`:

| Propiedad | Valor por defecto | Descripción |
|---|---|---|
| `apiScheme` | `http` | Esquema, normalmente `https` fuera del emulador local |
| `apiHost` | `10.0.2.2` | Hostname o IP del servidor |
| `apiPort` | `5001` | Puerto HTTP(S) |
| `apiBasePath` | `/` | Prefijo de ruta, si el servidor está configurado para ello |
| `apiBaseUrl` | — | URL completa; tiene prioridad sobre las propiedades anteriores |

Si la dirección de una compilación de depuración no es local (`10.0.2.2`, `localhost` o `127.0.0.1`), Gradle lo avisa en cada ejecución con una línea que empieza por `TRAZO:`. Pasa algo así en un equipo que tiene un host real en `~/.gradle/gradle.properties`: para probar contra una API local usa `-PapiBaseUrl=http://10.0.2.2:5001/`.
| `googleWebClientId` | cadena vacía | OAuth Client ID de tipo Web usado para solicitar ID tokens de Google |

La URL completa debe acabar en `/`. El endpoint release no tiene un valor real de producción por defecto: si no se configura, queda deliberadamente en `https://api.example.invalid/` para evitar publicar una aplicación apuntando por accidente al servidor de ejemplo.

### Opción recomendada: archivo local de propiedades Gradle

Puedes guardar los valores de desarrollo en `~/.gradle/gradle.properties` (Windows: `%USERPROFILE%\.gradle\gradle.properties`). Ese archivo es local a tu equipo y no se versiona con el repositorio.

Ejemplo para el servidor actual de TRAZO (`trazostrength.duckdns.org`):

```properties
apiBaseUrl=https://trazostrength.duckdns.org/
googleWebClientId=YOUR_WEB_CLIENT_ID.apps.googleusercontent.com
```

Para desarrollo local con emulador puedes dejar sin definir `apiBaseUrl` y usar el endpoint debug por defecto `http://10.0.2.2:5001/`.

Si prefieres configurar las partes por separado:

```properties
apiScheme=https
apiHost=trazostrength.duckdns.org
apiPort=443
apiBasePath=/
googleWebClientId=YOUR_WEB_CLIENT_ID.apps.googleusercontent.com
```

No añadas contraseñas de usuarios, claves JWT, secretos OAuth Web ni credenciales de servidor a este archivo. El Client ID OAuth público no es un secreto.

### Opción por línea de comandos

Las propiedades también se pueden pasar en cada compilación:

```bash
./gradlew --no-daemon :app:assembleDebug \
  -PapiBaseUrl=https://trazostrength.duckdns.org/ \
  -PgoogleWebClientId=YOUR_WEB_CLIENT_ID.apps.googleusercontent.com
```

O de forma separada:

```bash
./gradlew --no-daemon :app:assembleDebug \
  -PapiScheme=https \
  -PapiHost=trazostrength.duckdns.org \
  -PapiPort=443 \
  -PgoogleWebClientId=YOUR_WEB_CLIENT_ID.apps.googleusercontent.com
```

Si el servidor usa un puerto HTTPS no estándar, cambia `apiPort` o incluye el puerto en `apiBaseUrl`, por ejemplo `https://trazo.example.net:8443/`.

## 3. Emulador, dispositivo físico y producción

### Emulador Android

El valor debug predeterminado es:

```text
http://10.0.2.2:5001/
```

`10.0.2.2` es la dirección especial que permite al emulador Android acceder al host donde se ejecuta el emulador. La API local debe escuchar en un puerto accesible desde el host/emulador; el perfil Development del backend usa HTTP 5001.

### Dispositivo físico en la red local

Usa la IP LAN del servidor de desarrollo, no `10.0.2.2`:

```bash
./gradlew --no-daemon :app:assembleDebug \
  -PapiBaseUrl=http://192.168.1.20:5001/
```

Sustituye la IP por la dirección LAN real. HTTP sin cifrar está permitido solo en builds debug. No expongas el puerto 5001 a Internet.

### Producción / pruebas externas

Una vez que DuckDNS, Nginx y TLS estén configurados:

```bash
./gradlew --no-daemon :app:assembleRelease \
  -PapiBaseUrl=https://trazostrength.duckdns.org/ \
  -PgoogleWebClientId=YOUR_WEB_CLIENT_ID.apps.googleusercontent.com
```

Las builds release requieren HTTPS. Con el diseño de proxy inverso previsto, Android conecta al puerto público 443 y Nginx reenvía internamente a `127.0.0.1:5001`. No pongas `:5001` en la URL pública ni abras ese puerto en el router.

Un prefijo como `/trazo-api/` solo funcionará si el backend ASP.NET Core y Nginx se configuran expresamente para PathBase y proxy de prefijo. No lo uses con el hostname dedicado previsto.

## 4. Google Sign-In

Se necesitan dos clientes OAuth en Google Cloud Console:

1. **Web application OAuth Client ID**: se utiliza como audiencia para obtener el ID token que valida la API. Configura el ID en `googleWebClientId` durante la compilación Android y en el backend como `Authentication__Google__ClientId`.
2. **Android OAuth Client ID**: package name `com.trazo.android` y SHA-1 de los certificados que firman los APK instalados.

Registra las huellas SHA-1 necesarias:
- Debug: certificado debug del equipo de desarrollo.
- Distribución Google Play: certificado de Play App Signing mostrado en Play Console.
- Si distribuyes APK firmado manualmente, añade también la huella de ese certificado.

Para consultar la huella del keystore debug:

```bash
keytool -list -v -alias androiddebugkey \
  -keystore ~/.android/debug.keystore \
  -storepass android -keypass android
```

En Windows, el keystore suele estar en `%USERPROFILE%\.android\debug.keystore`.

No incluyas un Google client secret en el APK ni en el repositorio. La app solicita un ID token para el cliente Web y lo envía a la API; el backend valida firma, emisor, audiencia y correo verificado.

## 5. Deep links de correo

La app registra App Links verificados (https) sobre el host de la API de la compilación (`apiBaseUrl`/`apiHost`):

- `https://<host>/account/verify-email`
- `https://<host>/account/reset-password`

Ya no se usa el esquema `trazo://`: cualquier otra app puede registrarlo y recibir el token de restablecimiento. El backend solo admite una `Email__ActionBaseUrl` https (por ejemplo `https://trazostrength.duckdns.org`) y añade las rutas de verificación/recuperación.

Para que Android abra la app en lugar del navegador, el sitio debe publicar `https://<host>/.well-known/assetlinks.json` con el paquete `com.trazo.android` y la huella SHA-256 del certificado de firma (la de «Firma de apps» de Play Console para las compilaciones de la tienda). Mientras ese archivo no exista, los enlaces abren las páginas web equivalentes, que hacen lo mismo. Compruébalo con `adb shell pm get-app-links com.trazo.android`.

## 6. Construcción de artefactos

Debug APK:

```bash
./gradlew --no-daemon :app:assembleDebug
```

Release APK:

```bash
./gradlew --no-daemon :app:assembleRelease \
  -PapiBaseUrl=https://trazostrength.duckdns.org/ \
  -PgoogleWebClientId=YOUR_WEB_CLIENT_ID.apps.googleusercontent.com
```

Bundle para Google Play:

```bash
./gradlew --no-daemon :app:bundleRelease \
  -PapiBaseUrl=https://trazostrength.duckdns.org/ \
  -PgoogleWebClientId=YOUR_WEB_CLIENT_ID.apps.googleusercontent.com
```

La firma release está soportada por `app/build.gradle.kts` mediante las propiedades `trazoSigningKeystorePath`, `trazoSigningKeystorePassword`, `trazoSigningKeyAlias` y `trazoSigningKeyPassword`. Se pueden suministrar desde `local.properties`, propiedades Gradle o las variables de entorno `TRAZO_SIGNING_*`. No guardes contraseñas ni archivos keystore privados en Git. Sin las cuatro credenciales y un archivo keystore existente, Gradle genera un artefacto release sin firmar; Google Play no lo aceptará.

## 7. Diagnóstico rápido

| Síntoma | Comprobación |
|---|---|
| No conecta desde el emulador | API activa en host y escuchando en HTTP 5001; URL debug `10.0.2.2:5001` |
| No conecta desde un móvil | Usa IP LAN o hostname público, no `10.0.2.2` |
| Error de certificado | Usa un certificado TLS válido para el hostname; no desactives la validación TLS |
| Google Sign-In falla | Comprueba Web Client ID, package `com.trazo.android` y SHA-1 del certificado instalado |
| Login correcto pero refresh falla | Comprueba persistencia de PostgreSQL y que el servidor conserva el mismo key material de autenticación |
| Release apunta a URL incorrecta | Pasa `-PapiBaseUrl` explícitamente al compilar release |

## 8. Valores que deben coordinarse con el backend

| Android | Backend |
|---|---|
| `apiBaseUrl=https://trazostrength.duckdns.org/` | Nginx host `trazostrength.duckdns.org` -> `127.0.0.1:5001` |
| `googleWebClientId` | `Authentication__Google__ClientId` (mismo Web Client ID) |
| App Links `https://<host>/account/...` | `Email__ActionBaseUrl=https://<host>` y `/.well-known/assetlinks.json` |
| No aplica | `Authentication__Jwt__SigningKey`, SMTP password y DB password permanecen solo en el servidor |

El hostname público actual es `trazostrength.duckdns.org`; Nginx termina TLS en el puerto 443 y reenvía internamente a `127.0.0.1:5001`. No uses el puerto 5001 en la URL pública.

## Propiedades de release y facturación

| Propiedad | Descripción |
|---|---|
| `trazoSigningKeystorePath`, `trazoSigningKeystorePassword`, `trazoSigningKeyAlias`, `trazoSigningKeyPassword` | Firma de release. Se leen de `local.properties`, propiedades Gradle o variables `TRAZO_SIGNING_*`. Nunca en el repositorio. Sin ellas, `bundleRelease` produce un AAB sin firmar. |
| `versionCode` | Código entero de Google Play. Pásalo como `-PversionCode=<número>`; debe ser mayor que el último código publicado. CI lo calcula automáticamente. Las compilaciones locales usan 30002 como fallback histórico, no como valor seguro para subir. |
| `billingProductId` | ID del producto de suscripción de Google Play (por defecto `trazo_premium`; inactivo mientras el backend no exija pago). |

Los pasos para publicar están en [release.md](release.md).
