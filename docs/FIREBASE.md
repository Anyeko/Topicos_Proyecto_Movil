# Notificaciones push con Firebase (WALL-E)

La app del vecino recibe tres avisos de su zona («el camión salió», «recorrido terminado», «cambió el horario») y el aviso personal
**«el camión se acerca a su casa»**. Todo llega por **Firebase Cloud Messaging (FCM)**, que es gratuito.

Mientras no se haga esta configuración **todo lo demás funciona igual**: la app compila y se usa, el servidor responde, y las
notificaciones simplemente quedan apagadas (la tarjeta «Avísame cuando se acerque» avisa que todavía no está disponible).

Hacen falta **dos archivos** de Firebase, uno para cada lado:

| Archivo | Para qué sirve | Dónde va | ¿Es secreto? |
|---|---|---|---|
| `google-services.json` | La **app** sabe a qué proyecto de Firebase pertenece | `app/google-services.json` (en este proyecto) | No es secreta, pero cada despliegue usa su propio proyecto de Firebase: el repositorio la ignora (`.gitignore`) |
| Clave de la cuenta de servicio (`….json`) | El **servidor** puede enviar notificaciones | Fuera de `public/`, p. ej. `storage/app/firebase/cuenta-de-servicio.json` | **Sí**: nunca a git ni a un chat |

## Paso 1 · Crear el proyecto en Firebase (5 min)

1. Entrar a <https://console.firebase.google.com> con una cuenta de Google (puede ser la del proyecto).
2. **Crear un proyecto** → nombre, por ejemplo `wall-e-rsu` → **Continuar**.
3. Google Analytics: se puede **desactivar** (no se usa) → **Crear proyecto** → esperar → **Continuar**.

## Paso 2 · Registrar la app Android y bajar `google-services.json`

1. En la pantalla principal del proyecto, pulsar el ícono de **Android** («Agregar app»).
2. **Nombre del paquete de Android**: `pe.gob.rsu.conductor` (tiene que ser exactamente ese; está en `app/build.gradle.kts`).
3. Sobrenombre: `WALL-E`. El certificado SHA-1 se deja vacío (FCM no lo necesita). **Registrar app**.
4. **Descargar google-services.json** y copiarlo a **`app/google-services.json`** de este proyecto.
5. Los pasos de «Agregar el SDK de Firebase» ya están hechos en el proyecto: pulsar **Siguiente** hasta **Continuar a la consola**.

> Si más adelante se publica la app con otro nombre de paquete, hay que registrar otra app en Firebase y descargar otro archivo.

## Paso 3 · Bajar la clave del servidor (cuenta de servicio)

1. En Firebase: engranaje (junto a «Descripción general») → **Configuración del proyecto** → pestaña **Cuentas de servicio**.
2. **Generar nueva clave privada** → **Generar clave**: se descarga un `.json`. Es la llave del servidor: tratarlo como una contraseña.
3. En la pestaña **Cloud Messaging** comprobar que **«API de Firebase Cloud Messaging (V1)»** diga *Habilitada* (en proyectos nuevos lo está).

## Paso 4 · Poner la clave en el servidor

1. Copiar el `.json` al servidor en una carpeta **que no sea pública**, por ejemplo:
   `…\nuevo_proyecto\storage\app\firebase\cuenta-de-servicio.json` (crear la carpeta `firebase`). `storage/app` no se sirve por la web ni se sube a git.
2. En el `.env` del servidor agregar:

   ```env
   FCM_CREDENTIALS=storage/app/firebase/cuenta-de-servicio.json
   ```

   (`FCM_PROJECT_ID` no hace falta: se lee del mismo archivo.) También se puede poner una ruta absoluta, como `C:\claves\cuenta-de-servicio.json`.
3. En la carpeta del proyecto en el servidor:

   ```powershell
   git pull
   php artisan migrate --force
   php artisan config:clear
   ```

   `migrate` crea las tablas `device_tokens` y `truck_alerts` (idempotente). Si el servidor usa la configuración en caché, `php artisan config:cache`.
4. El servidor necesita **salida HTTPS** a `oauth2.googleapis.com` y `fcm.googleapis.com` (el firewall de la municipalidad no debe bloquearlos),
   y las extensiones `openssl` y `curl` de PHP activas (las mismas que ya necesita Laravel).
5. Si el servidor corre bajo IIS, la cuenta del grupo de aplicaciones (`IIS_IUSRS`) debe poder **leer** ese archivo.

Para probarlo en la PC de desarrollo se hace lo mismo con el `.env` local (los temas de la zona llevan el prefijo `local-` para no
avisar nunca a vecinos reales).

## Paso 5 · Compilar e instalar la app

1. Con `app/google-services.json` en su sitio, compilar normalmente (Android Studio ▶ o `gradlew.bat assembleDebug`). Sin ese archivo la app
   compila igual, pero sin push.
2. Instalar en un teléfono con **Google Play Services** o en un emulador con imagen «Google Play» (el `Medium_Phone` lo tiene).
3. Ingresar como vecino y **aceptar el permiso de notificaciones** (Android 13 o más pide permiso al abrir «Mi zona»).

## Paso 6 · Comprobar que funciona

1. Con el vecino con la sesión abierta, en el servidor:

   ```powershell
   php artisan push:test correo-del-vecino@ejemplo.com
   ```

   Dice si Firebase está bien configurado y envía «Prueba de WALL-E» a sus teléfonos. Si aparece la notificación, todo está bien.
2. Los avisos de zona: iniciar un recorrido con el conductor → a los vecinos de esa zona les llega «El camión salió»; al finalizar, «Recorrido terminado».
3. El aviso personal: el vecino abre una programación de hoy → **Avísame cuando se acerque** → elige 200, 300, 500 o 1000 m → acepta el
   aviso de privacidad → **Activar aviso**. Cuando el camión se **acerca** a esa distancia de su casa le llega una notificación (una sola vez;
   si pasa de largo y se aleja, no).

## Cómo decide el servidor (para explicarlo)

- **Por zona** (tema de Firebase `zona-N`): la app se suscribe al tema de su zona; el servidor manda un solo mensaje y llega a todos.
  El servidor no guarda nada personal. Al cambiar de zona la app pasa al tema nuevo.
- **Por cercanía**: el vecino marca su casa con el GPS. La app envía una ubicación **aproximada** (redondeada a ~100 m; la exacta se queda en el
  teléfono) y la distancia elegida. Cada vez que el conductor envía puntos, el servidor mide la distancia en línea recta a esa casa y avisa
  **una sola vez, solo si está dentro de la distancia elegida y más cerca que en el punto anterior**. Vale solo hoy y se borra al quitar el
  aviso o al cerrar sesión. Por eso la distancia mínima es 200 m.
- La distancia es **en línea recta**, no por las calles.
- Las notificaciones se envían **después de responder** al conductor: nadie espera a Google, y si Firebase falla no se rompe nada.

## Si no llega la notificación

| Síntoma | Qué revisar |
|---|---|
| `push:test` dice «NO está configurado» | `FCM_CREDENTIALS` en el `.env`, que el archivo exista y sea la clave de cuenta de servicio, y `php artisan config:clear`. Detalle en `storage/logs/laravel.log` (líneas `FCM:`) |
| «no tiene teléfonos registrados» | El vecino debe abrir la app **con la sesión iniciada** y con `google-services.json` incluido al compilar; ver la tabla `device_tokens` |
| Enviado pero no aparece | Permiso de notificaciones de la app en Ajustes del teléfono; ahorro de batería; en emulador, usar la imagen con Play Store |
| `laravel.log`: «Google no entregó el token de acceso» | Reloj del servidor desfasado (el JWT usa la hora) o clave revocada: generar otra en Firebase |
| `laravel.log`: «Firebase rechazó la notificación (403)» | La API de Cloud Messaging (V1) no está habilitada en el proyecto (Paso 3) |
| La tarjeta dice «todavía no está disponible» | Falta el `google-services.json` al compilar **o** el servidor no tiene credenciales: ambos deben estar |

Los mensajes de la app en el teléfono se ven con `adb logcat | findstr /i "fcm firebase"`.

## Quitar las notificaciones

Basta borrar `FCM_CREDENTIALS` del `.env` del servidor (y `php artisan config:clear`): el sistema sigue igual y deja de enviar.
