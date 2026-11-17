
# RSU Conductor — app móvil

Aplicación Android del Sistema de Gestión de Residuos Sólidos de la Municipalidad de José Leonardo Ortiz. Complementa el
panel web del sistema RSU. Es **una sola app con tres tipos de cuenta**: el ingreso es el mismo y la app muestra lo que
corresponde según quién entra.

| Cuenta | Quién es | Qué ve |
|---|---|---|
| **Conductor** | Personal de calle (lo crea la municipalidad) | Todo lo de la sección «Conductor»: inicia, pausa y finaliza el recorrido |
| **Ayudante** | Personal de calle | Solo consulta: sus programaciones, su asistencia, el historial de su cuadrilla y el **recorrido en vivo**; no inicia nada |
| **Ciudadano** | Vecino que se registra solo desde la app | Las programaciones de **su zona**, el seguimiento del recorrido y la calificación del servicio |

## Ciudadano

- **Crear cuenta de ciudadano** desde el ingreso: DNI, nombres, apellidos, correo, contraseña y zona. La zona se **detecta con la
  ubicación** del teléfono (se comprueba en cuál perímetro está) o se **elige de la lista** si el vecino está en otro lugar.
- **Programaciones de mi zona** por mes: cada día muestra el **turno** (por ejemplo «06:00 – 14:00»; el camión no pasa a una hora
  exacta) y si el recorrido ya salió, está en pausa o terminó. El detalle suma el vehículo y el personal.
- **Seguimiento del recorrido** en un mapa que se actualiza cada 5 segundos: la zona, la ruta ya hecha y la última posición del camión
  (con un aviso si pasaron varios minutos sin señal).
- **Calificar el servicio** de un recorrido terminado (de 1 a 5 estrellas y un comentario opcional; una vez por recorrido, se puede
  corregir).
- **Historial** de recorridos de su zona con el promedio de estrellas de los vecinos y el detalle de cada uno.
- Cambiar de zona y cerrar sesión desde el **Perfil**.

## Conductor

El conductor puede:

- **Ingresar** con la cuenta que le entregó la municipalidad.
- Ver su **programación de hoy**: zona, vehículo, turno y cuadrilla con la asistencia de cada persona.
- **Iniciar el recorrido** cuando todo el personal ya marcó asistencia (si falta alguien, el botón queda bloqueado y
  explica el motivo).
- Durante el recorrido, ver el **mapa en vivo** (OpenStreetMap) con **su ubicación** y la **zona marcada** (botón «Ver la zona
  completa») mientras la app registra su posición cada 5 segundos, incluso con la pantalla apagada (servicio en primer plano
  con notificación). El panel de abajo se **minimiza** (tocando o arrastrando el asa) para ver el mapa completo, y avisa cuando
  el GPS está apagado, la señal es débil o se perdió.
- **Pausar el recorrido** (almuerzo, avería, combustible...): no se registra la ruta mientras dura y ese tiempo no cuenta
  como movimiento; se reanuda con un botón (y se retoma en pausa si la app se cierra).
- **Reportar una incidencia** (vía bloqueada, falla del vehículo, residuos acumulados, accidente...) con una nota y una **foto
  de la cámara** opcionales; se envía con su ubicación y llega al panel web. Si el envío falla, se puede reintentar sin duplicarla.
- Recibir un **aviso** (en pantalla y con una vibración) cuando el vehículo **sale de su zona**, y otro cuando termina de marcarse
  la asistencia del personal (el botón de iniciar se habilita solo: «Hoy» se actualiza cada 30 segundos mientras falta alguien).
- **Finalizar el recorrido** escribiendo una observación obligatoria (hay frases rápidas) y confirmando.
- Consultar **Mis programaciones** (por semana o mes), su **Historial** con KPIs y el **detalle** de cada recorrido con
  la ruta dibujada y el acceso a Google Maps.
- Ver su **Perfil**, elegir la **apariencia** (claro, oscuro o automático: pasa solo al tema oscuro de 22:00 a 06:00, para el
  turno de noche) y cerrar sesión.

## Requisitos

- Android Studio Ladybug o posterior (JDK 17+ incluido) con el SDK de Android 35.
- Un emulador o teléfono con Android 8.0 (API 26) o superior.

## Cómo ejecutarla

1. Abrir esta carpeta en Android Studio y esperar a que termine la sincronización de Gradle.
2. Pulsar **Run ▶**. Para compilar desde la terminal: `gradlew assembleDebug` (el APK queda en
   `app/build/outputs/apk/debug/`).

**No hace falta configurar nada:** la app arranca directamente con el **servidor real**
(`https://topicos2026.duckdns.org/`), sin demostración. Basta con que el dispositivo tenga internet e ingresar con la
cuenta de un conductor.

Solo si se quiere otra cosa se crea `local.properties` (no se sube a git) con alguna de estas claves y se vuelve a compilar:

| Clave | Qué hace | Por defecto |
|---|---|---|
| `apiBaseUrl=http://10.0.2.2:8000/api/v1/` | Dirección del sistema web. En el emulador `10.0.2.2` es la PC; en un teléfono real, la IP de la PC en la red Wi-Fi. Es configuración interna: no aparece en la app. | `https://topicos2026.duckdns.org/api/v1/` |
| `demoMode=true` | Usa datos de demostración, **no necesita servidor**. | `false` (servidor real) |

### Modo demostración

Con `demoMode=true` (hay que ponerlo en `local.properties`) la app funciona completa sin servidor:

- Cualquier correo válido y cualquier clave sirven (viene precargado `juan.perez@rsu.test`).
- Al abrir **Hoy** el tercer integrante de la cuadrilla aparece como *Pendiente* y el botón queda bloqueado; unos
  20 segundos después «marca asistencia» y el botón se habilita (se actualiza al abrir la app, con **Actualizar** o
  al deslizar hacia abajo).
- El GPS se simula con una ruta por Chiclayo; el mapa sí descarga mosaicos reales de OpenStreetMap (requiere internet).
- Los datos de demostración viven en memoria: los recorridos finalizados pasan al **Historial** mientras la app siga
  abierta, y al cerrarla por completo todo vuelve al estado inicial (con el sistema real, el recorrido en curso se
  retoma porque el servidor es quien lo recuerda).

### Con el sistema web

El proyecto Laravel (`nuevo_proyecto`) ya ofrece la API descrita en [`docs/API_CONTRATO.md`](docs/API_CONTRATO.md).

#### Servidor en línea (el que se usa por defecto)

El sistema está publicado en `https://topicos2026.duckdns.org/` y es el que la app usa **sin configurar nada**
(`demoMode=false` y `apiBaseUrl=https://topicos2026.duckdns.org/api/v1/` son los valores por defecto). Si en algún momento
se cambió `local.properties` y se quiere volver a él, se borran esas líneas o se escribe:

```
demoMode=false
apiBaseUrl=https://topicos2026.duckdns.org/api/v1/
```

Con esa dirección **cualquier teléfono con internet** (Wi-Fi o datos, Android 8.0 o superior) puede usar la app: no hace falta
cable, túnel ni que la PC esté encendida. La dirección se define al compilar, así que si cambia hay que volver a compilar.
Se ingresa con la cuenta de un **conductor** del sistema (personal con tipo «Conductor», activo y con contrato vigente hoy).
Si el ingreso funciona pero la pantalla *Hoy* dice «no tiene recorrido programado», el conductor aún no tiene una
programación con fecha de hoy en el panel.

#### Servidor local (para desarrollar)

Para trabajar con el sistema web en esta PC, en lugar del servidor en línea:

1. Encender MySQL (XAMPP) y aplicar las migraciones del sistema web: `php artisan migrate` (crea las tablas `tours` y
   `tourpoints`).
2. Iniciar el servidor web. El puerto 8000 suele estar ocupado por otro proyecto, así que se usa el 8001:

   ```
   php artisan serve --port=8001
   ```

3. En `local.properties` poner `apiBaseUrl=http://127.0.0.1:8001/api/v1/` (el modo demostración ya viene desactivado). Volver a compilar.
4. **Conectar el dispositivo con la PC**: ejecutar `conectar-dispositivos.bat` (doble clic) con el teléfono conectado por
   USB —depuración USB activada— o con el emulador encendido. Crea un túnel (`adb reverse tcp:8001 tcp:8001`) para que el
   `127.0.0.1:8001` del dispositivo llegue al servidor de la PC. No depende del Wi-Fi, del firewall ni de una VPN. Hay que
   repetirlo cada vez que se vuelve a conectar el cable, se reinicia el teléfono o se enciende el emulador.
5. Ingresar con la cuenta de un **conductor** del sistema: personal con tipo «Conductor», activo y con contrato vigente hoy.
   El botón *Iniciar recorrido* se habilita cuando todo el personal de la programación de hoy ya registró su asistencia
   (módulo de marcación o Asistencias del panel).

> **Importante:** `10.0.2.2` es una dirección que solo existe dentro del **emulador**. En un teléfono real no sirve (la app
> dice «No se pudo conectar con el sistema»): use el túnel de arriba. Alternativa sin cable: dejar el servidor escuchando en la
> red (`php artisan serve --host=0.0.0.0 --port=8001`), permitir el puerto 8001 en el firewall de Windows y poner en
> `apiBaseUrl` la IP de la PC en la misma red Wi-Fi que el teléfono (`http://<IP de la PC>:8001/api/v1/`).

En el emulador, el GPS se controla con *Extended controls → Location* (o `adb emu geo fix <longitud> <latitud>`). La app
ignora las lecturas muy imprecisas y los saltos imposibles del GPS (por ejemplo, la posición que a veces entrega primero el
emulador) y el servidor los vuelve a descartar al finalizar el recorrido.

**Cómo obtiene la ubicación**: pide las posiciones a Google Play Services; si este falla o no entrega nada en 10 s, pide también
el GPS y la red directamente al sistema. Toda lectura se marca en el mapa como «mi ubicación» (con un círculo que muestra su
error), pero solo las de menos de 100 m de error entran a la ruta: con señal débil el recorrido muestra «Señal débil (±N m)»
en lugar de quedarse «buscando». Para ver qué decide, filtrar el registro por la etiqueta `RsuGps`:
`adb logcat -s RsuGps`.

## Permisos

| Permiso | Para qué |
|---|---|
| Ubicación precisa | Registrar la ruta del recorrido. Se pide al iniciar el recorrido. |
| Notificaciones (Android 13+) | Mostrar el aviso fijo «Recorrido en curso» del servicio de ubicación. |
| Servicio en primer plano de ubicación | Seguir registrando con la pantalla apagada. |
| Funcionar sin ahorro de batería | Evitar que el teléfono detenga el registro al guardarlo (en Xiaomi y otros lo hace muy pronto). Al abrir la app, si el ahorro de batería la restringe, se muestra un aviso con el botón «Desactivar ahorro de batería», que abre el permiso del sistema; el conductor puede elegir «Ahora no» (se le vuelve a ofrecer la próxima vez que abra la app). |
| Internet | Hablar con el sistema y descargar el mapa. |
| Vibración | Avisar con una vibración que el vehículo salió de su zona (no pide nada al conductor). |
| Cámara | **No se pide**: la foto de una incidencia la toma la aplicación de cámara del teléfono y la entrega a la app por un archivo temporal propio (`FileProvider`); se reduce a 1 280 px antes de enviarse y se borra al terminar. |

Si la conexión se pierde durante el recorrido, los puntos quedan guardados en el teléfono (hasta 5 000) y se envían
al reconectar. Si la app se cierra o el teléfono se reinicia con un recorrido en curso, al abrirla se retoma.

## Estructura

```
app/src/main/java/pe/gob/rsu/conductor/
├─ RsuApp.kt, MainActivity.kt      Aplicación, contenedor de dependencias y actividad única (Compose)
├─ data/
│  ├─ model/Models.kt              Modelos del contrato de la API
│  ├─ api/RsuApi.kt                Servicios Retrofit + cliente OkHttp con el token
│  ├─ repo/                        DriverRepository (interfaz), RemoteRepository, DemoRepository
│  └─ session/SessionStore.kt      Token, conductor y recorrido activo (DataStore)
├─ location/                       Fuente de posiciones (GPS / simulada), TrackingController y TrackingService
├─ ui/
│  ├─ theme/, components/          Colores del panel web, tipografía Plus Jakarta Sans, piezas reutilizables, mapa
│  ├─ navigation/AppRoot.kt        Navegación (barra inferior: Hoy · Programaciones · Historial · Perfil)
│  └─ login/ home/ programs/ history/ tour/ profile/   Una carpeta por pantalla (+ su ViewModel)
└─ util/                           Formatos de fecha/distancia en español y cálculo geodésico
```

Arquitectura: Jetpack Compose + ViewModel + flujos (`StateFlow`), inyección manual de dependencias. El mapa usa
osmdroid (OpenStreetMap, sin clave de API); «Abrir en Google Maps» lanza un intent externo.

**Nitidez del mapa**: los mosaicos gratuitos de OpenStreetMap son imágenes de 256 px sin versión de alta resolución. Escalarlos
a la densidad de la pantalla los estiraba más de 3 veces en un teléfono moderno y el mapa se veía borroso, así que
`RouteMap.kt` usa un factor fijo más bajo (`TILE_SCALE_PER_DENSITY`): más nítido y con los nombres de las calles legibles. Para
una nitidez total haría falta un proveedor de mosaicos de 512 px con clave de API (MapTiler, Stadia, etc.): CARTO, que antes
era gratuito, ya la exige.

## Pruebas

```
gradlew testDebugUnitTest
```

Cubren los formatos de fecha/distancia, el cálculo de distancias y de zona (dentro/fuera con 50 m de holgura), los modelos del
contrato (lectura del JSON de la API), el cliente de la API frente a un servidor simulado (incluida la incidencia como
formulario con archivo, la pausa y la reanudación) y el controlador del recorrido (acumulación de puntos, envío por lotes,
reintentos sin conexión, descarte de lecturas imposibles del GPS, aviso de salida de la zona y pausas). También los textos del
GPS, el tema de la noche (22:00 a 06:00), el cálculo de la foto reducida y la actualización automática de «Hoy».

**Nota sobre el servidor**: la pausa y las incidencias necesitan la versión nueva del sistema web (`POST /tours/{id}/pause`,
`/resume` y `/incidents`, y `php artisan migrate`). Con un servidor anterior la app sigue funcionando, pero esos botones
responden con un aviso de error.

## Solución de problemas

- *Gradle: «Unable to establish loopback connection»* (algunos Windows con JDK 17 de Adoptium): compilar con el JDK
  que trae Android Studio (`JAVA_HOME=C:\Program Files\Android\Android Studio\jbr`) y una carpeta temporal sin
  espacios ni tildes (`JAVA_TOOL_OPTIONS=-Djava.io.tmpdir=C:/Users/Public/gtmp -Djdk.net.unixdomain.tmpdir=C:/Users/Public/gtmp`).
- *El mapa sale en blanco*: el emulador necesita internet para descargar los mosaicos; revise la conexión del emulador.
- *La ruta no avanza en el emulador*: en modo demostración se simula; con `demoMode=false` use los controles de
  ubicación del emulador (Extended controls → Location → Routes).
