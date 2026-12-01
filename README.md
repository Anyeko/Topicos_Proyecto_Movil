# WALL-E · app móvil (Android)

Aplicación Android del sistema de gestión de residuos sólidos de la Municipalidad Distrital de José Leonardo Ortiz. Complementa el
panel web (repositorio [Topicos_Proyecto_Web](https://github.com/Anyeko/Topicos_Proyecto_Web)). Es **una sola app con tres tipos de
cuenta**: el ingreso es el mismo y la app muestra lo que corresponde según quién entra.

| Cuenta | Quién es | Qué ve |
|---|---|---|
| **Conductor** | Personal de calle (lo crea la municipalidad en el panel) | Su programación de hoy y todo el recorrido: inicia, pausa, reporta incidencias y finaliza |
| **Ayudante** | Personal de calle | Solo consulta: sus programaciones, su asistencia, el historial de su cuadrilla y el recorrido en vivo |
| **Ciudadano** | Vecino que se registra solo desde la app | Las programaciones de **su zona**, dónde está el camión, avisos, comentarios y la calificación del servicio |

## Qué hace

**Ciudadano**

- Crear su cuenta con DNI, nombres, apellidos, correo, contraseña y zona; la zona se **detecta con la ubicación** del teléfono o se elige
  de la lista.
- **Programaciones de mi zona** por mes, en lista o calendario: el turno de cada día y si el recorrido ya salió, está en pausa o terminó.
- **Dónde está el camión** en un mapa mientras el recorrido está en curso (su última posición), con un botón «Mi ubicación».
- **Avisos** (notificaciones): «el camión salió», «terminó el recorrido», «cambió el horario» y **«avísame cuando se acerque»**, que
  avisa una sola vez, solo cuando el camión se acerca a 200, 300, 500 o 1000 m de su casa. También puede activar un recordatorio de
  basura (la noche anterior o 2 horas antes del turno).
- **Comentarios** para la municipalidad: texto, hasta 3 fotos y, si quiere, su **ubicación actual** (se decide en cada comentario). Hasta
  5 por hora; ve el estado de cada uno (pendiente, en revisión, atendido) y vuelve a ver sus fotos.
- **Calificar** un recorrido terminado (1 a 5 estrellas) y ver el historial de recorridos de su zona.

**Conductor**

- Ver su **programación de hoy** (zona, vehículo, turno y cuadrilla con la asistencia de cada persona). El recorrido se inicia cuando todo
  el personal ya marcó asistencia.
- Durante el recorrido, el **mapa en vivo** con su ubicación y la zona; la app registra la ruta cada 5 s aunque la pantalla esté apagada
  (servicio en primer plano) y la envía al sistema, que la muestra en el panel y a los vecinos.
- **Pausar** el recorrido (almuerzo, avería, combustible), **reportar incidencias** con nota y foto, recibir un aviso si el vehículo
  **sale de su zona** y **finalizar** con una observación.
- **Mis programaciones**, **historial** con el detalle de cada recorrido, y apariencia clara, oscura o automática.

## Despliegue de la app

### Requisitos

- Android Studio Ladybug o posterior (trae el JDK 17 necesario) con el SDK de Android 35.
- Un teléfono o emulador con Android 8.0 (API 26) o superior.
- Un servidor del sistema web funcionando (ver el README del repositorio web para desplegarlo).

### Pasos

1. **Clonar** el repositorio y abrir la carpeta en Android Studio (esperar a que termine la sincronización de Gradle).

2. **Indicar el servidor.** Crear el archivo `local.properties` en la raíz (Android Studio ya lo crea con `sdk.dir`; no se sube a git) y
   agregar la dirección del sistema web, **con `/api/v1/` y la barra final**:

   ```properties
   apiBaseUrl=https://su-dominio.com/api/v1/
   ```

   Si no se define, la app usa `https://topicos2026.duckdns.org/api/v1/`. La dirección se fija al compilar: si cambia, hay que volver
   a compilar. Para probar contra un servidor local: en el emulador, `apiBaseUrl=http://10.0.2.2:8000/api/v1/` (`10.0.2.2` es la PC);
   en un teléfono con cable USB, `apiBaseUrl=http://127.0.0.1:8001/api/v1/` y ejecutar `conectar-dispositivos.bat` (crea el túnel
   `adb reverse` hacia la PC).

3. **Firebase para los avisos (opcional).** En la consola de Firebase registrar la app Android `pe.gob.rsu.conductor`, descargar
   `google-services.json` y copiarlo a la carpeta `app/`. El archivo **no se sube a git**. Sin él la app compila y funciona igual, pero
   sin notificaciones. Guía completa, incluida la clave que debe tener el servidor: [`docs/FIREBASE.md`](docs/FIREBASE.md).

4. **Compilar.** Desde Android Studio (**Run ▶**) o desde la terminal:

   ```bash
   gradlew assembleDebug
   ```

   El APK queda en `app/build/outputs/apk/debug/app-debug.apk`. Sirve para instalar en cualquier teléfono; para publicar en Google Play
   hay que firmarlo con su propia llave.

5. **Instalar.** Pasar el APK al teléfono y abrirlo (Android pide permitir «instalar apps desconocidas»), o con el teléfono conectado
   por USB (depuración USB activada):

   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

   Si antes se usaba otro servidor, conviene **desinstalar la versión anterior** y volver a ingresar: la sesión guardada es del otro
   servidor.

6. **Ingresar.** El conductor y el ayudante usan la cuenta que les creó la municipalidad en el panel (personal activo, con contrato
   vigente hoy); el ciudadano toca «Crear cuenta de ciudadano».

## Permisos

| Permiso | Para qué |
|---|---|
| Ubicación (precisa o aproximada) | Conductor: registrar la ruta del recorrido (se pide al iniciarlo). Ciudadano: detectar su zona, mostrar «mi ubicación» y, solo si lo decide, adjuntarla a un comentario o marcar su casa para el aviso de cercanía. |
| Notificaciones (Android 13+) | El aviso fijo «Recorrido en curso» del conductor y, para el ciudadano, los avisos del camión y los recordatorios. |
| Servicio en primer plano de ubicación | Seguir registrando la ruta con la pantalla apagada. |
| Funcionar sin ahorro de batería | Evitar que el teléfono detenga el registro (en Xiaomi y otros lo hace muy pronto). Si el ahorro de batería restringe la app, se muestra un aviso con el botón «Desactivar ahorro de batería»; el conductor puede elegir «Ahora no». |
| Iniciar con el teléfono | Volver a programar los recordatorios de basura después de reiniciar el teléfono. |
| Internet y estado de la red | Hablar con el sistema y descargar el mapa. |
| Vibración | Avisar con una vibración que el vehículo salió de su zona. |
| Cámara | **No se pide**: la foto de una incidencia o de un comentario la toma la aplicación de cámara del teléfono y la entrega a la app por un archivo temporal propio (`FileProvider`); se reduce a 1 280 px antes de enviarse y se borra al terminar. |

Si la conexión se pierde durante el recorrido, los puntos quedan guardados en el teléfono (hasta 5 000) y se envían al reconectar. Si la
app se cierra o el teléfono se reinicia con un recorrido en curso, al abrirla se retoma.

## Documentación

- [`docs/API_CONTRATO.md`](docs/API_CONTRATO.md): servicios de la API que usa la app, con ejemplos de cada respuesta.
- [`docs/FIREBASE.md`](docs/FIREBASE.md): configuración paso a paso de las notificaciones push.
