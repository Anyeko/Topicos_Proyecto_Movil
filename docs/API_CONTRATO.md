# API de la app del conductor

Servicios que el sistema web (Laravel, proyecto `nuevo_proyecto`) ofrece a la app móvil. **Ya están implementados y
probados**; la app los consume en `RemoteRepository` / `RsuApi`. Este documento describe lo que hace el servidor.

Código en el proyecto web: `routes/api.php`, `app/Http/Controllers/Api/V1/` (`AuthController`, `ProgrammingController`,
`TourController`), `app/Http/Resources/Api/`, reglas en `app/Support/TourRules.php`, `TourFinisher.php` y
`RouteMetrics.php`. Pruebas: `tests/Feature/Api/` y `tests/Feature/Admin/ProgrammingTourTest.php`.

## Reglas generales

| Tema | Acuerdo |
|---|---|
| Base | `/api/v1` (la dirección del servidor es configuración interna de la app: `apiBaseUrl` en `local.properties`) |
| Formato | JSON, UTF-8, campos en `snake_case`. La API **siempre responde JSON**, aunque el cliente no mande `Accept` |
| Autenticación | Laravel Sanctum con token personal (habilidad `driver`). Cada llamada, salvo `login`, lleva `Authorization: Bearer <token>` |
| Zona horaria | `America/Lima`. Fechas `yyyy-MM-dd`; instantes en ISO 8601 con desfase (`2026-11-07T05:38:00-05:00`); horas de asistencia `HH:mm` en hora de Lima |
| Respuestas | Un recurso va en `{"data": …}`; una lista, en `{"data": [ … ]}` |
| Errores | `{"message": "…"}` y, en validaciones, `{"message": "…", "errors": {"campo": ["…"]}}`. El `message` está en español y la app lo muestra tal cual. Nunca lleva rastro de excepciones, ni con `APP_DEBUG` |
| Sesión vencida | `401` `Su sesión terminó. Ingrese de nuevo.`: la app cierra la sesión y vuelve al ingreso |
| No existe / no es suyo | `404` `No se encontró lo que busca.` (igual en los dos casos, para no revelar qué números existen) |
| Quién la usa | Solo **conductores** (personal con tipo «Conductor»), activos. Una cuenta del panel o un ayudante con un token válido recibe `403` |

Un conductor **solo ve y modifica lo suyo**: las programaciones donde él es el conductor y los recorridos que él inició.

## Servicios

### 1. `POST /login`

```json
{ "email": "juan.perez@rsu.test", "password": "••••••••", "device_name": "app-conductor" }
```

`200`:

```json
{
  "token": "7|u3Jq…",
  "driver": { "id": 12, "name": "Juan", "lastname": "Pérez", "full_name": "Juan Pérez",
              "dni": "12345678", "email": "juan.perez@rsu.test", "phone": "987654321", "license": "Q12345678" }
}
```

- `422` `Correo o contraseña incorrectos.` — igual para un correo que no existe y para una clave errónea.
- `403` (solo si la clave es correcta, para no revelar nada a un desconocido): `Su cuenta no tiene perfil de conductor.`,
  `Su cuenta está inactiva. Consulte con la municipalidad.` o `Su contrato no está vigente. Consulte con la municipalidad.`
  (se exige un contrato activo hoy: `User::contractOn`).
- `429` `Demasiados intentos. Espere un minuto e intente de nuevo.` — 5 intentos por minuto por correo y dirección.
- Un solo token por dispositivo (`device_name`): al volver a ingresar se reemplaza el anterior.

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

## Base de datos

```
tours       id, programming_id (único, FK con borrado en cascada), driver_id (FK), started_at, finished_at null,
            observation null (500), distance_m default 0, timestamps
tourpoints  id, tour_id (FK, cascada), latitude decimal(10,7), longitude decimal(10,7), accuracy null, speed null,
            recorded_at datetime(3);  único (tour_id, recorded_at)
incidents   id, tour_id (FK, cascada), type, note null (300), latitude null, longitude null, photo_path null,
            client_uuid null, reported_at, timestamps;  único (tour_id, client_uuid)
tourpauses  id, tour_id (FK, cascada), reason, started_at, ended_at null (abierta = en curso), timestamps
```

Migraciones: `2026_11_07_000001_create_tours_tables` y `2026_11_08_000001_create_incidents_and_tourpauses_tables` (idempotentes).

## Efectos en el panel web

Una programación con el recorrido ya iniciado desde la app:

- **no se puede modificar** (ni «Modificar», ni cambio masivo, ni revertir un cambio anterior) ni **eliminar**: el
  conductor y su vehículo ya están en la calle;
- si el panel la **finaliza** mientras el recorrido sigue en curso (por ejemplo, el conductor perdió el teléfono), el
  recorrido se cierra junto con ella (`Recorrido cerrado desde el panel al finalizar la programación.`).
