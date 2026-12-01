# API de la app (conductor, ayudante y ciudadano)

Servicios que el sistema web (Laravel, proyecto `nuevo_proyecto`) ofrece a la app móvil. **Ya están implementados y
probados**; la app los consume en `RemoteRepository` / `RsuApi`. Este documento describe lo que hace el servidor.

Es **una sola app con tres tipos de cuenta**. El ingreso es uno (`POST /login`) y responde cuál es la cuenta (`role`):

| `role` | Quién es | Qué hace en la app |
|---|---|---|
| `driver` | Conductor (personal de calle, lo crea la municipalidad) | Inicia, pausa y finaliza el recorrido, envía la ruta, reporta incidencias, ve su historial (servicios 1 a 13) |
| `assistant` | Ayudante (personal de calle) | **Solo consulta**: sus programaciones, el historial de su cuadrilla y el recorrido en vivo (servicios 1 a 4, 8, 9 y 14) |
| `citizen` | Vecino que se registra solo desde la app | Ve las programaciones de **su zona**, sigue el recorrido (en vivo y pasado) y califica el servicio (servicios 15 a 23), comenta (24 y 25) y recibe notificaciones push (26 a 30) |

Código en el proyecto web: `routes/api.php`, `app/Http/Controllers/Api/V1/` (`AuthController`, `CitizenAuthController`,
`ProgrammingController`, `TourController`, `ZoneController` y `Citizen/*`), `app/Http/Resources/Api/`, reglas en
`app/Support/TourRules.php`, `TourFinisher.php` y `RouteMetrics.php`. Pruebas: `tests/Feature/Api/` y
`tests/Feature/Admin/ProgrammingTourTest.php`.

## Reglas generales

| Tema | Acuerdo |
|---|---|
| Base | `/api/v1` (la dirección del servidor es configuración interna de la app: `apiBaseUrl` en `local.properties`) |
| Formato | JSON, UTF-8, campos en `snake_case`. La API **siempre responde JSON**, aunque el cliente no mande `Accept` |
| Autenticación | Laravel Sanctum con token personal (habilidad `driver`, `assistant` o `citizen`, según la cuenta). Cada llamada, salvo `login`, `register` y `zones`, lleva `Authorization: Bearer <token>` |
| Zona horaria | `America/Lima`. Fechas `yyyy-MM-dd`; instantes en ISO 8601 con desfase (`2026-11-07T05:38:00-05:00`); horas de asistencia `HH:mm` en hora de Lima |
| Respuestas | Un recurso va en `{"data": …}`; una lista, en `{"data": [ … ]}` |
| Errores | `{"message": "…"}` y, en validaciones, `{"message": "…", "errors": {"campo": ["…"]}}`. El `message` está en español y la app lo muestra tal cual. Nunca lleva rastro de excepciones, ni con `APP_DEBUG` |
| Sesión vencida | `401` `Su sesión terminó. Ingrese de nuevo.`: la app cierra la sesión y vuelve al ingreso |
| No existe / no es suyo | `404` `No se encontró lo que busca.` (igual en los dos casos, para no revelar qué números existen) |
| Quién la usa | Cada cuenta usa **solo su parte**: lo del conductor (iniciar, enviar la ruta, pausar, incidencias, finalizar) solo lo hace un conductor activo; lo que consulta el personal (`/programmings`, `/tours`) lo usan conductores y ayudantes activos; `/citizen/*` solo un ciudadano activo. Una cuenta del panel, o una cuenta de otro tipo con un token válido, recibe `403` |

Cada cuenta **solo ve lo suyo**: el conductor, las programaciones donde él es el conductor y los recorridos que él inició; el
ayudante, las programaciones en las que va y los recorridos de su cuadrilla (solo lectura); el ciudadano, lo de **su zona**.

## Servicios

### 1. `POST /login`

```json
{ "email": "juan.perez@rsu.test", "password": "••••••••", "device_name": "app-rsu" }
```

El mismo ingreso sirve para el conductor, el ayudante y el ciudadano. `200` para el personal de calle:

```json
{
  "token": "7|u3Jq…",
  "role": "driver",
  "driver": { "id": 12, "name": "Juan", "lastname": "Pérez", "full_name": "Juan Pérez",
              "dni": "12345678", "email": "juan.perez@rsu.test", "phone": "987654321", "license": "Q12345678" }
}
```

`role` es `driver` o `assistant`; los datos del ayudante también van en `driver` (la clave que la app lee desde el
Avance 08). Para un ciudadano:

```json
{
  "token": "9|k2Lp…",
  "role": "citizen",
  "citizen": { "id": 4, "dni": "71234567", "name": "Ana María", "lastname": "Quispe Rojas", "full_name": "Ana María Quispe Rojas",
               "email": "ana@correo.com",
               "zone": { "id": 1, "name": "Zona Norte", "place": "José Leonardo Ortiz · Chiclayo",
                         "description": "Comprende los sectores A, B, C y D", "area_km2": 2.41 } }
}
```

`zone` es `null` si el ciudadano no tiene zona (por ejemplo, si la municipalidad eliminó la suya): la app le pide elegir otra.

- `422` `Correo o contraseña incorrectos.` — igual para un correo que no existe y para una clave errónea.
- `403` (solo si la clave es correcta, para no revelar nada a un desconocido): `Su cuenta no tiene perfil de conductor ni de
  ayudante.` (una cuenta del panel), `Su cuenta está inactiva. Consulte con la municipalidad.` o `Su contrato no está vigente.
  Consulte con la municipalidad.` (al personal se le exige un contrato activo hoy: `User::contractOn`; al ciudadano, no).
- `429` `Demasiados intentos. Espere un minuto e intente de nuevo.` — 5 intentos por minuto por correo y dirección.
- Un solo token por dispositivo (`device_name`): al volver a ingresar se reemplaza el anterior.
- El correo es **único entre todas las cuentas** (personal y ciudadanos): el registro lo impide.

### 2. `POST /logout`

Revoca el token actual. `204` sin cuerpo.

### 3. `GET /programmings`

Programaciones **pendientes** (`programado` o `reprogramado`) del conductor **desde hoy en adelante**, de la más próxima a
la más lejana. Las finalizadas no salen. Solo la de hoy trae la asistencia; en las demás todo el personal figura
`none` y `can_start` es `false` (`Todavía no se puede iniciar: la programación es del 03/03/2027.`).

### 4. `GET /programmings/today`

`{"data": <Programación>}` o `{"data": null}`. Es la programación **del recorrido que sigue en curso** (un turno de
noche continúa después de la medianoche, cuando la fecha ya es otra) o, si no hay ninguno, la de la fecha de hoy; si hubiera
dos, primero la que no está finalizada.

**Programación**

```json
{
  "id": 41, "date": "2026-11-07", "status": "programado",
  "zone": { "id": 1, "name": "Zona Norte", "place": "José Leonardo Ortiz · Chiclayo",
            "polygon": [[-6.7800, -79.8500], [-6.7800, -79.8400], [-6.7900, -79.8450]] },
  "vehicle": { "id": 1, "name": "Camión 01", "plate": "ABC-123" },
  "schedule": { "id": 1, "name": "Mañana", "start": "04:00", "end": "12:00" },
  "crew": [
    { "id": 12, "name": "Juan Pérez", "role": "driver", "you": true, "presence": { "state": "in", "time": "05:48" } },
    { "id": 18, "name": "Luis García", "role": "assistant", "you": false, "presence": { "state": "none", "time": null } }
  ],
  "all_present": false,
  "can_start": false,
  "blocked_reason": "Falta marcar asistencia: Luis García.",
  "tour": null
}
```

- `status`: `programado`, `reprogramado` o `finalizado`.
- `zone.polygon`: el perímetro de la zona como lista de `[latitud, longitud]`, en el orden en que se dibujó en el panel; la app lo
  dibuja en el mapa del recorrido. **Solo viene en `/programmings/today` y en el detalle de un recorrido (`GET /tours/{id}`)**;
  los listados no lo traen (la app lo toma como vacío) y una zona sin dibujar lo trae como `[]`.
- `crew`: el conductor primero y luego los ayudantes; `you` es `true` solo para quien tiene la sesión.
- `presence.state`: `in` (la **última marcación presente del día es una entrada**), `out` (la última es una salida) o `none`
  (sin marcas; las ausencias no cuentan). Es la regla del dashboard (`Attendance::presenceOn`). `time` es la hora de esa
  última marcación.
- `all_present`: todo el personal está en `in`.
- `can_start`: es de hoy, no está finalizada, no hay recorrido iniciado y `all_present` es `true`.
- `blocked_reason` (primera que aplique): `Esta programación ya fue finalizada.` · `El recorrido ya fue iniciado.` ·
  `Todavía no se puede iniciar: la programación es del dd/mm/aaaa.` · `La fecha de esta programación ya pasó.` ·
  `Falta marcar asistencia: Nombre, Nombre.`
- `tour`: el recorrido de esta programación si ya se inició; `null` si no.

### 5. `POST /programmings/{id}/tour/start`

Sin cuerpo. Crea el recorrido con `started_at = ahora`. `201`:

```json
{ "data": { "id": 77, "programming_id": 41, "started_at": "2026-11-07T05:56:10-05:00",
            "finished_at": null, "observation": null, "distance_m": 0 } }
```

- `422` con el `blocked_reason` de arriba si no se cumplen las condiciones, o
  `Ya tiene otro recorrido en curso. Finalícelo antes de iniciar uno nuevo.`
- **Idempotente**: si el recorrido ya estaba iniciado y sigue en curso devuelve ese mismo con `200` (la app puede
  reintentar sin duplicarlo).

### 6. `POST /tours/{id}/points`

La app envía las coordenadas por lotes (cada 6 puntos ≈ 30 s, al finalizar y al reconectar).

```json
{ "points": [
  { "latitude": -6.7835, "longitude": -79.8466, "accuracy": 5.0, "speed": 8.3, "recorded_at": "2026-11-07T10:56:15.250Z" }
] }
```

- `latitude` (−90…90), `longitude` (−180…180) y `recorded_at` obligatorios; `accuracy` (m) y `speed` (m/s) opcionales.
  `recorded_at` es el momento de la captura, con milisegundos.
- De 1 a **200 puntos** por solicitud.
- **Idempotente**: el par (recorrido, instante) es único; un punto repetido se ignora. `201` `{"stored": n}` con los que se
  guardaron de verdad.
- **Solo se guardan los puntos en que el vehículo cambió de lugar**: un teléfono parado «camina» varios metros (5 a 15 m en la
  calle) alrededor de su posición real, así que el umbral no es fijo: es `max(3 m, min(2,5 × accuracy, 30 m))` respecto del
  **último punto guardado**, y una lectura cuya `speed` (Doppler, mucho más fiable que la posición) sea menor a 0,5 m/s tampoco
  cuenta como movimiento salvo que esté a 50 m o más (`RouteMetrics::onlyMoved`). La app aplica la misma regla antes de enviar
  (`Geo.hasMoved`) y sigue marcando dónde está sin sumar esa lectura a la ruta. Por eso `stored` puede ser menor
  que lo enviado, incluso `0`; la app no debe tratarlo como un error. Aunque no se guarde ninguno, la llamada cuenta como señal
  del camión (se anota en el recorrido), de modo que un camión parado no figura «sin señal».
- `422` `El recorrido ya fue finalizado.`

### 7. `POST /tours/{id}/finish`

```json
{ "observation": "Sin incidencias." }
```

- `observation` obligatoria, máximo 500 caracteres.
- `422` si ya estaba finalizado, o si alguien del personal no registra asistencia ese día (misma regla que el panel:
  `No se puede finalizar: Nombre no registra asistencia el dd/mm/aaaa. Avise a la municipalidad.`).
- Antes de medir, descarta los **saltos aislados del GPS** (una primera lectura guardada de otro lugar, un punto suelto que
  obligaría al camión a ir a más de 162 km/h) y calcula `distance_m` con la ruta restante; un tramo imposible nunca suma
  distancia (`RouteMetrics`).
- Pasa la programación a `finalizado` y deja el movimiento «Programación finalizada» en su historial, a nombre del conductor.
- `200` `{"data": <Recorrido>}` con `finished_at`, `observation` y `distance_m`.

**Recorrido**: `id`, `programming_id`, `started_at`, `finished_at` (`null` en curso), `observation`, `distance_m` (m enteros).

### 8. `GET /tours?month=YYYY-MM`

Recorridos **finalizados** del conductor, del más reciente al más antiguo. `month` es opcional (por defecto el mes
actual) y se valida (`422` si no es `AAAA-MM`). El mes lo da el **día de la programación** (un turno de noche que termina de
madrugada sigue siendo de ese día).

```json
{
  "data": [
    { "id": 77, "programming_id": 41, "date": "2026-11-07",
      "started_at": "2026-11-07T05:56:10-05:00", "finished_at": "2026-11-07T13:57:00-05:00",
      "zone": { "id": 1, "name": "Zona Norte", "place": "José Leonardo Ortiz · Chiclayo" },
      "vehicle": { "id": 1, "name": "Camión 01", "plate": "ABC-123" },
      "distance_m": 34800, "duration_s": 28850, "status": "completado" }
  ],
  "summary": { "tours": 6, "seconds": 140400, "distance_m": 156400 }
}
```

`summary` suma los recorridos del mes sin filtrar por zona (la app filtra por zona localmente).

### 9. `GET /tours/{id}`

Detalle de un recorrido propio: la programación (zona, vehículo, turno), el personal de ese día, la observación y **todos los
puntos en orden cronológico**. `status` es `completado` o `en_curso`.

```json
{ "data": {
  "id": 77, "programming_id": 41, "date": "2026-11-07", "started_at": "…", "finished_at": "…",
  "zone": { … }, "vehicle": { … }, "schedule": { "id": 1, "name": "Mañana", "start": "04:00", "end": "12:00" },
  "crew": [ { "id": 12, "name": "Juan Pérez", "role": "driver", "you": true } ],
  "observation": "Sin incidencias.", "distance_m": 34800, "duration_s": 28850, "status": "completado",
  "points": [ { "latitude": -6.7835, "longitude": -79.8466, "accuracy": 5.0, "speed": 8.3, "recorded_at": "2026-11-07T05:56:15-05:00" } ]
} }
```

### 10. `GET /tours/active`

El recorrido propio **iniciado y sin finalizar**, o `{"data": null}`. (La ruta se declara antes de `tours/{id}` y los
identificadores solo aceptan números.)

### 11. `POST /tours/{id}/pause`

Pone el recorrido en pausa (almuerzo, avería...): la app deja de registrar la ruta y ese tiempo no cuenta como movimiento.

```json
{ "reason": "almuerzo" }
```

`reason` es obligatorio: `almuerzo`, `averia`, `combustible` u `otro`. `201` con `{"data": <Recorrido>}` si abrió la pausa; si ya
estaba en pausa responde `200` con el mismo recorrido (la app puede reintentar sin abrir otra). `422` si el recorrido ya
terminó o el motivo no es válido; `404` si no es suyo.

### 12. `POST /tours/{id}/resume`

Sin cuerpo. Cierra la pausa en curso y devuelve el recorrido (`200`). Si no estaba en pausa no pasa nada (también `200`).
`422` si el recorrido ya terminó.

El **Recorrido** (en `tour` de «hoy», en `start`, `pause`, `resume`, `finish` y `active`) trae además:

```json
{ "paused_at": "2026-11-07T09:30:00-05:00", "pause_reason": "almuerzo", "paused_s": 1200, "incidents_count": 2 }
```

`paused_at` y `pause_reason` son `null` si el recorrido sigue su marcha. **`paused_s` incluye la pausa que sigue abierta (hasta
ahora)**: al retomar un recorrido en pausa la app le resta lo que lleva la abierta. Al finalizar, una pausa abierta se cierra.

### 13. `POST /tours/{id}/incidents`

Reporta una incidencia del recorrido en curso con su ubicación y, si hay, una foto. Va como **formulario con archivo**
(`multipart/form-data`), no como JSON:

| Campo | Obligatorio | Detalle |
|---|---|---|
| `type` | sí | `via_bloqueada`, `falla_vehiculo`, `residuos_acumulados`, `accidente` u `otro` |
| `note` | no | Hasta 300 caracteres; vacía se guarda como nula |
| `latitude`, `longitude` | no | Van juntas; con siete decimales y punto decimal |
| `reported_at` | no | Cuándo ocurrió (ISO 8601); por defecto, ahora |
| `client_uuid` | no | Lo genera la app por reporte: si **reintenta** el envío, el servidor responde `200` con la incidencia que ya guardó y no la duplica |
| `photo` | no | JPEG o PNG de hasta 6 MB (la app la reduce a 1 280 px y calidad 80, unos 300 KB) |

`201` con `{"data": {"id", "type", "type_label", "note", "latitude", "longitude", "reported_at", "has_photo"}}`. `422` si el
recorrido ya terminó o un campo no es válido. **La foto no se baja a la app** (`has_photo` solo dice si hay una): se guarda en
un disco privado y la entrega el panel web a quien tiene permiso.

### Lo que suma el detalle (`GET /tours/{id}`)

```json
{ "paused_s": 2700, "moving_s": 26150, "inside_zone_pct": 96,
  "pauses": [ { "reason": "almuerzo", "reason_label": "Almuerzo o descanso", "started_at": "…", "ended_at": "…", "seconds": 2700 } ],
  "incidents": [ { "id": 5, "type": "via_bloqueada", "type_label": "Vía bloqueada", "note": "Obras", "latitude": -6.78, "longitude": -79.84,
                   "reported_at": "…", "has_photo": true } ] }
```

`moving_s` es la duración sin las pausas. `inside_zone_pct` es el porcentaje de los puntos que están dentro de la zona **o a lo
sumo a 50 m de su borde** (el perímetro se dibuja a mano y el GPS tiene su error; la app usa la misma holgura para avisar que el
vehículo salió de la zona); es `null` si la zona no está dibujada o no hay puntos.

### 14. `GET /tours/{id}/track?after=<id del último punto>` (conductor y ayudante)

El recorrido **para seguirlo en vivo**, con solo los puntos nuevos. Es lo que usa el ayudante, que no maneja el recorrido pero
sí quiere ver por dónde va. Devuelve lo mismo que el servicio 22 (más abajo), sin la calificación. El ayudante solo alcanza los
recorridos de **su cuadrilla**; otro recorrido responde `404`.

---

## Parte del ciudadano

El ciudadano no es una cuenta del personal: vive en la tabla `citizens`, se registra solo y su token tiene la habilidad `citizen`.
Todo lo de `/citizen/*` exige que la cuenta tenga **zona**; sin ella responde `422` `Elija la zona donde vive para ver sus
programaciones.` y la app lleva al ciudadano a elegirla.

### 15. `POST /register`

Pública (con límite de intentos por dirección). Crea la cuenta y deja la sesión abierta.

```json
{ "dni": "71234567", "name": "Ana María", "lastname": "Quispe Rojas", "email": "ana@correo.com",
  "password": "mi-clave-123", "zone_id": 1, "device_name": "app-rsu" }
```

| Campo | Regla |
|---|---|
| `dni` | 8 dígitos, único entre los ciudadanos |
| `name`, `lastname` | Solo letras (con tildes y ñ), espacios, apóstrofo, guion y punto; hasta 100 |
| `email` | Correo válido, **único entre los ciudadanos y las cuentas del sistema** (el ingreso es el mismo para todos); se guarda en minúsculas |
| `password` | De 8 a 72 caracteres |
| `zone_id` | Una zona activa (la que eligió a mano o la que la app detectó con su ubicación) |
| `device_name` | Opcional |

`201` con el mismo cuerpo del ingreso de un ciudadano (`token`, `role: "citizen"`, `citizen`). `422` con `errors` por campo
(`Ya existe una cuenta con ese DNI.`, `Ya existe una cuenta con ese correo.`, `La zona elegida no está disponible. Elija otra.`…).

### 16. `GET /zones`

Pública, para el registro (todavía no hay sesión). Las zonas activas, por nombre, **con su perímetro**: la app las dibuja en el
mapa y, con la ubicación del teléfono, averigua en cuál está el vecino (punto dentro del polígono o a lo sumo a 50 m de su borde,
`util/Zones.kt`). Quien se registra desde otro lugar la elige de la lista.

```json
{ "data": [ { "id": 1, "name": "Zona Norte", "place": "José Leonardo Ortiz · Chiclayo",
              "description": "Comprende los sectores A, B, C y D", "area_km2": 2.41,
              "polygon": [[-6.7800, -79.8500], [-6.7800, -79.8400], [-6.7900, -79.8450]] } ] }
```

### 17. `GET /citizen/me`

`{"data": <Ciudadano>}`: el mismo objeto `citizen` del ingreso (con `zone`, que puede ser `null`).

### 18. `POST /citizen/me` (también acepta `PATCH`)

Cambia la **zona** (si se muda o la eligió mal) y, si se envían, los nombres y apellidos. El DNI y el correo no se cambian desde la
app. Todos los campos son opcionales, pero los que se envían no pueden ir vacíos.

```json
{ "zone_id": 2 }
```

`200` con el ciudadano actualizado. Al cambiar de zona las programaciones y el historial pasan a ser los de la zona nueva, y su aviso
«se acerca el camión» se quita (era de la casa y la zona anteriores). El ciudadano incluye `push_topic` (el tema de Firebase de su zona).

> La app usa **`POST`**: el servidor en línea (IIS) solo deja pasar `GET`, `HEAD` y `POST` al intérprete de PHP y respondía `405`
> a `PATCH`. La ruta sigue aceptando `PATCH` para quien ya la usaba.

### 19. `GET /citizen/programmings?month=YYYY-MM`

Las programaciones del mes (el actual por defecto) **de su zona**, de la más próxima a la más lejana (`422` si `month` no es
`AAAA-MM`).

```json
{ "data": [ {
  "id": 41, "date": "2026-11-17", "status": "programado",
  "schedule": { "id": 1, "name": "Mañana", "start": "06:00", "end": "14:00" },
  "zone": { "id": 1, "name": "Zona Norte", "place": "José Leonardo Ortiz · Chiclayo" },
  "tour": { "id": 77, "state": "running", "started_at": "2026-11-17T06:10:00-05:00", "finished_at": null }
} ] }
```

- El turno es un **rango** (`start`–`end`) y no una hora de paso: el camión no pasa a una hora exacta y no se le promete al vecino
  algo que probablemente no se cumpla.
- `tour` es `null` mientras el camión no ha salido. `tour.state`: `running` (en ruta), `paused` o `finished`.

### 20. `GET /citizen/programmings/{id}`

El detalle de una programación de su zona (la de otra zona responde `404`): lo mismo que el listado más `zone` con
`description`, `area_km2` y `polygon` y el `vehicle`. **El ciudadano no recibe los nombres del conductor ni de los ayudantes** (el
personal los ve solo desde sus propias cuentas).

### 21. `GET /citizen/tours?month=YYYY-MM`

El **historial**: los recorridos finalizados de su zona en el mes (el actual por defecto), del más reciente al más antiguo. El mes
lo da el día de la programación.

```json
{ "data": [ {
  "id": 77, "programming_id": 41, "date": "2026-11-14",
  "started_at": "2026-11-14T06:10:00-05:00", "finished_at": "2026-11-14T13:50:00-05:00",
  "zone": { … }, "schedule": { … }, "vehicle": { … }, "distance_m": 34800, "duration_s": 27600,
  "rating": { "average": 4.5, "count": 8, "mine": { "stars": 5, "comment": "Muy puntuales", "rated_at": "2026-11-14T15:02:00-05:00" } }
} ] }
```

`rating.average` es el promedio de todos los vecinos con un decimal (`null` si nadie calificó); `rating.count`, cuántos calificaron;
`rating.mine`, la calificación de este ciudadano (`null` si todavía no calificó). La app muestra «★ 4,5 (8)».

### 22. `GET /citizen/tours/{id}?after=<id del último punto>`

**El seguimiento del recorrido** de su zona (otra zona responde `404`), con una diferencia según el estado:

- **En curso** (`running` o `paused`): el vecino recibe **solo la posición actual del camión** (`position`) y `points` va **siempre
  vacío**: no se le entrega la ruta que lleva hecha. Con muchos vecinos mirando el mismo camión cada 5 segundos, bajarles a todos la ruta
  completa saturaría el servidor. Además la respuesta se guarda 5 segundos y la comparten todos los de la zona (una sola consulta a la
  base de datos por tanto), y cada vecino tiene un tope de 40 consultas por minuto (`429` al pasarlo).
- **Terminado** (el historial): la ruta completa. Se pide una sola vez al abrirlo; con `after` (el `id` del último punto recibido)
  responde solo con los posteriores. Es la misma respuesta de `GET /tours/{id}/track` (servicio 14).

El personal (conductor y ayudante), en cambio, sí recibe la ruta de un recorrido en curso por `GET /tours/{id}/track`.

```json
{ "data": {
  "id": 77, "programming_id": 41, "date": "2026-11-17", "state": "running",
  "started_at": "2026-11-17T06:10:00-05:00", "finished_at": null, "elapsed_s": 3150,
  "zone": { "id": 1, "name": "Zona Norte", "place": "…", "description": "…", "area_km2": 2.41, "polygon": [[-6.78, -79.85], …] },
  "vehicle": { … }, "schedule": { … },
  "distance_m": null,
  "position": { "latitude": -6.7835, "longitude": -79.8466, "recorded_at": "…", "speed_kmh": 18 },
  "signal_at": "2026-11-17T07:02:30-05:00",
  "points": [ { "id": 901, "latitude": -6.7835, "longitude": -79.8466, "recorded_at": "…" } ],
  "has_more": false,
  "rating": { "average": null, "count": 0, "mine": null },
  "can_rate": false
} }
```

- `state`: `running`, `paused` o `finished`. `elapsed_s` es el reloj de «En curso» (en un recorrido terminado, lo que duró).
- `position` es la **última coordenada guardada** (no es una ubicación en tiempo real); `null` si el camión aún no envía puntos.
- `signal_at`: la última señal del camión. Como el servidor descarta los puntos en que el camión no se movió (servicio 6), **no
  es la hora del último punto**, sino la mayor entre esa y la última vez que su app reportó. La app avisa «Sin señal reciente del
  camión» cuando pasaron varios minutos desde `signal_at` y el recorrido sigue en curso.
- `points` van en orden cronológico; cada uno trae su `id` (el valor para el siguiente `after`). Cada respuesta entrega hasta 5 000
  puntos y `has_more: true` avisa que faltan: la app pide el resto de inmediato. Para el ciudadano con el recorrido en curso va vacío.
- `distance_m` solo se conoce al terminar el recorrido; mientras tanto es `null`.
- `rating` y `can_rate` solo van para el ciudadano (no en `/tours/{id}/track`). `can_rate` es `true` cuando el recorrido ya terminó.
- `driver` y `assistants` (`{"name": "…"}`) van **solo** en `/tours/{id}/track` (conductor y ayudante); el ciudadano no los recibe.

### 23. `POST /citizen/tours/{id}/rating`

Califica el servicio de un recorrido **ya finalizado** de su zona.

```json
{ "stars": 5, "comment": "Muy puntuales" }
```

- `stars` obligatorio, de 1 a 5 (`Elija de 1 a 5 estrellas.`); `comment` opcional, hasta 300 caracteres (vacío se guarda como nulo).
- Una sola calificación por ciudadano y recorrido: si la envía otra vez se **corrige** la anterior.
- `201` si la creó, `200` si la corrigió, con `{"data": {"average", "count", "mine"}}` (el promedio ya actualizado).
- `422` `Solo puede calificar el servicio cuando el recorrido ya terminó.` si sigue en curso; `404` si es de otra zona.

### 24. `GET /citizen/comments`

Los comentarios del ciudadano (del más reciente al más antiguo) y lo que le queda del límite de la hora.

```json
{ "data": [ { "id": 12, "body": "El camión no pasó por mi calle.", "status": "pending", "status_label": "Pendiente",
              "created_at": "2026-11-30T07:15:00-05:00", "images_count": 2, "images": [ { "id": 31 }, { "id": 32 } ],
              "location": { "latitude": -6.771412, "longitude": -79.840988, "accuracy": 13 } } ],
  "quota": { "limit": 5, "used": 2, "remaining": 3, "resets_at": null, "retry_after": null } }
```

`status`: `pending` (pendiente), `reviewing` (en revisión) o `attended` (atendido); lo cambia la municipalidad desde el panel web.
`images` lista las fotos que adjuntó (solo su número: el archivo se pide con el servicio 25 bis) y `location` la ubicación que decidió
adjuntar (`null` si no quiso; `accuracy` es el margen de error del GPS en metros y puede ser `null`).
`quota.resets_at` y `quota.retry_after` (segundos) solo vienen cuando `remaining` es `0`: cuándo podrá enviar otro.

### 25. `POST /citizen/comments`

Envía un comentario (`multipart/form-data`) para que la municipalidad le haga seguimiento.

- `body` obligatorio, de 5 a 1 000 caracteres (se recortan los espacios de los extremos).
- `images[]` opcional, hasta **3** fotos (JPEG, PNG o WebP, hasta 4 MB cada una; la app las reduce a 1 280 px). Se guardan en un
  disco privado y solo las ve el personal del panel.
- `latitude`, `longitude` y `accuracy` opcionales: **la ubicación actual** que el vecino decide adjuntar (interruptor «Adjuntar mi
  ubicación actual», apagado por defecto y vuelve a apagarse después de cada envío). `latitude` (−90 a 90) y `longitude` (−180 a 180)
  van juntas (si falta una, `422`); `accuracy` es la precisión del GPS en metros (0 a 65 535) y se redondea hacia arriba. Se guarda con
  6 decimales. En el panel web la municipalidad la ve en un mapa con el perímetro de su zona; el ciudadano la vuelve a ver en `location`.
- `client_uuid` opcional (UUID): identifica el envío; si se reintenta (se cortó la señal al final) el servidor **no lo duplica ni
  lo cuenta dos veces**: responde `200` con el comentario que ya tenía.
- **Máximo 5 comentarios por hora** (ventana móvil) por ciudadano, para evitar el spam: el sexto responde `429` con
  `message` («Ya envió 5 comentarios en la última hora. Podrá enviar otro en N minutos.»), `quota` y la cabecera `Retry-After`.
- `201` `{"data": <comentario>, "quota": {…}}`. `422` si falta la zona del ciudadano o el texto/fotos no son válidos.
- El servidor guarda **una copia de lo que había en ese momento** (la programación de su zona a esa hora, con conductor, vehículo,
  ayudantes y estado del recorrido) para el seguimiento del panel; el ciudadano nunca ve esos datos.

### 25 bis. `GET /citizen/comments/{comment}/images/{image}`

La foto de **un comentario propio**, para que el ciudadano vuelva a verla en la app (miniaturas en «Mis comentarios» y visor a
pantalla completa). Responde el archivo (`image/jpeg` o `image/png`) con `Cache-Control: private`. Las fotos están en un disco privado
del servidor: solo las abre su dueño; si el comentario es de otro ciudadano, si la foto no pertenece a ese comentario o si no existe
responde `404` (igual en los tres casos). Tope de 120 por minuto. La app guarda las ya descargadas en memoria (no en el teléfono).

### 26. `POST /citizen/devices`

Registra el identificador de **Firebase (FCM)** del teléfono. La app lo envía al ingresar, al abrir la app con la sesión abierta, al
cambiar de zona y cada vez que Firebase renueva el identificador.

```json
{ "token": "<token de FCM, de 20 a 512 caracteres>" }
```

`200` `{"data": {"topic": "zona-4", "enabled": true}}`:

- `topic` es el **tema de Firebase de la zona** del ciudadano (`null` si no tiene zona). La app se suscribe a él para recibir los avisos
  de la zona (§ Notificaciones push) y, al cambiar de zona, pasa al tema nuevo. En un entorno que no es producción lleva un prefijo
  (`local-zona-4`) para que una prueba no avise a vecinos reales (`FCM_TOPIC_PREFIX`).
- `enabled` dice si el servidor puede enviar notificaciones (tiene las credenciales de Firebase). Si es `false` la app avisa que los
  avisos todavía no están disponibles.
- Un mismo teléfono pertenece a una sola cuenta: si otra persona ingresa en él, el identificador pasa a ella. Tope de 20 por minuto.

### 27. `POST /citizen/devices/unregister`

Al cerrar sesión: el servidor olvida ese teléfono (`{"token": "..."}`) y, si al ciudadano no le queda ningún teléfono, **borra también su
aviso «se acerca el camión»** (la casa no queda guardada sin una sesión que la use). `204`. Se hace con `POST` porque el servidor en línea
(IIS) solo deja pasar `GET`, `HEAD` y `POST` al intérprete de PHP. Cerrar sesión (`POST /logout`) también borra su aviso.

### 28. `GET /citizen/truck-alert`

El aviso «avísame cuando el camión se acerque» del ciudadano. Solo cuenta si lo activó **hoy**: el de un día anterior se borra.

```json
{ "data": { "active": true, "radius_m": 300, "valid_on": "2026-11-30", "notified": false,
            "options": [200, 300, 500, 1000], "enabled": true } }
```

### 29. `POST /citizen/truck-alert`

Activa (o reemplaza) el aviso para hoy.

```json
{ "latitude": -6.759, "longitude": -79.842, "radius_m": 300 }
```

- `radius_m` es la distancia **en metros**, en línea recta (el sistema no conoce las calles): `200`, `300`, `500` o `1000` (`422` con otra).
  El mínimo es 200 porque la casa se guarda con un margen de unos 100 m.
- **La casa se guarda aproximada**: el servidor la redondea a 3 decimales (≈ 110 m) sin importar lo que envíe la app, que ya la envía
  redondeada. La ubicación exacta se queda en el teléfono.
- `422` si el ciudadano no tiene zona o todavía no registró un teléfono (`Active las notificaciones de la app para recibir el aviso.`).
- `201` si se creó, `200` si reemplazó uno anterior; responde lo mismo que el `GET`. Tope de 20 por minuto.

### 30. `POST /citizen/truck-alert/cancel`

Quita el aviso y con él la casa guardada. `200` con el mismo objeto (`active: false`). Cambiar de zona (§ 18) también lo quita.

## Notificaciones push (Firebase)

El servidor envía con la **API HTTP v1** de FCM (sin librerías: firma un JWT con la cuenta de servicio). Solo manda **datos** (sin el bloque
`notification`) para que la app arme la notificación (canal, ícono, destino), esté abierta o no, con prioridad alta. Sin credenciales
(`FCM_CREDENTIALS`) no envía nada y el resto del sistema funciona igual. Todo se envía después de responder: nadie espera a Google.

Cada mensaje trae `type`, `title`, `body`, `zone_id` (y `tour_id` o `distance_m` según el tipo):

| `type` | A quién | Cuándo |
|---|---|---|
| `tour_started` | tema de la zona | el conductor inicia el recorrido |
| `tour_finished` | tema de la zona | el recorrido termina (desde la app o el panel) |
| `schedule_changed` | tema de la zona | se cambia el **turno** de una programación; una sola vez cada 10 min por zona aunque el cambio masivo toque muchas |
| `truck_near` | solo el vecino que activó el aviso (a todos sus teléfonos) | el camión **se acerca** a su casa a la distancia que eligió |

**`truck_near` solo sale cuando el camión se ACERCA.** Con cada lote de puntos del conductor el servidor mide la distancia en línea recta
a la casa de cada aviso de hoy de esa zona y avisa **una sola vez** cuando la distancia es **menor o igual a la elegida** Y **menor que la
del punto anterior en más de 5 m** (el GPS tiembla unos metros). Si el camión aparece dentro de la distancia pero se aleja (pasó por una
calle paralela), no avisa; la primera medición solo sirve de referencia. Si Firebase falla, no se da por avisado y se reintenta con el
siguiente lote. Los teléfonos que Firebase ya no reconoce se borran solos. El aviso vale solo el día que se activa.

La app ignora un aviso de zona (`zone_id`) distinto de la zona actual del ciudadano (cambió de zona y el mensaje venía en camino).

## Base de datos

```
tours       id, programming_id (único, FK con borrado en cascada), driver_id (FK), started_at, finished_at null,
            observation null (500), distance_m default 0, timestamps
tourpoints  id, tour_id (FK, cascada), latitude decimal(10,7), longitude decimal(10,7), accuracy null, speed null,
            recorded_at datetime(3);  único (tour_id, recorded_at)
incidents   id, tour_id (FK, cascada), type, note null (300), latitude null, longitude null, photo_path null,
            client_uuid null, reported_at, timestamps;  único (tour_id, client_uuid)
tourpauses  id, tour_id (FK, cascada), reason, started_at, ended_at null (abierta = en curso), timestamps
citizens    id, dni (8, único), name, lastname, email (único), password (cifrada), zone_id null (FK a zones, null si se elimina la zona),
            status default true, timestamps
tour_ratings id, tour_id (FK, cascada), citizen_id (FK, cascada), stars (1 a 5), comment null (300), timestamps;
            único (tour_id, citizen_id)
citizen_comments        id, citizen_id (FK, cascada), zone_id/programming_id/tour_id null (FK, null al borrarse), body, context json null
                        (copia de la programación, el conductor y el vehículo de ese momento), status default pending
                        (pending, reviewing, attended), reviewed_by null, reviewed_at null, client_uuid null,
                        latitude/longitude decimal(10,7) null y location_accuracy (metros) null (la ubicación que adjuntó), timestamps;
                        único (citizen_id, client_uuid)
citizen_comment_images  id, citizen_comment_id (FK, cascada), path (disco privado, no público), timestamps
device_tokens           id, citizen_id (FK, cascada), token (único, hasta 512), platform default android, timestamps
truck_alerts            id, citizen_id (único, FK, cascada), zone_id (FK, cascada), latitude/longitude decimal(9,6) (REDONDEADAS a ≈ 110 m),
                        radius_m, valid_on (solo vale ese día), last_distance_m null (para saber si se acerca), notified_at null, timestamps
```

Migraciones: `2026_11_07_000001_create_tours_tables`, `2026_11_08_000001_create_incidents_and_tourpauses_tables`,
`2026_11_16_000001_create_citizens_and_tour_ratings_tables`, `2026_11_30_000001_create_citizen_comments_tables`,
`2026_12_01_000001_create_push_tables` y `2026_12_01_000002_add_location_to_citizen_comments` (idempotentes). En el servidor hay que
correr `php artisan migrate --force` después de actualizar el código.

## Efectos en el panel web

Una programación con el recorrido ya iniciado desde la app:

- **no se puede modificar** (ni «Modificar», ni cambio masivo, ni revertir un cambio anterior) ni **eliminar**: el
  conductor y su vehículo ya están en la calle;
- si el panel la **finaliza** mientras el recorrido sigue en curso (por ejemplo, el conductor perdió el teléfono), el
  recorrido se cierra junto con ella (`Recorrido cerrado desde el panel al finalizar la programación.`).

Lo que suma el ciudadano: el panel muestra cómo calificaron los vecinos cada recorrido (promedio y comentarios, en el detalle del
recorrido), y el botón «Ver recorrido» de **Programaciones** abre el recorrido de esa programación, en vivo o pasado.

## Seguridad entre las dos APIs

La API de la app Flutter del compañero (`/auth/*`, `/driver/*`, `/routes/*`) usa el middleware `account.user`: solo acepta tokens de
cuentas del sistema. Un token de ciudadano no la abre, porque el número de un ciudadano podría coincidir con el de un usuario.
A su vez, `/citizen/*` solo acepta tokens con la habilidad `citizen`, y lo del conductor, solo `driver`.
