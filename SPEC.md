# Bitácora: especificación de la app Android

19-11-2026

## 1. Cómo usar este documento con Claude Code

Guarda este documento como `SPEC.md` en la raíz del proyecto y pídele a Claude Code que lo implemente por fases (sección 15), probando cada fase en tu teléfono antes de pasar a la siguiente.

1. Crea el proyecto vacío en Android Studio: New Project → Empty Activity, lenguaje Kotlin, minimum SDK API 26 y build en Kotlin DSL. Nombre `Bitácora`, paquete `cl.francisco.bitacora`. Así Gradle, el wrapper y el SDK quedan alineados con lo que tienes instalado.
2. Exporta este documento a Markdown y guárdalo como `SPEC.md` en la raíz del proyecto.
3. Abre Claude Code en esa carpeta y pega el prompt de abajo.
4. Avanza una fase a la vez. Cada una termina compilando, con tests en verde y algo que puedes probar en el teléfono (Run en Android Studio, o `./gradlew installDebug` con depuración USB).
5. Si cambias una decisión, actualiza primero `SPEC.md` y después pide el cambio. El documento manda sobre el código.

Prompt inicial:

```text
Lee SPEC.md completo antes de escribir código. Es la especificación de Bitácora, una app Android personal.

1. Crea CLAUDE.md con: resumen del proyecto, stack, estructura de paquetes, las convenciones de la sección 7 y los comandos para compilar y testear.
2. Muéstrame un plan breve de las fases 0 y 1 (sección 15) y espera mi OK.
3. Implementa solo esas fases. Cierra cada una con ./gradlew testDebugUnitTest lintDebug assembleDebug en verde.
4. Si algo de la spec es ambiguo o se contradice, pregúntame en vez de suponer.
```

Para las fases siguientes basta con: "Sigue con la fase N de SPEC.md, mismas reglas".

## 2. Visión y alcance

Bitácora guarda cuándo hiciste algo, qué pasó y cuándo toca de nuevo, y te avisa a tiempo. Es una app personal: sin cuentas, sin servidor y con los datos solo en el teléfono.

Tiene que responder en segundos preguntas como estas:

- ¿Cuándo cambié el filtro de la ducha y cuándo me toca?
- ¿A cuántos km fue el último cambio de aceite, dónde y cuánto pagué?
- ¿Cuándo fui al dentista, por qué y qué me dijeron?
- ¿Dónde está el PDF del último examen?

### Objetivos de la v1

- Registrar algo en menos de 30 segundos: fecha, detalle, resultado, lugar, costo, km y adjuntos. Solo la actividad y la fecha son obligatorias.
- Historial por elemento y búsqueda en todo lo registrado.
- Recordatorios opcionales: repetidos (cada 6 meses, cada 10.000 km o lo que ocurra primero) o de una sola vez (control en 3 meses), con hora opcional.
- Avisos en el teléfono aunque la app esté cerrada, y un widget opcional con los próximos vencimientos.
- Respaldo automático de Android y exportación manual a un .zip.

### Fuera de alcance

- Cuentas, sincronización, versión web o iOS.
- Compartir datos con otras personas.
- Publicar en Play Store: se instala directo desde Android Studio, aunque nada del diseño lo impide más adelante.

### Ejemplos de uso

| Elemento | Actividad | Qué se registra | Recordatorio |
| --- | --- | --- | --- |
| Filtro de ducha | Cambio de filtro | Fecha, marca, costo, foto | Cada 6 meses desde el último cambio |
| Auto | Cambio de aceite y filtro | Fecha, km, taller, costo, foto de la boleta | Cada 6 meses o 10.000 km, lo que ocurra primero |
| Auto | Revisión técnica | Fecha, resultado, PDF del certificado | Cada 12 meses |
| Dentista | Control | Motivo, qué se hizo, indicaciones | Cada 6 meses |
| Médico general | Consulta | Motivo, diagnóstico, indicaciones, PDF de exámenes | Una vez: control en 3 meses |
| Dentista | Sin registro | Nada todavía | Una vez: el 05-12 a las 15:30, con aviso el día antes y 2 horas antes |

## 3. Conceptos del dominio

Todo cuelga de un elemento (el auto, la ducha, el dentista). Cada vez que haces algo queda un registro de una actividad, y si esa actividad se repite, la app mantiene su recordatorio al día sola.

*Diagrama en el documento original: modelo de dominio · 7 conceptos.*

Un registro siempre pertenece a una actividad de un elemento. Si la actividad se repite, la app mantiene al día su único recordatorio automático.

| Concepto en la app | En el código | Qué es | Ejemplo |
| --- | --- | --- | --- |
| Categoría | `Category` | Agrupa elementos. Puede marcarse como sensible. | Hogar, Vehículos, Salud, Mascotas |
| Elemento | `Item` | La cosa, lugar o servicio al que le haces seguimiento. Puede llevar contador. | Auto, Filtro de ducha, Dentista |
| Actividad | `Task` | Lo que se le hace a un elemento. Puede repetirse por tiempo, por contador o por ambos. | Cambio de aceite cada 6 meses o 10.000 km; Choque, que no se repite |
| Registro | `Entry` | Una vez concreta en que hiciste una actividad. | 10-07-2026, aceite a 45.400 km, $42.990 |
| Recordatorio | `Reminder` | Aviso pendiente. Automático (lo calcula una actividad que se repite) o manual (fecha, y hora si quieres, que pones tú). | Cambio de filtro el 19-05-2027; control con el traumatólogo en 3 meses |
| Lectura de contador | `MeterReading` | Valor del contador en una fecha. Permite proyectar cuándo llegarás a un km. | 45.400 km el 10-07-2026 |
| Adjunto | `Attachment` | Foto o PDF copiado dentro de la app y asociado a un registro. | Boleta del taller, PDF de exámenes |

Reglas que amarran el modelo:

- Un registro siempre tiene elemento, actividad y fecha. Si al registrar escribes una actividad que no existe, se crea sin repetición.
- Una actividad que se repite tiene como máximo un recordatorio automático pendiente, recalculado cada vez que cambian sus registros.
- Un recordatorio manual vale por la fecha que pusiste y nunca se recalcula.
- La actividad se llama `Task` en el código porque `Activity` choca con la clase de Android.

## 4. Requisitos funcionales

La app cubre 34 requisitos en diez áreas (la v1 tenía 33; RF-34 llegó en la fase 12). Cada uno está escrito para poder verificarlo tal cual, sin interpretación.

### Elementos

- **RF-01 Crear y editar elementos.** Nombre (obligatorio, máximo 60 caracteres), categoría (obligatoria), emoji (por defecto el de la categoría), notas y contador opcional con unidad: km, horas o texto libre de hasta 10 caracteres. La unidad no se puede cambiar si ya hay lecturas.
- **RF-02 Crear desde plantilla.** Elegir una plantilla (sección 13) crea el elemento con sus actividades e intervalos y abre "Punto de partida": por cada actividad que se repite pregunta cuándo fue la última vez, y a cuántos km si aplica. Cada respuesta crea un registro con detalle "Registro inicial". En los documentos pregunta cuándo vencen y crea un recordatorio manual (sección 13). Antes de guardar, "Cambiar" permite ajustar la repetición y el aviso anticipado de cada actividad (por ejemplo, cada 8 meses en vez de 3). Todo es opcional.
- **RF-03 Archivar y eliminar.** Archivar oculta el elemento y silencia sus recordatorios sin borrar el historial; desarchivar los reactiva. Eliminar pide confirmación indicando cuántos registros y adjuntos se borran, y borra también los archivos.
- **RF-04 Lista de elementos.** Agrupada por categoría y con búsqueda por nombre. Cada fila muestra la última actividad ("Cambio de filtro · hace 4 meses") y el próximo vencimiento con su estado.

### Actividades

- **RF-05 Crear y editar actividades.** Nombre único dentro del elemento, sin distinguir mayúsculas ni tildes. Repetición opcional por tiempo (cada N días, semanas, meses o años) y, si el elemento tiene contador, por cantidad (cada N km). Aviso anticipado de 0, 1, 3, 7, 14 o 30 días. Interruptor "Recordarme" y opción "Si se me pasa": volver a avisar cada tantos días (el valor de Ajustes) o no volver a avisar. El formulario resume en una frase cuándo avisará (sección 9).
- **RF-06 Eliminar o combinar.** Una actividad sin registros se elimina con confirmación. Con registros, se ofrece combinarla con otra del mismo elemento: se mueven sus registros y recordatorios, y luego se elimina.

### Registros

- **RF-07 Crear registro.** Campos: actividad (autocompleta las del elemento; un nombre nuevo crea la actividad), fecha (hoy por defecto, nunca futura), detalle ("¿Qué se hizo o de qué se trató?"), resultado, lugar o profesional (autocompleta valores usados antes), costo en pesos, lectura del contador si el elemento tiene, y adjuntos. Obligatorios: actividad y fecha.
- **RF-08 Igual que la última vez.** Al elegir una actividad con registros previos aparece el chip "Igual que la última vez", que copia lugar y costo del último registro.
- **RF-09 Próximo recordatorio dentro del formulario.**
  - Si la actividad se repite, muestra la fecha calculada ("Se recordará el 19-05-2027") o la doble condición ("10-01-2027 o 55.400 km, lo que ocurra primero"), con el enlace "Cambiar repetición".
  - Si no se repite, ofrece "Sin recordatorio" (por defecto), "Repetir cada…" (configura la repetición de la actividad) y "Recordar una vez el…" (fecha y hora opcional, con atajos de 1 semana, 1, 3 y 6 meses y 1 año).
  - Si la actividad tiene recordatorios manuales pendientes, ofrece marcarlos como hechos, con las casillas marcadas por defecto.
- **RF-10 Editar y eliminar registros.** Cualquier cambio recalcula al instante el recordatorio automático de la actividad (5.5). Eliminar borra también sus adjuntos y su lectura de contador.
- **RF-11 Detalle de registro.** Todos los campos, miniaturas de adjuntos, editar, eliminar y compartir como texto.
- **RF-34 Lo hice hoy.** En el detalle del elemento, cada actividad que se repite tiene el botón "Lo hice hoy": crea un registro con fecha de hoy y sin más datos, recalcula la próxima fecha y ofrece "Deshacer" por unos segundos. Las que se repiten por km solo ofrecen "Registrar…", porque necesitan la lectura.

### Recordatorios

- **RF-12 Recordatorio manual.** Título, elemento, actividad opcional, fecha, hora opcional, aviso anticipado y nota. Con hora se elige además cuánto antes avisar: a la hora, 15 o 30 minutos, o 1, 2 o 3 horas antes (1 hora por defecto). Se crea desde el elemento o desde el formulario de registro.
- **RF-13 Pantalla Próximos.** Todos los recordatorios pendientes de elementos no archivados, ordenados por fecha efectiva y agrupados en Vencidos, Hoy, Próximos 7 días, Próximos 30 días, Más adelante y Sin fecha estimada.
- **RF-14 Acciones.** Registrar (abre el formulario con elemento, actividad y fecha de hoy) y Posponer (1 día, 1 semana, 1 mes o una fecha; solo si está Pronto, Hoy o Vencido). Los manuales además se marcan como hechos, se editan o se eliminan. En los automáticos, "Dejar de recordar" apaga el interruptor de la actividad, con confirmación.
- **RF-15 Actividad sin historial.** Una actividad que se repite pero no tiene registros aparece en su elemento como "Sin registros: anota la última vez" y no genera recordatorio.

### Contador (km)

- **RF-16 Actualizar contador.** Botón "Actualizar km" en el elemento, sin crear un registro. Si el valor es menor que una lectura anterior, avisa y permite guardar igual.
- **RF-17 Resumen del contador.** El elemento muestra el valor actual, la fecha de la última lectura y el uso promedio ("\~30 km/día") cuando se puede calcular.
- **RF-18 Lectura vieja.** Si hay un recordatorio por km pendiente y la última lectura tiene más de 30 días, el elemento y su tarjeta en Próximos piden actualizar el km.

### Adjuntos

- **RF-19 Adjuntar.** Fotos desde la cámara o la galería (varias a la vez) y PDFs desde el selector de archivos. Máximo 10 por registro y 20 MB por archivo.
- **RF-20 Ver y quitar.** Fotos a pantalla completa con zoom, PDFs con la app del sistema y opción de quitar un adjunto.

### Historial y búsqueda

- **RF-21 Historial global.** Todos los registros, más nuevos primero, agrupados por mes y filtrables por categoría y elemento.
- **RF-22 Búsqueda.** Sin distinguir mayúsculas ni tildes, sobre elemento, actividad, detalle, resultado y lugar: "medico" encuentra "Médico".
- **RF-23 Gasto.** El elemento muestra lo gastado este año y el total histórico.

### Notificaciones

- **RF-24 Avisos.** Según las reglas de 5.8, a la hora configurada (09:00 por defecto), con la app cerrada y después de reiniciar el teléfono. Los recordatorios con hora avisan además a la hora exacta (5.11).
- **RF-25 Acciones en la notificación.** Tocarla abre el elemento; botones "Registrar" y "Posponer 1 semana".
- **RF-26 Permiso.** Se pide al crear el primer recordatorio, no al abrir la app. Si está denegado, Próximos muestra un aviso con acceso a los ajustes del sistema.

### Respaldo y ajustes

- **RF-27 Exportar.** Todo a un .zip con datos y adjuntos, guardado donde elijas (incluido Google Drive, desde el selector del sistema).
- **RF-28 Importar.** Un .zip exportado reemplaza todos los datos, previa confirmación con un resumen de lo que trae.
- **RF-29 Recordatorio de respaldo.** Si el último respaldo tiene más de 30 días, Próximos muestra un aviso discreto con el botón "Exportar".
- **RF-30 Ajustes.** Hora de aviso, repetición de avisos vencidos, aviso anticipado por defecto, bloqueo, ocultar en apps recientes, tema, categorías, respaldo y "Probar notificación".
- **RF-31 Categorías.** Crear, renombrar, cambiar emoji, marcar como sensible y reordenar. Solo se elimina una categoría vacía.
- **RF-32 Bloqueo.** Opcional, con huella o el bloqueo del teléfono, al abrir la app y al volver después de más de 1 minuto en segundo plano.

### Widget

- **RF-33 Widget opcional.** La app trae un widget para la pantalla de inicio con los próximos 3 vencimientos, pero solo aparece si lo agregas. Ajustes tiene un botón "Agregar widget a la pantalla de inicio". Tocar un vencimiento abre su elemento y el botón "+" abre Registrar.

## 5. Reglas de negocio

Manda la fecha efectiva: la próxima fecha por tiempo o la proyectada por km, la que llegue primero. Todas estas reglas viven en el dominio, en Kotlin puro, y se prueban con tests unitarios (sección 14).

### 5.1 Próxima fecha por tiempo

- `dueDate = fecha del último registro + intervalo`, con `LocalDate.plusDays`, `plusWeeks`, `plusMonths` o `plusYears`.
- `plusMonths` ajusta al último día válido del mes: 31-08-2026 + 6 meses = 28-02-2027.
- El último registro es el de mayor fecha; si hay empate, el de mayor `createdAt`.

### 5.2 Próximo valor del contador

- `dueMeter = lectura del último registro + intervalo de km`.
- Si ese registro no tiene lectura, se usa la última lectura del elemento con fecha igual o anterior. Si no hay ninguna, `dueMeter = null` y solo aplica la fecha.

### 5.3 Proyección por km

1. Ordenar las lecturas del elemento por fecha (con empate, la de mayor valor queda después). La última es `last`.
2. Tomar las lecturas de los 365 días anteriores a `last`. Si son menos de 2, agregar la lectura más reciente anterior a ese rango. La más antigua del conjunto es `first`.
3. No hay proyección si hay menos de 2 lecturas, si entre `first` y `last` hay menos de 14 días o si el valor no subió.
4. `ritmo = (last.valor − first.valor) / días entre ambas`, en km por día con decimales.
5. Si `last.valor ≥ dueMeter`, la fecha por km es la de la primera lectura que alcanzó `dueMeter`: ya se cumplió.
6. Si no, `meterDate = last.fecha + ceil((dueMeter − last.valor) / ritmo)` días.

### 5.4 Fecha efectiva

- Con fecha por tiempo y por km: la menor de las dos. Con una sola: esa.
- Con ninguna (repetición solo por km y sin proyección posible): queda "Sin fecha estimada", no se notifica y la tarjeta muestra cuántos km faltan.
- En los manuales: la fecha que pusiste.
- Posponer no cambia la fecha efectiva; solo guarda `snoozedUntil`.

Ejemplo con la actividad "cada 6 meses o 10.000 km" y el cambio de aceite registrado el 10-07-2026 a 45.400 km:

| Caso | Lecturas | Ritmo | Por tiempo | Por km (55.400) | Efectiva |
| --- | --- | --- | --- | --- | --- |
| Uso normal | 40.000 el 10-01-2026 y 45.400 el 10-07-2026 | 29,8 km/día | 10-01-2027 | 11-06-2027 | 10-01-2027, gana la fecha |
| Uso intenso | 34.540 el 10-01-2026 y 45.400 el 10-07-2026 | 60 km/día | 10-01-2027 | 24-12-2026 | 24-12-2026, gana el km |

### 5.5 Recálculo del recordatorio automático

Corre dentro de una transacción cada vez que se crea, edita o elimina un registro de la actividad, cuando se edita la actividad y, para todas las actividades del elemento, cuando cambia una lectura del contador.

1. Si la actividad no se repite o tiene el interruptor apagado: borrar su recordatorio automático, si existe. Fin.
2. Buscar el último registro. Si no hay: borrar el recordatorio automático. Fin.
3. Calcular `dueDate` y `dueMeter` (5.1 y 5.2) y copiar `advanceDays` de la actividad.
4. Si el recordatorio no existe, crearlo con `source = AUTO`, `status = PENDING` y `baseEntryId` igual al último registro.
5. Si existe y cambió `dueDate`, `dueMeter`, `advanceDays` o `baseEntryId`: actualizarlo y limpiar `snoozedUntil` y `lastNotifiedOn`. Si nada cambió, no se toca.

Los automáticos nunca pasan a `DONE`: se cumplen registrando, y eso mueve la fecha. Los de elementos archivados no se borran; solo quedan fuera de Próximos y de los avisos.

### 5.6 Recordatorios manuales

- Estados `PENDING` y `DONE`. Al completarse se guarda `completedAt` y, si se cerró desde un registro, `completedByEntryId`. Eliminar los borra.
- Al guardar un registro nuevo, el formulario lista los manuales pendientes de esa actividad que existían antes de abrirlo y marca como hechos los que queden con la casilla marcada.

### 5.7 Estado visible

Con fecha efectiva `d`, hoy `t` y aviso anticipado de `a` días:

| Estado | Condición | Color |
| --- | --- | --- |
| Vencido | `t > d` | Crítico |
| Vence hoy | `t = d` | Advertencia |
| Pronto | `0 < d − t ≤ max(a, 7)` | Advertencia |
| Al día | Cualquier otro caso con fecha | Neutro |
| Sin fecha estimada | `d` desconocida | Neutro |

El estado siempre se muestra con texto, no solo con color.

### 5.8 Cuándo se avisa

`NoticePlanner.plan(today, reminders, settings)` es una función pura que corre una vez al día (sección 8). Considera los recordatorios pendientes de elementos no archivados con fecha efectiva `d` conocida. Sea `L` = `lastNotifiedOn`, `w = d − a` y `r` = días entre avisos de vencidos (0 = no repetir). Se evalúan en orden y gana la primera regla que aplica.

*Diagrama en el documento original: avisos de un recordatorio · aviso anticipado y repetición de 7 días.*

Si el teléfono estuvo apagado el día de un aviso, la siguiente revisión lo recupera una sola vez. Reglas:

1. `snoozedUntil > today`: nada.
2. `today < w`: nada.
3. `snoozedUntil ≤ today` y (`L` nulo o `L < snoozedUntil`): avisar, con el tipo que corresponda a `today` frente a `d`.
4. `w ≤ today < d`, `a > 0` y (`L` nulo o `L < w`): aviso anticipado.
5. `today = d` y (`L` nulo o `L < d`): aviso "vence hoy".
6. `today > d` y (`L` nulo o `L < d`): aviso "vencido". Recupera un aviso perdido.
7. `today > d`, `r > 0` y `today − L ≥ r`: aviso "vencido".

`r` sale de Ajustes, salvo en el recordatorio automático de una actividad con "Si se me pasa: no volver a avisar" (`tasks.repeat_overdue` falso), donde vale 0. Los recordatorios manuales siempre usan el de Ajustes.

Al publicar se guarda `lastNotifiedOn = today`. Si el teléfono estuvo apagado varios días, sale un solo aviso y no uno por cada día perdido. Los recordatorios con hora suman un aviso a la hora exacta (5.11).

### 5.9 Validaciones

| Dato | Regla |
| --- | --- |
| Fecha de registro | No posterior a hoy |
| Intervalo de tiempo | Entero de 1 a 999, con unidad `DAYS`, `WEEKS`, `MONTHS` o `YEARS`; valor y unidad van juntos |
| Intervalo de contador | Entero mayor que 0, solo si el elemento tiene contador |
| Lectura de contador | Entero mayor o igual a 0 |
| Costo | Entero en pesos, de 0 a 999.999.999 |
| Aviso anticipado | Entero de 0 a 365 |
| Nombre de actividad | Único dentro del elemento, comparando el texto normalizado |
| Nombre de elemento | De 1 a 60 caracteres |

### 5.10 Normalización y formatos

- Texto normalizado para búsqueda y unicidad: `Normalizer.normalize(s, NFD)`, quitar las marcas diacríticas (`\p{Mn}`), pasar a minúsculas con `Locale.ROOT` y aplicar `trim`. "Médico" y "MEDICO" quedan como "medico".
- Fechas con `Locale.forLanguageTag("es-CL")`: cortas como 19-05-2027 y relativas como "hoy", "mañana", "en 3 días", "hace 2 meses" o "vencido hace 5 días".
- Números con punto de miles: 45.400 km y $42.990.

### 5.11 Recordatorios con hora

La hora es opcional y solo existe en los recordatorios manuales; los automáticos siguen siendo por día. Sin hora, todo funciona igual que antes.

- Con hora siguen valiendo las reglas por día de 5.8, con textos como "Mañana a las 15:30" u "Hoy a las 15:30". Además se suma un aviso exacto en `noticeAt = fecha + hora − advanceMinutes`, calculado en la zona horaria actual del teléfono.
- `advanceMinutes` puede ser 0, 15, 30, 60, 120 o 180, y por defecto es 60. Al poner hora, el aviso anticipado en días se sugiere en 1 (el día antes).
- El aviso exacto sale una sola vez y queda marcado en `timedNotifiedAt`. Si el teléfono estaba apagado en `noticeAt` y se enciende antes de la hora del recordatorio, el aviso sale apenas se reprograma; si se enciende después, se omite.
- Cambiar fecha, hora o anticipación limpia `timedNotifiedAt` y reprograma la alarma. Completar o eliminar el recordatorio, archivar su elemento o posponerlo más allá de su fecha la cancela.
- El estado visible (5.7) sigue siendo por día.

Ejemplo: hora al dentista el 05-12-2026 a las 15:30, con aviso anticipado de 1 día y aviso 2 horas antes.

| Cuándo | Aviso |
| --- | --- |
| 04-12 a las 09:00 | Mañana a las 15:30 |
| 05-12 a las 09:00 | Hoy a las 15:30 |
| 05-12 a las 13:30 | En 2 horas, a las 15:30 |

## 6. Modelo de datos

Siete tablas en SQLite con Room, versión 2 y esquema exportado. La versión 2 (fase 12) agrega `tasks.repeat_overdue` con una `AutoMigration` de 1 a 2. Los ajustes van aparte, en DataStore.

Convenciones:

- `id`: `INTEGER` autogenerado (`Long` en Kotlin).
- Fechas de calendario: `LocalDate` guardado como `epochDay` (`INTEGER`). Instantes: `Instant` en milisegundos epoch.
- Enums como `TEXT` con su nombre.
- Columnas `*_norm`: texto normalizado (5.10) que mantiene el repositorio.
- Todas las FK con índice. `exportSchema = true`, con los esquemas en `app/schemas/`.
- `JournalMode.TRUNCATE`, para que el respaldo automático copie un solo archivo consistente (sección 11).

### categories

| Columna | Tipo | Notas |
| --- | --- | --- |
| id | Long PK |  |
| name | TEXT | Obligatorio |
| name\_norm | TEXT | Único |
| emoji | TEXT | Obligatorio |
| is\_sensitive | BOOLEAN | Oculta detalles en la pantalla bloqueada |
| sort\_order | INTEGER |  |
| created\_at, updated\_at | Instant |  |

Semilla al crear la base (`RoomDatabase.Callback.onCreate`): las categorías sugeridas de la sección 13, en su orden y con su emoji. Las que falten después (borradas, renombradas o de una versión anterior de la app) aparecen como sugeridas en Categorías.

### items

| Columna | Tipo | Notas |
| --- | --- | --- |
| id | Long PK |  |
| category\_id | FK → categories | `RESTRICT` |
| name, name\_norm | TEXT | Índice en `name_norm` |
| emoji | TEXT nulo | Nulo = el de la categoría |
| notes | TEXT nulo |  |
| meter\_unit | TEXT nulo | Nulo = sin contador; "km", "h" o texto libre |
| archived | BOOLEAN | `false` por defecto |
| created\_at, updated\_at | Instant |  |

### tasks

| Columna | Tipo | Notas |
| --- | --- | --- |
| id | Long PK |  |
| item\_id | FK → items | `CASCADE` |
| name, name\_norm | TEXT | Único por (`item_id`, `name_norm`) |
| interval\_value | INTEGER nulo | De 1 a 999 |
| interval\_unit | TEXT nulo | `DAYS`, `WEEKS`, `MONTHS` o `YEARS`; nulo junto con `interval_value` |
| meter\_interval | INTEGER nulo | Mayor que 0 |
| advance\_days | INTEGER | Al crear, el valor por defecto de Ajustes |
| reminders\_enabled | BOOLEAN | `true` por defecto |
| repeat\_overdue | BOOLEAN | `true` por defecto. Falso: el recordatorio automático vencido no se repite cada `r` días (5.8) |
| created\_at, updated\_at | Instant |  |

Una actividad se repite si tiene `interval_value` o `meter_interval`, y genera recordatorio si además `reminders_enabled` es verdadero.

### entries

| Columna | Tipo | Notas |
| --- | --- | --- |
| id | Long PK |  |
| item\_id | FK → items | `CASCADE`. Redundante con la actividad, pero simplifica las consultas |
| task\_id | FK → tasks | `CASCADE`. La app impide borrar actividades con registros (RF-06) |
| date | LocalDate | Índices (`task_id`, `date`) e (`item_id`, `date`) |
| description | TEXT nulo | "Detalle" |
| outcome | TEXT nulo | "Resultado" |
| place | TEXT nulo | "Lugar o profesional" |
| cost\_clp | INTEGER nulo | Pesos, mayor o igual a 0 |
| search\_norm | TEXT | Detalle, resultado y lugar normalizados |
| created\_at, updated\_at | Instant |  |

La lectura del contador de un registro se guarda en `meter_readings` con su `entry_id`, así hay una sola fuente de lecturas.

### meter\_readings

| Columna | Tipo | Notas |
| --- | --- | --- |
| id | Long PK |  |
| item\_id | FK → items | `CASCADE`. Índice (`item_id`, `date`) |
| entry\_id | FK → entries, nulo | `CASCADE`. Único cuando no es nulo |
| date | LocalDate |  |
| value | INTEGER | Mayor o igual a 0 |
| created\_at | Instant |  |

### reminders

| Columna | Tipo | Notas |
| --- | --- | --- |
| id | Long PK | También es el ID de su notificación |
| item\_id | FK → items | `CASCADE` |
| task\_id | FK → tasks, nulo | `CASCADE`. Obligatorio si `source = AUTO` |
| source | TEXT | `AUTO` o `MANUAL` |
| title | TEXT nulo | Obligatorio en `MANUAL`; en `AUTO` se muestra el nombre de la actividad |
| note | TEXT nulo |  |
| due\_date | LocalDate nulo | Obligatorio en `MANUAL` |
| due\_meter | INTEGER nulo | Solo `AUTO` |
| due\_time | LocalTime nulo | Solo MANUAL. Hora del día, guardada como minutos desde medianoche |
| advance\_minutes | INTEGER nulo | Solo con due\_time: 0, 15, 30, 60, 120 o 180 |
| timed\_notified\_at | Instant nulo | Cuándo salió el aviso a la hora exacta |
| base\_entry\_id | FK → entries, nulo | `SET NULL`. Registro desde el que se calculó |
| advance\_days | INTEGER |  |
| status | TEXT | `PENDING` o `DONE` |
| snoozed\_until | LocalDate nulo |  |
| last\_notified\_on | LocalDate nulo |  |
| completed\_at | Instant nulo |  |
| completed\_by\_entry\_id | FK → entries, nulo | `SET NULL` |
| created\_at, updated\_at | Instant |  |

Room no permite índices parciales en las anotaciones, así que "un solo `AUTO` por actividad" lo garantiza el repositorio dentro de una transacción, con un test que lo verifica.

### attachments

| Columna | Tipo | Notas |
| --- | --- | --- |
| id | Long PK |  |
| entry\_id | FK → entries | `CASCADE` |
| file\_name | TEXT | Nombre interno `UUID.jpg` o `UUID.pdf` en `filesDir/attachments/` |
| display\_name | TEXT | Nombre original |
| mime\_type | TEXT | `image/jpeg` o `application/pdf` |
| size\_bytes | INTEGER |  |
| created\_at | Instant |  |

Las cascadas borran filas, no archivos: el repositorio borra los archivos después del commit (sección 10).

### Ajustes en DataStore Preferences

| Clave | Tipo | Por defecto |
| --- | --- | --- |
| notify\_time | String "HH:mm", entre 06:00 y 21:00 | "09:00" |
| overdue\_repeat\_days | Int | 7 (0 = no repetir) |
| default\_advance\_days | Int | 7 |
| biometric\_lock | Boolean | false |
| secure\_screen | Boolean | false |
| theme | String: SYSTEM, LIGHT o DARK | SYSTEM |
| dynamic\_color | Boolean | true |
| last\_backup\_at | Long nulo | Nulo |

## 7. Arquitectura técnica

App nativa en Kotlin con Jetpack Compose, una sola Activity y MVVM con flujo de datos unidireccional. Toda la lógica de fechas y avisos vive en un dominio de Kotlin puro, sin dependencias de Android, que comparten las pantallas y el trabajo diario.

*Diagrama en el documento original: arquitectura · capas y trabajo en segundo plano.*

La revisión diaria usa los mismos casos de uso y el mismo dominio que las pantallas, así que una fecha se calcula igual en la app y en la notificación.

### Stack

| Área | Elección | Notas |
| --- | --- | --- |
| Lenguaje | Kotlin | Con el plugin del compilador de Compose que trae Kotlin |
| UI | Jetpack Compose y Material 3 | Color dinámico en Android 12+, tema claro y oscuro, edge-to-edge |
| Navegación | Navigation Compose con rutas type-safe (`@Serializable`) | Deep links `bitacora://` para las notificaciones |
| Inyección | Hilt con KSP | `@HiltViewModel`, `@HiltWorker`, `@AndroidEntryPoint` |
| Base de datos | Room con KSP | DAOs con `Flow`, esquema exportado |
| Ajustes | DataStore Preferences |  |
| Segundo plano | WorkManager | Con `HiltWorkerFactory`; se desactiva el inicializador por defecto |
| Imágenes | Coil 3 | Solo archivos locales; sin su módulo de red |
| Serialización | kotlinx.serialization | Respaldo JSON y rutas |
| Fechas | java.time | Disponible desde API 26, sin desugaring |
| Biometría | androidx.biometric |  |
| Tests | JUnit, kotlinx-coroutines-test, Turbine, Robolectric y Compose UI Test | Todo corre en la JVM |
| Alarmas exactas | AlarmManager | Solo para los recordatorios con hora (sección 8) |
| Widget | Jetpack Glance | Widget opcional de Próximos (RF-33) |

- `minSdk` 26 (Android 8.0). `compileSdk` y `targetSdk`: la última versión estable que tenga tu Android Studio.
- Versiones en `gradle/libs.versions.toml`, siempre la última estable compatible entre sí. Nada en alpha ni beta.

### Estructura de paquetes

```text
cl.francisco.bitacora
├── BitacoraApp.kt          Application: Hilt, WorkManager, ensureScheduled(), rescheduleAll()
├── MainActivity.kt         FragmentActivity: Compose, deep links, bloqueo
├── core
│   ├── database            BitacoraDatabase, entidades, DAOs, convertidores, semilla
│   ├── datastore           SettingsRepository
│   ├── files               AttachmentStorage, ImageCompressor, FileProvider
│   ├── notifications       canal, ReminderNotifier, DailyReminderWorker, ReminderScheduler, SnoozeReceiver,
│   │                       TimedReminderScheduler, TimedReminderReceiver, RescheduleReceiver
│   ├── backup              BackupExporter, BackupImporter, DTOs
│   ├── time                TimeProvider, formateadores
│   └── ui                  tema y componentes comunes
├── domain                  Kotlin puro, sin imports de Android
│   ├── model               Category, Item, Task, Entry, Reminder, MeterReading, Attachment, Recurrence
│   ├── schedule            DueDateCalculator, MeterProjection, EffectiveDateCalculator, ReminderStatus
│   ├── reminders           AutoReminderCalculator, NoticePlanner, TimedNoticeCalculator
│   ├── repository          interfaces de repositorios y TransactionRunner
│   ├── usecase             SaveEntry, DeleteEntry, SaveTask, MergeTasks, SaveMeterReading,
│   │                       CreateItemFromTemplate, SnoozeReminder, CompleteReminder, ObserveUpcoming
│   ├── templates           TemplateCatalog
│   └── text                TextNormalizer
├── data                    implementación de repositorios y TransactionRunner con Room
└── feature
    ├── upcoming            Próximos
    ├── items               lista, detalle y formulario de elemento
    ├── tasks               formulario de actividad
    ├── entries             formulario y detalle de registro, visor de adjuntos
    ├── reminders           formulario de recordatorio manual, con hora opcional
    ├── history             historial global y búsqueda
    ├── templates           plantillas y punto de partida
    ├── settings            ajustes, categorías y respaldo
    └── widget              widget de Próximos con Glance y su actualización
```

### Convenciones para copiar a CLAUDE.md

1. Código, nombres y comentarios en inglés. Los textos de la UI van en español en `res/values/strings.xml`, nunca escritos en el código, y las cantidades con `plurals`.
2. El paquete `domain` no importa nada de Android. Fechas, proyecciones, recálculo y avisos tienen tests unitarios.
3. Cada pantalla tiene un `XxxRoute` que recibe el ViewModel y un `XxxScreen` sin estado, con `@Preview`. No hay lógica de negocio en Composables ni en DAOs.
4. Cada ViewModel expone un único `StateFlow<XxxUiState>`. Los formularios guardan su borrador en `SavedStateHandle` para sobrevivir a rotaciones y a la muerte del proceso.
5. Toda escritura que toca más de una tabla pasa por un caso de uso dentro de una transacción y termina recalculando los recordatorios automáticos afectados (5.5).
6. La hora sale solo de `TimeProvider` (`today()`, `now()`, `zone()`). Nada de `LocalDate.now()` suelto.
7. `MainActivity` hereda de `FragmentActivity` (lo exige `BiometricPrompt`) y llama a `enableEdgeToEdge()`.
8. El manifest no declara permisos de internet ni de cámara (sección 12).
9. Una tarea se da por terminada con `./gradlew testDebugUnitTest lintDebug assembleDebug` en verde.

## 8. Notificaciones y trabajo en segundo plano

Hay dos mecanismos. Un trabajo diario de WorkManager, a la hora configurada, decide los avisos por día con `NoticePlanner`. Además, los recordatorios manuales con hora usan una alarma exacta para avisar a su hora (5.11).

El trabajo diario puede llegar un rato tarde si el teléfono está en reposo profundo; para mantenciones y controles da lo mismo. Las alarmas exactas sí llegan a la hora, por eso se usan solo donde la hora importa.

### Componentes

- **`DailyReminderWorker`** (`CoroutineWorker` con `@HiltWorker`):
  1. Si la hora local es anterior a la hora configurada o posterior a las 22:00, no avisa: se reprograma y termina.
  2. Carga recordatorios pendientes, elementos, actividades, lecturas y ajustes.
  3. Ejecuta `NoticePlanner.plan(today)`, publica las notificaciones y guarda `lastNotifiedOn` en una transacción.
  4. Se reprograma para la próxima ocurrencia de la hora configurada.
- **`ReminderScheduler.ensureScheduled()`** encola el trabajo con nombre único `daily-reminders`, como `OneTimeWorkRequest` con `initialDelay`. Usa `KEEP` al abrir la app y `REPLACE` al cambiar la hora en Ajustes.
- **El retraso** se calcula con `ZonedDateTime` en la zona actual del teléfono. Como se recalcula en cada ejecución, los cambios de horario de verano quedan cubiertos.
- WorkManager restaura sus trabajos tras reiniciar el teléfono, así que no hace falta un receptor de arranque propio.
- En builds debug, Ajustes trae "Revisar avisos ahora", que encola el trabajo de inmediato e ignora la ventana horaria.

### Permiso y canal

- `POST_NOTIFICATIONS` (Android 13+) se pide la primera vez que se guarda un recordatorio o una actividad que se repite. Si se niega, Próximos muestra un aviso con un botón a `Settings.ACTION_APP_NOTIFICATION_SETTINGS`.
- Un canal: `reminders`, "Recordatorios", con importancia por defecto.
- Los permisos de alarmas exactas y de arranque solo se declaran para los recordatorios con hora (ver "Alarmas exactas", al final de esta sección).

### Contenido

| Tipo | Título | Texto |
| --- | --- | --- |
| Anticipado | Auto: Cambio de aceite | Vence el 10-01-2027, en 14 días |
| Vence hoy | Filtro de ducha: Cambio de filtro | Vence hoy |
| Vencido | Dentista: Control | Vencido hace 12 días |
| Con km | Auto: Cambio de aceite | Se agrega "· faltan \~600 km" o "· \~55.400 km estimados" |
| Anticipado con hora | Dentista: Hora al dentista | Mañana a las 15:30 |
| A la hora exacta | Dentista: Hora al dentista | En 2 horas, a las 15:30 |

- El título parte con el emoji del elemento.
- Elementos de categorías sensibles: `VISIBILITY_PRIVATE` con una `publicVersion` que solo dice "Tienes un recordatorio".
- Con más de un aviso, van en el grupo `bitacora_reminders` con una notificación resumen ("3 recordatorios").
- El ID de la notificación es el ID del recordatorio, así un aviso nuevo reemplaza al anterior del mismo recordatorio.

### Acciones

- **Toque**: abre el elemento con `bitacora://item/{itemId}`.
- **Registrar**: abre directo el formulario con `bitacora://entry/new?itemId=…&taskId=…`. Es un `PendingIntent` de Activity, porque desde Android 12 no se puede abrir una Activity desde un receptor (trampolín).
- **Posponer 1 semana**: `PendingIntent` a `SnoozeReceiver` (`@AndroidEntryPoint`), que con `goAsync()` fija `snoozedUntil = hoy + 7` y cancela la notificación.
- Todos los `PendingIntent` usan `FLAG_IMMUTABLE` e intents explícitos.
- Registrar o posponer desde la app cancela la notificación visible de ese recordatorio.

### Alarmas exactas (recordatorios con hora)

- `TimedReminderScheduler.reschedule(reminderId)` calcula `noticeAt` (5.11) y programa `setExactAndAllowWhileIdle(RTC_WAKEUP, …)` con un `PendingIntent` hacia `TimedReminderReceiver` (requestCode = ID del recordatorio, `FLAG_IMMUTABLE`). Si el aviso ya no corresponde, cancela la alarma. `rescheduleAll()` hace lo mismo con todos.
- Se reprograma al guardar, completar, posponer o eliminar un recordatorio, al archivar o desarchivar su elemento, después de importar un respaldo y al abrir la app.
- `TimedReminderReceiver` (`@AndroidEntryPoint`, con `goAsync()`) vuelve a leer el recordatorio. Si ya no está pendiente o su `noticeAt` cambió, no hace nada; si no, publica el aviso y guarda `timedNotifiedAt`.
- `RescheduleReceiver` llama a `rescheduleAll()` con `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `TIME_SET`, `TIMEZONE_CHANGED` y `ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`. Hace falta porque Android borra las alarmas al reiniciar.
- Permisos: `USE_EXACT_ALARM` (Android 13+, se concede al instalar), `SCHEDULE_EXACT_ALARM` con `android:maxSdkVersion="32"` (Android 12) y `RECEIVE_BOOT_COMPLETED`.
- Si `canScheduleExactAlarms()` da falso, por ejemplo porque se revocó el permiso en Android 12, se usa `setAndAllowWhileIdle`, que puede atrasarse, y Ajustes muestra un aviso con acceso a `ACTION_REQUEST_SCHEDULE_EXACT_ALARM`.
- El aviso a la hora exacta abre el elemento al tocarlo y trae el botón "Registrar", sin "Posponer".

## 9. Pantallas y navegación

Tres pestañas abajo (Próximos, Elementos e Historial) y todo lo demás se abre encima. Ajustes se abre desde el engranaje de la barra superior.

*Diagrama en el documento original: mapa de navegación · 3 pestañas.*

Ajustes (avisos, privacidad, categorías y respaldo) no aparece en el mapa: se abre desde el engranaje de la barra superior.

### Próximos (inicio)

- Barra superior: título, búsqueda (abre Historial con el buscador activo) y Ajustes.
- Avisos fijos arriba cuando corresponda: notificaciones desactivadas o último respaldo con más de 30 días.
- Lista agrupada por estado (RF-13). Los grupos vacíos no se muestran y "Más adelante" parte colapsado.
- Tarjeta: emoji y elemento, actividad o título, fecha relativa y absoluta ("en 12 días · 01-12-2026"), la hora si tiene ("mañana · 15:30"), km si aplica y chip de estado.
- Tocar una tarjeta abre una hoja inferior con Registrar, Posponer, Ver elemento y, en los manuales, Hecho, Editar y Eliminar; en los automáticos, Dejar de recordar.
- Botón flotante "Registrar": elegir elemento (buscador y recientes) y luego el formulario.
- Sin recordatorios: "Nada pendiente", con los botones "Agregar elemento" y "Usar una plantilla".

### Elementos

- Buscador, chips de las categorías que tienen elementos a la vista (más la elegida) y opción "Mostrar archivados".
- Lista agrupada por categoría: emoji, nombre, última actividad con su antigüedad y chip del próximo vencimiento.
- Botón flotante "Nuevo elemento": en blanco o desde plantilla. La lista de plantillas tiene buscador.

### Detalle de elemento

- Encabezado con emoji, nombre, categoría y notas. Con contador: "45.400 km · actualizado hace 12 días · \~30 km/día" y el botón "Actualizar km".
- Gasto: "Este año $87.000 · Total $312.000", oculto si no hay costos.
- Actividades que se repiten, cada una en una tarjeta: nombre con un lápiz para editarla, repetición y aviso ("Cada 3 meses · aviso 7 días antes"), la última vez, la próxima con su estado y los botones "Lo hice hoy" (RF-34) y "Registrar…" (el formulario completo). Si ya se anotó hoy, el botón dice "Hecho hoy" y queda desactivado. Las que no se repiten van en "Otras actividades", colapsado.
- Mientras el elemento no tiene registros y tiene actividades que se repiten, una línea explica cómo funciona: "Anota cada vez que lo hagas y te aviso cuando toque de nuevo".
- Recordatorios manuales pendientes, si hay.
- Historial del elemento, más nuevo primero, con chips por actividad.
- Botón flotante "Registrar". Menú: Editar, Nueva actividad, Nuevo recordatorio, Archivar y Eliminar.

### Formularios

- **Elemento**: campos de RF-01. "Desde plantilla" lleva a la lista de plantillas y luego a Punto de partida (RF-02). Bajo el emoji, una fila de emojis sugeridos para elegir con un toque.
- **Punto de partida**: nombre, categoría y, por cada actividad, su repetición con el botón "Cambiar", que abre ahí mismo "Cada [N] [unidad]", los km si aplica y el aviso anticipado.
- **Actividad**: campos de RF-05 en dos bloques, Repetición y Avisos. Avisos junta "Recordarme", el aviso anticipado y "Si se me pasa", y termina con una frase que dice cuándo avisará: "Te avisaré el 12-03-2027 (7 días antes) y el 19-03-2027, el día que toca, a las 09:00. Si se te pasa, te volveré a avisar cada 7 días hasta que lo anotes." Sin registros, la frase parte de "Si lo haces hoy…"; por km, dice que avisará según el ritmo de uso.
- **Registro**: actividad, fecha, detalle, resultado, lugar, costo, km, adjuntos y próximo recordatorio, en ese orden. Botón Guardar fijo abajo. Salir con cambios sin guardar pide confirmar.
- **Recordatorio manual**: campos de RF-12.

### Historial

- Buscador arriba (RF-22), chips de las categorías que tienen registros (más la elegida) y lista agrupada por mes ("noviembre 2026").
- Fila: fecha, emoji y elemento, actividad, primera línea del detalle o del resultado, y un clip si tiene adjuntos.
- Tocar una fila abre el detalle de registro y, desde ahí, el visor de fotos o el PDF.

### Categorías

- Se abre desde Ajustes: las categorías en su orden, con cuántos elementos tienen, botones para subir y bajar y "Nueva categoría".
- Abajo, "Sugeridas": las categorías de la sección 13 que no tienes. Tocar una la agrega al final.
- El formulario (nombre, emoji y sensible) trae la misma fila de emojis sugeridos que el de elemento.

### Ajustes

Notificaciones (hora, repetición de vencidos, aviso anticipado por defecto y prueba), privacidad (bloqueo y ocultar en recientes), apariencia (tema y color dinámico), categorías, respaldo (exportar, importar y fecha del último), widget (botón para agregarlo a la pantalla de inicio), aviso si faltan permisos de alarmas exactas, y acerca de.

### Widget de inicio

- Es opcional: se agrega desde el selector de widgets del teléfono o con el botón de Ajustes, que usa `requestPinAppWidget` cuando el launcher lo permite.
- Muestra los 3 recordatorios pendientes más cercanos por fecha efectiva, vencidos primero. Cada uno lleva emoji, elemento, actividad o título y fecha ("vencido hace 3 días", "hoy · 15:30", "en 12 días"). Sin pendientes dice "Nada pendiente".
- Tocar un vencimiento abre su elemento, tocar el título abre Próximos y el botón "+" abre Registrar.
- Privacidad: los de categorías sensibles aparecen como "Recordatorio privado", y con el bloqueo activo el widget solo dice cuántos hay vencidos y para hoy.
- Se hace con Jetpack Glance: tamaño mínimo de 4 × 2 celdas, redimensionable y con tema claro y oscuro.
- Se actualiza al guardar cualquier cambio, después de cada revisión diaria y con un trabajo diario justo después de medianoche, para que "hoy" y "mañana" no queden desfasados.

### Criterios de UI

- Material 3 con color dinámico; sin él, una paleta propia generada desde un verde azulado.
- Íconos con `contentDescription`, áreas táctiles de 48 dp como mínimo, texto legible al 200% y estados con texto además de color.
- Ícono de app adaptable, con versión monocromática para los íconos temáticos de Android 13.
- Formatos de fecha y número según 5.10.

## 10. Adjuntos

Los adjuntos se copian al almacenamiento interno de la app y nunca se referencian desde su ubicación original. Así no se pierden si borras la foto de la galería, y entran en el respaldo.

### Origen, sin pedir permisos

| Origen | API | Permiso |
| --- | --- | --- |
| Cámara | `ActivityResultContracts.TakePicture` hacia un archivo de `cache/camera/` expuesto con `FileProvider` | Ninguno, siempre que el manifest no declare `CAMERA` |
| Galería | Photo Picker: `PickMultipleVisualMedia`, solo imágenes | Ninguno |
| PDF | `OpenDocument(arrayOf("application/pdf"))` | Ninguno |

### Al adjuntar (en `Dispatchers.IO`)

- Imágenes (JPEG, PNG, HEIC o WebP): respetar la orientación EXIF, reducir a 2.560 px como máximo por lado y guardar como JPEG de calidad 85 sin metadatos, para que no quede la ubicación GPS.
- PDF: se copia tal cual. Si pesa más de 20 MB se rechaza con un mensaje.
- Nombre interno `UUID.jpg` o `UUID.pdf` en `filesDir/attachments/`. Se guardan el nombre original (`OpenableColumns.DISPLAY_NAME`) y el tamaño.

### Archivos y base de datos siempre de acuerdo

- Al guardar, primero se copian los archivos; si la transacción falla, se borran.
- Al eliminar un adjunto, un registro o un elemento, las filas se borran en la transacción y los archivos después del commit.
- Al iniciar la app, como máximo una vez al día, se borran los archivos sin fila y las fotos temporales de cámara con más de 24 horas. Si a una fila le falta su archivo, el registro muestra "Adjunto no disponible".

### Visualización

- Miniaturas con Coil para fotos y con `PdfRenderer` para PDFs (primera página, cacheada en `cacheDir`).
- Fotos en un visor propio a pantalla completa, con zoom y deslizando entre las fotos del registro.
- PDFs con `ACTION_VIEW`, URI de `FileProvider` y `FLAG_GRANT_READ_URI_PERMISSION`. Si no hay una app que los abra, se avisa.
- Compartir un adjunto con `ACTION_SEND` y la misma URI.

## 11. Respaldo

Dos capas: el respaldo automático de Android guarda la base de datos y los ajustes sin que hagas nada, y la exportación manual a .zip guarda todo, adjuntos incluidos.

### Respaldo automático de Android

- `android:allowBackup="true"`, con `dataExtractionRules` (Android 12+) y `fullBackupContent` (Android 11 o anterior).
- Incluye la base de datos y DataStore. Excluye `files/attachments/` y la caché.
- Los adjuntos quedan fuera porque Android respalda hasta 25 MB por app y, si se pasa, no respalda nada.
- Room usa `JournalMode.TRUNCATE` para que la base sea un solo archivo consistente al copiarse.
- En un teléfono nuevo vuelven los registros pero no los adjuntos. Esos registros muestran "Adjunto no disponible: importa tu último respaldo".

### Exportación a .zip

```text
bitacora-2026-11-19.zip
├── manifest.json    formato "bitacora-backup", formatVersion, schemaVersion, appVersion, exportedAt y conteos
├── data.json        todas las tablas como listas de DTOs
└── attachments/     los archivos con su nombre interno
```

- Los DTOs son independientes de las entidades de Room, para que un cambio de esquema no rompa respaldos viejos. Fechas e instantes van en ISO-8601.
- Un campo nuevo es opcional y con valor por defecto: un respaldo anterior a la fase 12 no trae `repeatOverdue` y se importa como verdadero, sin subir `formatVersion`.
- Flujo: Ajustes → Exportar → `CreateDocument("application/zip")` con nombre sugerido → `ZipOutputStream` en segundo plano → se guarda `last_backup_at`. El selector del sistema permite elegir Google Drive como destino.
- La pantalla advierte que el archivo no va cifrado y que contiene datos de salud.

### Importación

1. `OpenDocument` y lectura de `manifest.json`. Si `formatVersion` es mayor que el que conoce la app, se rechaza: "Este respaldo es de una versión más nueva de Bitácora".
2. Resumen (fecha del respaldo y cuántos elementos, registros y adjuntos trae) y confirmación: "Esto reemplaza todos tus datos actuales".
3. Extracción a `cacheDir/import/`, rechazando rutas con `..` o absolutas (zip slip) y archivos que no correspondan.
4. Validación de `data.json` y, en una transacción, borrar todo e insertar lo importado.
5. Reemplazo de la carpeta de adjuntos, recálculo de todos los recordatorios automáticos y llamada a `ensureScheduled()`.

## 12. Seguridad y privacidad

La app no tiene permiso de internet, así que no puede enviar tus datos a ningún servidor. Para que ninguna librería lo agregue por la puerta de atrás, el manifest lo quita explícitamente:

```xml
<uses-permission android:name="android.permission.INTERNET" tools:node="remove" />
```

- **Bloqueo** (opcional, apagado por defecto): `BiometricPrompt` al abrir la app y al volver después de más de 1 minuto en segundo plano (`ProcessLifecycleOwner`). Autenticadores: `BIOMETRIC_STRONG or DEVICE_CREDENTIAL` en Android 11+, y `BIOMETRIC_WEAK or DEVICE_CREDENTIAL` en Android 8 a 10. Si el teléfono no tiene bloqueo de pantalla, el interruptor queda deshabilitado con una explicación.
- **Ocultar en recientes** (opcional): `FLAG_SECURE` en la ventana. También bloquea las capturas de pantalla.
- **Pantalla bloqueada**: las notificaciones de categorías sensibles no muestran detalles (sección 8).
- **Datos en reposo**: el almacenamiento interno ya va cifrado por Android y otras apps no pueden leerlo. La v1 no usa SQLCipher.
- **Adjuntos**: solo en `filesDir`, nunca en almacenamiento compartido. Se exponen con `FileProvider` y un permiso de lectura temporal.
- **Respaldo .zip**: queda sin cifrar donde lo guardes, y la app lo advierte al exportar.
- **Logs**: nada de contenido del usuario en Logcat en los builds release.
- **Release**: con R8 activado.
- **Widget**: oculta los detalles de las categorías sensibles y, con el bloqueo activo, solo muestra cuántos vencimientos hay (sección 9).

## 13. Plantillas

Las plantillas evitan partir de cero: crean el elemento con actividades e intervalos típicos, y después todo se puede editar. Viven en código (`TemplateCatalog` y `CategoryCatalog`), no en la base de datos. La idea es cubrir la vida doméstica en general, no solo los ejemplos de la sección 2: sobran categorías y plantillas antes que faltar, porque las que no aplican simplemente no se usan.

### Categorías sugeridas

| Categoría | Emoji | Sensible |
| --- | --- | --- |
| Hogar | 🏠 | No |
| Vehículos | 🚗 | No |
| Salud | 🩺 | Sí |
| Mascotas | 🐾 | No |
| Documentos y trámites | 📄 | No |
| Pagos y suscripciones | 💳 | No |
| Tecnología | 💻 | No |
| Jardín y plantas | 🌱 | No |
| Cuidado personal | 💇 | No |
| Deporte | 🏃 | No |
| Otros | 📦 | No |

### Catálogo

| Plantilla | Categoría | Contador | Actividad | Repetición | Aviso anticipado |
| --- | --- | --- | --- | --- | --- |
| 🚿 Filtro de ducha | Hogar | No | Cambio de filtro | 6 meses | 7 días |
| 🔥 Calefont o caldera | Hogar | No | Mantención | 12 meses | 14 días |
| 🧯 Extintor | Hogar | No | Revisión y recarga | 12 meses | 14 días |
| ❄️ Aire acondicionado | Hogar | No | Limpieza de filtros | 3 meses | 7 días |
| ❄️ Aire acondicionado | Hogar | No | Mantención técnica | 12 meses | 14 días |
| 💧 Filtro de agua o purificador | Hogar | No | Cambio de cartucho | 6 meses | 7 días |
| 🚨 Detector de humo | Hogar | No | Cambio de pila | 12 meses | 7 días |
| 🧺 Lavadora | Hogar | No | Limpieza del filtro | 3 meses | 7 días |
| 🍳 Campana de cocina | Hogar | No | Limpieza del filtro | 3 meses | 7 días |
| 🛏️ Colchón | Hogar | No | Dar vuelta el colchón | 6 meses | 7 días |
| 🐜 Control de plagas | Hogar | No | Fumigación | 12 meses | 14 días |
| 🌧️ Canaletas | Hogar | No | Limpieza | 12 meses | 30 días |
| 🧱 Chimenea o estufa a leña | Hogar | No | Limpieza y revisión | 12 meses | 30 días |
| 🚗 Auto | Vehículos | km | Cambio de aceite y filtro | 6 meses o 10.000 km | 14 días |
| 🚗 Auto | Vehículos | km | Revisión técnica | 12 meses | 30 días |
| 🚗 Auto | Vehículos | km | Permiso de circulación y SOAP | 12 meses | 30 días |
| 🚗 Auto | Vehículos | km | Rotación de neumáticos | 10.000 km | 7 días |
| 🚗 Auto | Vehículos | km | Alineación y balanceo | 10.000 km | 7 días |
| 🏍️ Moto | Vehículos | km | Cambio de aceite | 6 meses o 3.000 km | 7 días |
| 🏍️ Moto | Vehículos | km | Revisión técnica | 12 meses | 30 días |
| 🏍️ Moto | Vehículos | km | Permiso de circulación y SOAP | 12 meses | 30 días |
| 🚲 Bicicleta | Vehículos | No | Mantención | 6 meses | 7 días |
| 🦷 Dentista | Salud | No | Control | 6 meses | 14 días |
| 🩺 Médico general | Salud | No | Chequeo preventivo | 12 meses | 30 días |
| 🩺 Médico general | Salud | No | Consulta | No se repite | No aplica |
| 👓 Oftalmólogo | Salud | No | Control de la vista | 12 meses | 30 días |
| 🏥 Especialista | Salud | No | Control | 12 meses | 30 días |
| 🩸 Exámenes de sangre | Salud | No | Toma de exámenes | 12 meses | 14 días |
| 💉 Vacuna de la influenza | Salud | No | Vacuna anual | 12 meses | 14 días |
| 👁️ Lentes de contacto | Salud | No | Cambio de lentes | 1 mes | 3 días |
| 👁️ Lentes de contacto | Salud | No | Cambio del estuche | 3 meses | 7 días |
| 💊 Medicamento con receta | Salud | No | Renovar la receta | 3 meses | 7 días |
| 🐾 Mascota | Mascotas | No | Vacuna anual | 12 meses | 14 días |
| 🐾 Mascota | Mascotas | No | Antiparasitario | 3 meses | 7 días |
| 🐾 Mascota | Mascotas | No | Control veterinario | 12 meses | 14 días |
| 🐩 Peluquería de mascota | Mascotas | No | Baño y corte | 2 meses | 7 días |
| 📄 Documento con vencimiento | Documentos y trámites | No | Renovación | No se repite: pregunta la fecha de vencimiento y crea un recordatorio manual | 60 días |
| 🆔 Cédula de identidad | Documentos y trámites | No | Renovación | Igual que "Documento con vencimiento" | 60 días |
| 🛂 Pasaporte | Documentos y trámites | No | Renovación | Igual que "Documento con vencimiento" | 60 días |
| 🚦 Licencia de conducir | Documentos y trámites | No | Renovación | Igual que "Documento con vencimiento" | 60 días |
| 🧾 Declaración de renta | Documentos y trámites | No | Declaración anual | 12 meses | 30 días |
| 🛡️ Seguro | Pagos y suscripciones | No | Renovación | 12 meses | 30 días |
| 🔁 Suscripción anual | Pagos y suscripciones | No | Renovación | 12 meses | 14 días |
| 💻 Computador | Tecnología | No | Respaldo | 1 mes | 3 días |
| 💻 Computador | Tecnología | No | Limpieza interna | 12 meses | 14 días |
| 🔑 Contraseñas | Tecnología | No | Revisión de contraseñas | 12 meses | 14 días |
| 🌿 Plantas de interior | Jardín y plantas | No | Fertilizar | 1 mes | 3 días |
| 🌿 Plantas de interior | Jardín y plantas | No | Trasplante | 12 meses | 14 días |
| 🌱 Pasto | Jardín y plantas | No | Fertilizar | 3 meses | 7 días |
| 🌳 Árboles y arbustos | Jardín y plantas | No | Poda | 12 meses | 30 días |
| 💦 Riego automático | Jardín y plantas | No | Revisión | 12 meses | 14 días |
| 🚜 Cortadora de pasto | Jardín y plantas | No | Mantención | 12 meses | 14 días |
| 💇 Corte de pelo | Cuidado personal | No | Corte | 6 semanas | 3 días |
| 🦷 Cepillo de dientes | Cuidado personal | No | Cambio de cepillo | 3 meses | 3 días |
| 👟 Zapatillas de running | Deporte | km | Cambio de zapatillas | 700 km | 7 días |
| 🏋️ Gimnasio o club | Deporte | No | Renovación de la membresía | 12 meses | 14 días |

- Los intervalos son sugerencias genéricas. Ajústalos a la pauta de tu auto, a lo que diga tu dentista o a lo que indique el fabricante.
- Cada plantilla define su emoji y su pregunta de partida: "¿Cuándo fue la última vez?" por defecto, o "¿Cuándo vence?" en los documentos de identidad.
- Si no tienes la categoría de una plantilla, Punto de partida ofrece crearla.
- Siempre existe la opción "Elemento en blanco".

## 14. Pruebas y calidad

Las reglas de fechas y avisos se llevan la mayor parte de los tests, porque un error ahí no se nota hasta que un recordatorio no llega. Todo lo automatizado corre en la JVM con `./gradlew testDebugUnitTest`, sin emulador.

### Tests unitarios del dominio

| Componente | Casos mínimos |
| --- | --- |
| DueDateCalculator | 31-08-2026 + 6 meses = 28-02-2027; 31-01-2028 + 1 mes = 29-02-2028; 29-02-2028 + 1 año = 28-02-2029; más semanas y días |
| MeterProjection | Los dos casos de 5.4; una sola lectura; lecturas a menos de 14 días; valor que baja; km ya superado; lecturas fuera de la ventana de 365 días |
| AutoReminderCalculator y su caso de uso | Crear un registro; cambiarle la fecha; eliminar el último (vuelve al anterior); eliminar el único (desaparece el automático); cambiar el intervalo; apagar el interruptor; el pospuesto se conserva si nada cambió y se limpia si cambió la fecha |
| NoticePlanner | La tabla de abajo, más: elemento archivado, manual en `DONE` y fecha desconocida no avisan |
| ReminderStatus | Bordes entre Vencido, Vence hoy, Pronto y Al día |
| TextNormalizer | "Médico" da "medico"; "  ÑANDÚ " da "nandu" |
| Respaldo | Exportar e importar en una base vacía deja los mismos datos y archivos; un zip con `..` se rechaza; un `formatVersion` futuro se rechaza |
| TimedNoticeCalculator | noticeAt con aviso a la hora y 2 horas antes; una hora que no existe por el cambio de horario en America/Santiago (ZonedDateTime la corre hacia adelante); teléfono encendido después de noticeAt pero antes de la hora (avisa de inmediato) o después de la hora (no avisa); posponer más allá de la fecha cancela la alarma |

Casos de `NoticePlanner` con vencimiento el 10-12-2026, aviso anticipado de 7 días y repetición cada 7 días (salvo donde se indica):

| Hoy | Último aviso | Pospuesto hasta | Resultado |
| --- | --- | --- | --- |
| 02-12 | Ninguno | Sin posponer | Nada |
| 03-12 | Ninguno | Sin posponer | Anticipado |
| 05-12 | 03-12 | Sin posponer | Nada |
| 10-12 | 03-12 | Sin posponer | Vence hoy |
| 13-12 | Ninguno (teléfono apagado desde el 02-12) | Sin posponer | Un solo aviso de vencido |
| 16-12 | 10-12 | Sin posponer | Nada |
| 17-12 | 10-12 | Sin posponer | Vencido |
| 17-12, sin repetición | 10-12 | Sin posponer | Nada |
| 12-12 | 10-12 | 17-12 | Nada |
| 17-12 | 10-12 | 17-12 | Vencido |
| 04-12 | 03-12 | 04-12 | Anticipado |

### Tests de base de datos (Robolectric, base en memoria)

- Eliminar un elemento borra en cascada actividades, registros, lecturas, recordatorios y adjuntos.
- No se pueden crear "Cambio de Aceite" y "cambio de aceite" en el mismo elemento.
- La búsqueda encuentra "Médico" escribiendo "medico".
- Próximos excluye elementos archivados y manuales en `DONE`.
- Nunca hay dos recordatorios `AUTO` para la misma actividad.

### Tests de UI (Compose sobre Robolectric)

- Plantilla Auto → Punto de partida con el aceite el 10-07-2026 a 45.400 km → Próximos muestra el aceite para el 10-01-2027.
- Registrar desde la hoja de Próximos actualiza la tarjeta.
- El formulario de registro conserva lo escrito al recrear la pantalla (`StateRestorationTester`).

### Checklist manual en tu teléfono

- [ ] El permiso de notificaciones se pide al crear el primer recordatorio; si lo niegas, aparece el aviso en Próximos.
- [ ] "Probar notificación" llega y al tocarla se abre la app.
- [ ] Con un recordatorio vencido y la hora de aviso puesta 2 minutos más tarde, llega el aviso.
- [ ] Después de reiniciar el teléfono, el aviso del día siguiente llega igual.
- [ ] "Posponer 1 semana" desde la notificación la quita y mueve la tarjeta.
- [ ] Un recordatorio de Salud no muestra detalles en la pantalla bloqueada.
- [ ] Foto de cámara, foto de galería y PDF se ven, se abren y se borran con su registro.
- [ ] Exportar a Google Drive, desinstalar, reinstalar e importar recupera todo, adjuntos incluidos.
- [ ] Modo oscuro, texto al 200% y rotación funcionan sin cortes ni pérdida de datos.
- [ ] El bloqueo con huella aparece al abrir y al volver después de 1 minuto.
- [ ] Con 2.000 registros de prueba (generador en Ajustes, solo en debug) las listas se mueven fluidas.
- [ ] Un recordatorio con hora 3 minutos más tarde y aviso "a la hora" llega a tiempo con la pantalla apagada.
- [ ] Después de reiniciar el teléfono, un recordatorio con hora sigue avisando a su hora.
- [ ] El widget se agrega desde Ajustes, muestra los mismos 3 vencimientos que Próximos y oculta los de Salud.

## 15. Plan por fases

Trece fases cortas, de la 0 a la 12. Cada una deja la app compilando, con tests en verde y algo que puedes probar en el teléfono; no se pasa a la siguiente sin tu OK.

- **Fase 0. Base del proyecto.** Version catalog, Hilt, Room vacía, Navigation, tema Material 3, `TimeProvider`, estructura de paquetes, `CLAUDE.md`, manifest sin internet, `MainActivity` como `FragmentActivity` y edge-to-edge.
  - Terminado: la app abre con las tres pestañas vacías, y build y lint están en verde.
- **Fase 1. Dominio y datos.** Entidades, DAOs, convertidores, semilla de categorías, `JournalMode.TRUNCATE`, repositorios y casos de uso, más `TextNormalizer`, `DueDateCalculator`, `MeterProjection`, `AutoReminderCalculator`, `NoticePlanner` y `ReminderStatus` con todos sus tests. Sin UI nueva.
  - Terminado: tests de dominio y de base de datos en verde.
- **Fase 2. Elementos y registros.** Lista, detalle y formulario de elemento; actividades sin repetición; formulario y detalle de registro sin adjuntos ni km; historial del elemento.
  - Terminado: puedes crear "Filtro de ducha" y anotar cambios.
- **Fase 3. Recordatorios.** Repetición en actividades, la sección "Próximo recordatorio" del formulario, recordatorios manuales con hora opcional y Próximos con sus grupos y acciones.
  - Terminado: el filtro aparece en Próximos con la fecha correcta.
- **Fase 4. Notificaciones.** Canal, permiso, `DailyReminderWorker`, acciones Registrar y Posponer, deep links, ajustes de aviso, "Probar notificación", "Revisar avisos ahora" en debug y alarmas exactas para los recordatorios con hora, con su reprogramación al reiniciar.
  - Terminado: pasan los puntos de notificaciones del checklist (sección 14).
- **Fase 5. Kilometraje.** Contador en elementos, lecturas, km en registros, "Actualizar km", proyección y textos de km en tarjetas y notificaciones.
  - Terminado: los dos casos de 5.4 se ven igual en la app.
- **Fase 6. Adjuntos.** Cámara, galería, PDF, compresión, miniaturas, visor y limpieza de huérfanos.
  - Terminado: pasan los puntos de adjuntos del checklist.
- **Fase 7. Historial, búsqueda, gasto y plantillas.** Historial global, búsqueda sin tildes, gasto por elemento, plantillas y Punto de partida.
  - Terminado: "medico" encuentra "Médico" y la plantilla Auto se completa en menos de un minuto.
- **Fase 8. Respaldo y privacidad.** Reglas de respaldo automático, exportar e importar, aviso de respaldo, bloqueo, `FLAG_SECURE` y notificaciones privadas para categorías sensibles.
  - Terminado: desinstalar, reinstalar e importar recupera todo.
- **Fase 9. Pulido.** Estados vacíos, ícono adaptable, accesibilidad, modo oscuro, textos y plurales, lint limpio y build release con R8.
  - Terminado: checklist manual completo.
- **Fase 10. Widget.** Widget de Próximos con Glance, botón en Ajustes para agregarlo, reglas de privacidad y actualización diaria.
  - Terminado: el widget muestra los mismos 3 vencimientos que Próximos y oculta los de Salud.
- **Fase 11. Categorías y plantillas.** Categorías y catálogo de la sección 13, "Sugeridas" en Categorías, crear la categoría de una plantilla desde Punto de partida, emojis sugeridos, buscador de plantillas y chips solo con las categorías en uso.
  - Terminado: "Jardín y plantas" se agrega desde Sugeridas en una app ya instalada, y la plantilla "Pasto" crea su categoría si no existe.
- **Fase 12. Más intuitiva.** Tarjetas de actividad en el detalle con "Lo hice hoy" y "Deshacer", repetición y aviso editables en Punto de partida, formulario de actividad con la frase de cuándo avisa y la opción "Si se me pasa", y la línea que explica cómo funciona un elemento sin registros.
  - Terminado: en "Aire acondicionado" la limpieza de filtros se cambia a cada 8 meses desde Punto de partida, se anota con "Lo hice hoy" y el formulario de la actividad dice exactamente cuándo avisará.

Para instalar el build release necesitas una keystore propia, guardada fuera del repositorio. Para uso personal basta con el build debug.

## 16. Supuestos, decisiones abiertas e ideas

Los supuestos los puse yo para no frenar el diseño, y cualquiera se cambia fácil antes de la fase en que se implementa. Las decisiones de más abajo son tuyas.

### Supuestos

- Nombre "Bitácora" y paquete `cl.francisco.bitacora`. Cambiar el paquete con la app ya instalada obliga a reinstalar, así que conviene exportar antes.
- Un solo usuario. Para llevar los controles de otra persona se crean elementos aparte, por ejemplo "Dentista (Ana)".
- Pesos chilenos sin decimales.
- Aviso diario a las 09:00 (elegible entre 06:00 y 21:00), aviso anticipado de 7 días y repetición de vencidos cada 7 días.
- `minSdk` 26, que cubre prácticamente todos los teléfonos en uso.
- Instalación directa, sin Play Store. Si algún día la publicas, faltarían la política de privacidad, la ficha de seguridad de datos, justificar el permiso de alarmas exactas y el `targetSdk` que exija Google en ese momento.

### Decisiones tomadas

| Pregunta | Decisión |
| --- | --- |
| ¿Recordatorios con hora? | Sí, siempre opcionales y solo en los recordatorios manuales (5.11 y sección 8) |
| ¿Contraseña para el respaldo .zip? | No |
| ¿Widget con los próximos 3 vencimientos? | Sí, como opción: aparece solo si lo agregas (RF-33) |

### Precisiones de implementación

Vacíos de la spec resueltos al implementar, con sentido común (20-11-2026). Mandan igual que el resto del documento.

| Tema | Decisión |
| --- | --- |
| Km ya superado sin ritmo calculable (5.3) | Si la última lectura ya alcanzó el km objetivo, la fecha por km es la de la primera lectura que lo alcanzó, aunque no haya lecturas suficientes para calcular el ritmo: es un hecho, no una proyección |
| Fecha de una lectura de contador | No puede ser futura, igual que la de un registro |
| Combinar actividades (RF-06) | El recordatorio automático de la actividad que desaparece se descarta; la que queda recalcula el suyo con todos los registros |
| Autocompletar actividad y lugar (RF-07) | Chips de sugerencias bajo el campo, sin menú desplegable |
| Categoría de un elemento nuevo (RF-01) | No viene elegida, salvo que se cree con un filtro de categoría activo en Elementos |
| Después de crear un elemento | Se abre su detalle |
| Archivar desde el detalle (RF-03) | Se queda en el detalle, con un aviso de "archivado" |
| Actividad en el detalle del elemento | Tocarla abre su edición; su botón "Registrar" abre el formulario de registro |
| Cambiar fecha u hora de un recordatorio manual (5.11) | Además de `timedNotifiedAt`, limpia `snoozedUntil` y `lastNotifiedOn`, para que la fecha nueva tenga sus propios avisos (igual que en 5.5) |
| "Recordar una vez el…" (RF-09) | Título: el nombre de la actividad. Aviso anticipado de 1 día si tiene hora; si no, el de Ajustes. Los atajos cuentan desde la fecha del registro, porque la indicación ("control en 3 meses") se da en esa visita |
| Tarjetas y grupos de Próximos (RF-13) | Las tarjetas muestran "Pospuesto hasta el …" cuando corresponde, y los grupos su cantidad ("Más adelante (3)") para que el grupo colapsado no parezca vacío |
| Fecha con hora (5.10) | "mañana · 15:30" si es ayer, hoy o mañana; si no, "en 16 días · 05-12-2026 · 15:30" |
| Posponer hasta una fecha (RF-14) | Solo fechas posteriores a hoy |
| Pedir el permiso de notificaciones (RF-26) | Una sola vez, guardado en la clave `notification_permission_asked` de DataStore. Lo piden el primer recordatorio manual, la primera actividad que se repite con "Recordarme" y el primer registro que deja un recordatorio. "Probar notificación" lo vuelve a pedir si Android lo permite |
| Aviso en Próximos de notificaciones desactivadas | Se muestra si están desactivadas en el sistema o si el permiso ya se pidió y se negó; no antes de pedirlo |
| Tocar una notificación | Abre la app en una tarea nueva: el destino queda sobre Próximos (Volver lleva ahí) y se descarta un formulario abierto |
| Deep links `bitacora://` | Solo por intents explícitos desde las notificaciones y el widget; no se declaran en el manifest, así que otras apps no pueden abrirlos |
| Texto del aviso anticipado con hora | "Mañana a las 15:30" si es mañana; si no, "El 05-12-2026 a las 15:30, en 3 días" |
| Texto del aviso a la hora exacta | Cuenta desde el momento real del aviso: "En 15 minutos", "En 2 horas" (redondeado a la hora) o "Ahora, a las 15:30" |
| Cambiar cualquier dato de un recordatorio | Quita su notificación visible y reprograma su alarma, no solo al registrar o posponer |
| Cambio de hora o de zona del teléfono | Además de reprogramar las alarmas, reprograma el aviso diario (REPLACE) |
| Notificación resumen | Solo cuando una misma revisión publica dos o más avisos |
| Repetir avisos de vencidos (Ajustes) | Opciones: no repetir, cada 1, 3, 7 o 14 días |
| Notificaciones de categorías sensibles | Adelantadas de la fase 8 a la 4: están en el checklist de notificaciones |
| Permisos que agrega WorkManager | `WAKE_LOCK`, `FOREGROUND_SERVICE` y `ACCESS_NETWORK_STATE` se mantienen; ninguno permite enviar datos e `INTERNET` sigue quitado |
| Texto de km (sección 8 y tarjetas) | Se estima el km de hoy con el ritmo (5.3) desde la última lectura. Si no se llega al objetivo: "faltan ~600 km" (sin "~" cuando no hay ritmo o la lectura es de hoy). Si ya se llegó: "~55.900 km estimados" o "55.600 km registrados". Sale en tarjetas, hoja de acciones, actividades del elemento y avisos por día |
| Uso promedio (RF-17) | "~30 km/día": sin decimales desde 10 por día, con uno desde 1 y con dos bajo 1 |
| Lectura vieja (RF-18) | Aplica a los automáticos de actividades que se repiten por km, también si el elemento aún no tiene lecturas ("Anota el kilometraje actual para estimar la fecha"). "Más de 30 días" es desde el día 31. No aplica a elementos archivados |
| Unidad del contador (RF-01) | Kilómetros ("km"), horas ("h") u otra unidad escrita. Los textos se adaptan: "Actualizar km / horas / contador" y "Kilometraje / Horas de uso / Contador" |
| Quitar o cambiar el contador | Con lecturas no se cambia la unidad ni se quita el contador. Sin lecturas, la unidad cambia libremente, pero el contador no se quita mientras una actividad se repita por él |
| "Actualizar km" (RF-16) | Diálogo con valor y fecha (hoy por defecto, nunca futura), que muestra la última lectura como referencia. Se abre desde el elemento y desde la hoja de Próximos de los automáticos por km |
| Lecturas del elemento | "Lecturas" lista todas, la más nueva primero. Las tomadas con "Actualizar km" se pueden eliminar con confirmación (si no, un error de tipeo quedaría para siempre); las de un registro se cambian desde su registro, que se abre al tocarlas |
| Km en el registro (RF-07) | Un valor menor que una lectura anterior solo muestra un aviso bajo el campo; la confirmación de RF-16 es para "Actualizar km". Borrar el km borra la lectura |
| "Repetir cada…" en el registro (RF-09) | En elementos con contador ofrece también "O cada … km", así una actividad nueva puede repetirse solo por km |
| Una lectura nueva o eliminada | Quita la notificación visible de los recordatorios por km del elemento, aunque su km objetivo no cambie: cambia su fecha proyectada y el km que falta |
| Cuándo se procesa un adjunto (sección 10) | Al elegirlo, uno a la vez, hacia `files/attachments-pending/`: el formulario muestra la miniatura y el borrador lo conserva aunque muera el proceso. Al guardar, los archivos pasan a `files/attachments/` antes de la transacción y, si esta falla, vuelven a pendientes para reintentar. Salir sin guardar los borra |
| Limpieza de archivos (sección 10) | Una vez al día (clave `last_files_cleanup` de DataStore): archivos sin fila con más de 1 hora (por si hay un guardado en curso), pendientes y fotos de cámara con más de 24 horas, y miniaturas de PDF borrados |
| Límite de 20 MB (RF-19) | En PDF se mide el original, que se copia tal cual. En fotos, el JPEG ya reducido, porque el original no se guarda |
| Qué cuenta como PDF | Además del tipo del selector, el archivo debe empezar con `%PDF`; si no, "No se pudo leer" |
| Nombre visible de un adjunto | El original (`DISPLAY_NAME`); las fotos de cámara se llaman "Foto del 19-11-2026.jpg" |
| Más fotos que cupos (RF-19) | De la galería se agregan las primeras hasta completar 10, con el aviso "Se agregaron N: máximo 10 adjuntos por registro" |
| Quitar un adjunto (RF-20) | Desde el formulario del registro, con la X de cada miniatura: los pendientes se borran al tiro y los guardados al guardar el registro |
| Adjuntos en el detalle del registro | Fotos como miniaturas que abren el visor (deslizar entre fotos, zoom con dos dedos o doble toque, compartir). PDF como filas con su primera página, nombre, tamaño y compartir; tocarlas abre la app del sistema |
| Imágenes que no se pueden leer | PNG con transparencia queda con fondo blanco. HEIC requiere Android 9; antes dice "No se pudo leer «…»" |
| FileProvider | Solo expone `files/attachments/` (abrir y compartir) y `cache/camera/` (foto de la cámara), siempre con permiso temporal |
| Cuándo se crea el elemento de una plantilla (RF-02) | Al tocar "Guardar" en Punto de partida, todo en una transacción: elemento, actividades, registros y recordatorios. Cerrar sin guardar no deja un elemento a medias |
| Nombre y categoría en Punto de partida | Editables, con el nombre de la plantilla y su categoría preseleccionados ("Documento con vencimiento" se puede llamar "Pasaporte"). Si no hay una categoría con el nombre de la de la plantilla, se ofrece crearla (fase 11) |
| Kilometraje en Punto de partida | Cada actividad que se repite por km pregunta además "Kilometraje en ese momento", que necesita su fecha. Se suma un "Kilometraje actual" opcional: queda como lectura de hoy y con él se puede proyectar desde el primer día |
| Actividades que no se repiten en una plantilla | Se crean pero no se preguntan (Consulta del médico general); su aviso anticipado es el de Ajustes |
| Plantilla de documento | La respuesta a "¿Cuándo vence?" crea un recordatorio manual con el nombre de la actividad ("Renovación"), 60 días de aviso anticipado y ligado a esa actividad |
| Emoji de cada plantilla | Filtro de ducha 🚿, Calefont 🔥, Extintor 🧯, Aire acondicionado ❄️, Auto 🚗, Dentista 🦷, Médico general 🩺, Oftalmólogo 👓, Mascota 🐾, Documento 📄 |
| Dónde se elige una plantilla | "Nuevo elemento" en Elementos abre la lista, con "Elemento en blanco" primero y las plantillas por categoría. Los estados vacíos de Próximos y Elementos traen "Agregar elemento" y "Usar una plantilla"; el formulario de un elemento nuevo, mientras está vacío, muestra "Usar una plantilla" arriba |
| Filtros del historial (RF-21) | Chips de categoría y, con una categoría elegida, chips de sus elementos con registros. Incluye los registros de elementos archivados |
| Fila del historial | Fecha y elemento arriba, la actividad como título, la primera línea del detalle (o del resultado) debajo y un clip si tiene adjuntos |
| Buscar desde Próximos | Abre Historial con el buscador enfocado |
| Gasto (RF-23) | "Este año" es el año calendario de hoy. Solo cuentan los costos mayores que 0, y la línea se oculta si el total es 0 |
| Dónde están exportar e importar | En la pantalla "Respaldo", que se abre desde Ajustes ("Exportar o importar tus datos", con la fecha del último respaldo) |
| Aviso de respaldo sin ningún respaldo (RF-29) | Los 30 días se cuentan desde el primer elemento creado, para no pedirlo apenas se instala la app. Su botón "Exportar" abre Respaldo con el selector de archivo ya abierto |
| Respaldo dañado o ajeno | Se importa todo o nada. Un .zip con rutas fuera de `manifest.json`, `data.json` y `attachments/<nombre>`, referencias rotas, IDs o nombres repetidos, o fechas mal escritas se rechaza con "El respaldo está dañado: no se cambió nada" |
| Adjunto sin su archivo en el .zip | Se importa la fila igual y el registro muestra "Adjunto no disponible" |
| Tipo de archivo al importar | El selector acepta los tipos .zip habituales y `application/octet-stream` (Google Drive a veces lo marca así); el contenido se revisa siempre |
| Qué viaja en el .zip | Las tablas y los adjuntos, como dice la sección 11. Los ajustes no: siguen los del teléfono |
| Teléfono sin bloqueo de pantalla (RF-32) | El interruptor de bloqueo no se puede activar. Si ya estaba activo y se quita el bloqueo del teléfono, la app no se bloquea, para no dejarte fuera. Apagarlo siempre se puede |
| Activar el bloqueo | Deja abierta la sesión actual: bloquea la próxima vez que abras la app o vuelvas después de más de 1 minuto |
| Pantalla bloqueada | Cubre la app (también para TalkBack) y abre el aviso de huella o bloqueo por sí sola; el botón "Desbloquear" lo vuelve a abrir si se cancela |
| Versión de androidx.biometric | 1.1.0, la última estable; la línea 1.4 sigue en candidata |
| Apariencia y categorías en Ajustes (RF-30, RF-31) | No tienen fase en la sección 15: van en la fase 9, junto con el modo oscuro |
| Tema (RF-30) | "Como el teléfono", "Claro" u "Oscuro". "Color dinámico" se ve deshabilitado antes de Android 12, donde no existe |
| Categorías (RF-31) | Nombre de hasta 30 caracteres, único sin distinguir mayúsculas ni tildes. Emoji obligatorio; una nueva parte con 📁 y queda al final. Se ordenan con botones "Subir" y "Bajar" en vez de arrastrar, más fácil y usable con TalkBack. Al eliminar una con elementos (archivados incluidos), un diálogo dice cuántos tiene |
| Generador de registros de prueba (debug) | En Ajustes, solo en debug: 10 elementos "(prueba)" con 3 actividades cada uno y 2.000 registros repartidos en los últimos 3 años, siempre los mismos |
| Texto al 200% (sección 9) | Las barras superiores con título de dos líneas (registro, Punto de partida, visor de fotos) crecen con el tamaño de letra. Un test recorre las pantallas en modo oscuro y al 200% y verifica que todo lo tocable mida 48 dp o más |
| Ícono de la app | Una libreta con lomo, líneas escritas, un visto bueno y un marcador, con su versión monocromática para Android 13 |
| Firma del build release | La keystore y sus claves van en `~/.gradle/gradle.properties` (`bitacora.keystore`, `bitacora.keystorePassword`, `bitacora.keyAlias`, `bitacora.keyPassword`), fuera del repositorio. Sin ellas el APK release sale sin firmar |
| Fondo al abrir la app | El instante antes del primer cuadro sigue el modo del teléfono, no el tema elegido en Ajustes: si eligen distinto, se nota un parpadeo breve al abrir |
| Widget: qué muestra (sección 9) | Los 3 primeros de Próximos que tienen fecha, en el mismo orden. Los "Sin fecha estimada" (por km sin lecturas suficientes) no entran. Uno de categoría sensible muestra 🔒, "Recordatorio privado" y solo su fecha; tocarlo abre su elemento igual |
| Widget con el bloqueo activo | Sigue el interruptor de bloqueo de Ajustes: solo dice "1 vencido · 1 para hoy" o "Nada vencido ni para hoy". El título y el "+" siguen abriendo la app, que pide desbloquear |
| Widget: botón "+" | Abre "Elegir elemento" de Registrar (enlace interno `bitacora://entry/pick`), lo mismo que "Registrar" en Próximos |
| Widget: cuándo se actualiza | Mientras la app está viva sigue los cambios de Próximos y del bloqueo (espera medio segundo para juntar varios). Además se actualiza después de cada revisión diaria y a las 00:01 con un trabajo de WorkManager, que se programa al poner el primer widget y se cancela al quitar el último. Android no lo actualiza por su cuenta (`updatePeriodMillis` en 0) |
| Widget: colores | Usa el tema claro u oscuro del teléfono, no el elegido en Ajustes. Desde Android 12 toma el color dinámico; antes, la paleta de la app |
| Widget: launcher que no permite agregarlo desde la app | El botón de Ajustes muestra un mensaje: mantener presionado un espacio libre del inicio y buscarlo en Widgets |
| Widget: tamaño | Mínimo 4 × 2 celdas (250 × 110 dp), también al redimensionar; si queda bajo, la lista se desplaza |
| Versión de Glance | 1.2.0 (`glance-appwidget` y `glance-material3`), la última estable |
| Categorías sugeridas (fase 11) | Se comparan por nombre sin tildes ni mayúsculas. Si renombras o borras una, vuelve a aparecer en "Sugeridas", pero nunca se crea sola. "Pagos y suscripciones" no es sensible por defecto; se puede marcar |
| Categoría de una plantilla que no tienes | Punto de partida muestra un chip extra, "🌱 Jardín y plantas (nueva)", ya elegido. La categoría se crea al guardar, al final del orden y en la misma transacción que el elemento. Si al guardar ya existe una con ese nombre, se usa esa |
| Chips de categoría (Elementos e Historial) | En Elementos, las categorías con elementos a la vista según "Mostrar archivados"; en Historial, las que tienen registros en la búsqueda actual. La elegida se ve siempre, aunque quede vacía |
| Emojis sugeridos | Una fila desplazable bajo el campo de emoji, en el formulario de elemento y en el de categoría. Tocar uno lo pone en el campo, que sigue aceptando cualquier emoji. Son emojis antiguos, para que se vean también en Android 8 |
| Buscador de plantillas | Busca sin tildes en el nombre de la plantilla, su categoría y sus actividades. "Elemento en blanco" queda siempre arriba |
| Seguro, suscripción y gimnasio | Preguntan "¿Cuándo fue la última vez?" (la última renovación) y se repiten cada año. Los documentos de identidad preguntan "¿Cuándo vence?", porque su plazo cambia de una renovación a otra |
| "Lo hice hoy" (fase 12) | Crea un registro con fecha de hoy, sin detalle ni costo, con `SaveEntry` (misma transacción y recálculo que el formulario). No marca los recordatorios manuales de la actividad: para eso está "Registrar…". "Deshacer" lo borra con `DeleteEntry`, que vuelve a calcular la próxima fecha desde el registro anterior. Si deja un recordatorio, pide el permiso de notificaciones igual que el formulario |
| "Lo hice hoy" en actividades por km | Si la actividad se repite por km y el elemento tiene contador, la tarjeta solo ofrece "Registrar…": sin la lectura, la proyección por km no avanza |
| "Hecho hoy" | Si la actividad ya tiene un registro con fecha de hoy, el botón se ve desactivado como "Hecho hoy", para evitar registros dobles por un toque repetido. "Registrar…" sigue disponible |
| Editar una actividad desde el detalle | El lápiz de la tarjeta abre el formulario de actividad. La tarjeta entera ya no es un botón, para no confundirlo con "Lo hice hoy". Las "Otras actividades" siguen abriéndose al tocar la fila |
| "Si se me pasa" por actividad | Columna `tasks.repeat_overdue`, verdadera por defecto. Apagada, el recordatorio automático avisa al vencer (y recupera un aviso perdido, regla 6 de 5.8) pero no repite cada `r` días. Los recordatorios manuales siguen el ajuste global. Si en Ajustes está "No repetir", la opción se ve desactivada con esa explicación |
| Frase "Te avisaré…" del formulario de actividad | La calcula `NoticePreview` (dominio puro, con tests). Parte del último registro de la actividad o, si no tiene, de hoy ("Si lo haces hoy…"). Da la fecha del aviso anticipado y la del día que toca, con la hora de Ajustes; si esa fecha ya pasó, dice desde cuándo está vencida. Por km no da fechas, porque dependen del ritmo de uso. Con tiempo y km, la fecha es la del tiempo y agrega "o antes, si llegas primero a los km" |
| "Cambiar" en Punto de partida | Despliega los valores de la repetición que trae la plantilla (no agrega ni quita tiempo o km) y el aviso anticipado; lo demás se ajusta después en la actividad. En los documentos solo cambia el aviso anticipado. Un intervalo vacío o fuera de 1 a 999 (o km en 0) marca la actividad con error y no guarda. Los cambios se guardan en el borrador por nombre de actividad |
| Línea de ayuda del detalle | Se muestra sobre las actividades mientras el elemento no tiene ningún registro y tiene al menos una actividad que se repite. Desaparece con el primer registro |
| Esquema versión 2 | `AutoMigration` de 1 a 2 que agrega `repeat_overdue` con valor por defecto 1. Un test crea una base versión 1 con el esquema exportado (`app/schemas/…/1.json`), la abre con la app y comprueba la columna |

### Ideas para después

- Exportar el historial de un elemento a PDF; sirve, por ejemplo, para vender el auto con sus mantenciones documentadas.
- Agregar un vencimiento al calendario del teléfono con un intent de inserción, sin permisos.
- Actualizar el km respondiendo directo en una notificación mensual.
- Resumen anual de gastos por categoría.
- Sincronización entre dispositivos.
