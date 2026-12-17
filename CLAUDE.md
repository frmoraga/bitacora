# Bitácora

App Android personal para registrar cuándo hiciste algo (cambio de aceite, filtro de ducha, control
con el dentista), qué pasó y cuándo toca de nuevo, con avisos a tiempo. Sin cuentas, sin servidor y con
los datos solo en el teléfono.

`SPEC.md` es la especificación y manda sobre el código: si una decisión cambia, se actualiza primero
`SPEC.md`. Se implementa por fases (sección 15 de la spec), una a la vez y con el OK del usuario entre
fases.

Si la spec es ambigua o tiene un vacío, el usuario prefiere que se decida con sentido común en vez de
preguntarle: se toma la decisión, se anota en la tabla "Precisiones de implementación" de SPEC.md
(sección 16) y se menciona en el resumen al cerrar la fase. Solo se pregunta lo que de verdad es
suyo de decidir (gustos, prioridades, cambios de alcance) o lo que contradice algo escrito en la spec.

## Estado

- Fase 0 (base del proyecto): hecha (19-11-2026).
- Fase 1 (dominio y datos): hecha (19-11-2026).
- Fase 2 (elementos y registros): hecha (20-11-2026).
- Fase 3 (recordatorios): hecha (20-11-2026).
- Fase 4 (notificaciones): hecha (20-11-2026).
- Fase 5 (kilometraje): hecha (20-11-2026).
- Fase 6 (adjuntos): hecha (20-11-2026).
- Fase 7 (historial, búsqueda, gasto y plantillas): hecha (20-11-2026).
- Fase 8 (respaldo y privacidad): hecha (23-11-2026).
- Fase 9 (pulido, más tema y categorías en Ajustes): hecha (24-11-2026).
- Fase 10 (widget): hecha (25-11-2026).
- Fase 11 (categorías y plantillas): hecha (30-11-2026). 370 tests en verde (1 se salta en Windows),
  lint limpio, build release con R8.
- Fase 12 (más intuitiva): hecha (17-12-2026). Tarjetas de actividad con "Lo hice hoy", "Cambiar" en
  Punto de partida, frase "Te avisaré…" y "Si se me pasa" por actividad (base versión 2). 395 tests en verde
  (1 se salta en Windows), build release con R8.
- Las 13 fases de la sección 15 (0 a 12) están hechas. Lo que siga es alcance nuevo: se acuerda con el
  usuario y se escribe primero en SPEC.md.

## Stack

| Área | Elección |
| --- | --- |
| Lenguaje | Kotlin 2.4 (Kotlin integrado de AGP 9: no se aplica `org.jetbrains.kotlin.android` al módulo) |
| Build | Gradle 9.9 con Kotlin DSL, AGP 9.5.3, versiones en `gradle/libs.versions.toml` |
| SDK | `minSdk` 26, `targetSdk` 37, `compileSdk` 37.2 (Compose 1.13 exige 37.1 o más) |
| UI | Jetpack Compose (BOM 2026.11.01), Material 3, color dinámico, edge-to-edge |
| Navegación | Navigation Compose 2.10 con rutas type-safe (`@Serializable`) |
| Inyección | Hilt 2.60 con KSP |
| Base de datos | Room 2.8 con KSP, esquema versión 2 exportado en `app/schemas/` (`AutoMigration` de 1 a 2) |
| Ajustes | DataStore Preferences |
| Segundo plano | WorkManager 2.12 con `@HiltWorker`; AlarmManager solo para los avisos con hora |
| Fechas | java.time (sin desugaring) |
| Tests | JUnit 4, kotlinx-coroutines-test, Turbine, Robolectric, Compose UI Test; todo en la JVM |
| Imágenes | Coil 3.6 (`coil-compose`, sin módulo de red) y androidx.exifinterface 1.4 |
| Seguridad | androidx.biometric 1.1 (última estable) y lifecycle-process (ProcessLifecycleOwner) |
| Respaldo | kotlinx.serialization (DTOs propios) y `java.util.zip` |
| Widget | Jetpack Glance 1.2 (`glance-appwidget`, `glance-material3`; tests con `glance-appwidget-testing`) |

Siempre la última versión estable compatible: nada alpha ni beta.

## Estructura de paquetes

```text
cl.francisco.bitacora
├── BitacoraApp.kt          Application: Hilt, WorkManager con HiltWorkerFactory, canal, ensureScheduled,
│                           rescheduleAll, la limpieza diaria de archivos (CleanUpAttachmentFiles) y el
│                           widget (followChanges y el trabajo de medianoche)
├── MainActivity.kt         FragmentActivity, enableEdgeToEdge, tema según Ajustes, lanza el pedido de permiso,
│                           pantalla de bloqueo encima de la navegación y FLAG_SECURE
├── MainViewModel.kt        tema, color dinámico y FLAG_SECURE desde SettingsRepository
├── navigation              destinos @Serializable, pestañas y BitacoraNavHost
├── core
│   ├── database            BitacoraDatabase, entidades, DAOs, Converters, CategorySeed, DatabaseModule
│   ├── datastore           DataStoreSettingsRepository y su módulo
│   ├── files               AttachmentStorage (carpetas, commit/rollback, limpieza, FileProvider),
│   │                       AttachmentImporter (fotos y PDF al elegirlos), ImageCompressor (EXIF, 2.560 px,
│   │                       JPEG 85), PdfThumbnails (primera página en cacheDir), AttachmentIntents (abrir, compartir)
│   ├── templates           CategoryCatalog (categorías sugeridas: semilla, "Sugeridas" y la de cada plantilla)
│   │                       y TemplateCatalog (las plantillas de SPEC 13), en código y con textos de strings.xml
│   ├── backup              BackupFormat (manifest y DTOs), BackupExporter y BackupImporter (.zip, zip slip)
│   ├── security            AppLock (cuándo bloquear), DeviceLock y UnlockPrompt (BiometricPrompt), SecurityModule
│   ├── debug               SampleDataGenerator: 2.000 registros de prueba, solo desde Ajustes en debug
│   ├── notifications       ReminderNotifier (NoticePublisher), textos, ReminderScheduler + DailyReminderWorker,
│   │                       TimedReminderScheduler, receptores (Snooze, TimedReminder, Reschedule),
│   │                       permiso (NotificationPermissionGate), NotificationControls, ApplicationScope
│   ├── time                TimeProvider, BitacoraFormats, RelativeDate (fechas relativas puras)
│   └── ui                  tema (con colores de estado), componentes comunes (selectores de fecha y
│                           hora, repetición, aviso anticipado, chip de estado, GroupedNumberField,
│                           AttachmentTile y AttachmentThumbnail, ZoomableImage, SearchField y
│                           CategoryFilterChips, EmojiSuggestions, twoLineTopBarHeight),
│                           textos (Formatting, incluidos los de km), SavedDraft
├── domain                  Kotlin puro, sin imports de Android (lo verifica DomainPurityTest)
│   ├── model               Category, Item, Task, Entry, Reminder, MeterReading, Attachment (y PendingAttachment), Recurrence,
│   │                       AppSettings, ItemOverview (ItemSummary, ItemDetail, TaskSummary, LastActivity),
│   │                       History (HistoryEntry, HistoryMonth, ItemSpending), ItemTemplate,
│   │                       Backup (BackupSnapshot con su validación, BackupSummary, BackupReminder)
│   ├── schedule            DueDateCalculator, MeterProjection (con estimate), EffectiveDateCalculator,
│   │                       MeterSummary (resumen y lectura vieja), ReminderStatus, UpcomingAssembler,
│   │                       WidgetAssembler (filas del widget, privacidad, conteos con bloqueo, 00:01)
│   ├── reminders           AutoReminderCalculator, NoticePlanner, NoticePreview ("Te avisaré…"),
│   │                       TimedNoticeCalculator, DailyCheckSchedule,
│   │                       NoticePublisher y ReminderChangeListener (interfaces hacia Android)
│   ├── repository          interfaces de repositorios, TransactionRunner, AttachmentFiles
│   ├── usecase             SaveEntry, DeleteEntry, SaveTask, DeleteTask, MergeTasks, SaveMeterReading, DeleteMeterReading,
│   │                       SnoozeReminder, CompleteReminder, ObserveUpcoming, RecalculateAutoReminders,
│   │                       SaveItem, SetItemArchived, DeleteItem, ObserveItemList, ObserveItemDetail,
│   │                       SaveManualReminder, DeleteReminder, SetTaskReminders, RunDailyCheck, TimedReminders,
│   │                       CleanUpAttachmentFiles, ObserveHistory, CreateFromTemplate, ReadBackupSnapshot,
│   │                       RestoreBackup, SaveCategory, DeleteCategory, MoveCategory
│   └── text                TextNormalizer
├── data                    repositorios con Room (RoomBackupRepository con BackupDao para tablas completas),
│                           mapeo entidad/modelo, RoomTransactionRunner, DataModule
└── feature
    ├── upcoming            Próximos: grupos, tarjetas, hoja de acciones y posponer
    ├── items               lista, detalle (contador, lecturas y tarjetas de actividad con "Lo hice hoy" y
    │                       "Deshacer") y formulario de elemento (con unidad)
    ├── meter               "Actualizar km": diálogo de navegación (dialog<MeterReadingDestination>)
    ├── tasks               formulario de actividad (repetición, avisos con "Si se me pasa" y la frase de
    │                       NoticePreviewText, eliminar o combinar)
    ├── entries             formulario (con "Próximo recordatorio" y adjuntos) y detalle de registro, elegir elemento
    ├── attachments         visor de fotos a pantalla completa (PhotoViewerDestination)
    ├── templates           "Nuevo elemento" (plantillas con buscador) y Punto de partida (ofrece crear la
    │                       categoría de la plantilla si no existe)
    ├── reminders           formulario de recordatorio manual, con hora opcional
    ├── settings            Ajustes: avisos, privacidad, apariencia y accesos a Categorías y Respaldo
    ├── categories          lista ordenable con "Sugeridas" y formulario de categoría
    ├── backup              Respaldo: exportar e importar el .zip con confirmación
    ├── lock                pantalla de bloqueo
    ├── history             historial global por mes, búsqueda sin tildes y filtros por categoría y elemento
    └── widget              UpcomingWidget (Glance, WidgetBody sin estado y WidgetLinks), WidgetContentLoader,
                            GlanceWidgetUpdates (WidgetUpdates), WidgetMidnightWorker, UpcomingWidgetReceiver
                            y AndroidWidgetPinner (WidgetPinner, el botón de Ajustes)
```

Tests en `app/src/test/java/...` con la misma estructura:

- `testutil/TestApp` arma la capa de datos y los casos de uso a mano sobre Room en memoria, igual que
  Hilt en la app. Los ViewModels se prueban construyéndolos a mano con `SavedStateHandle(route = ...)`
  (navigation-testing) y `MainDispatcherRule`; `afterProcessDeath()` simula la muerte del proceso.
- Los tests de punta a punta son `@HiltAndroidTest` con `HiltTestApplication` sobre `MainActivity`.
  `testutil/TestModules.kt` reemplaza la base (en memoria), la hora (`FakeTimeProvider`, hoy
  19-11-2026) y los ajustes (en memoria). Room emite en sus propios hilos: usar `waitForText` y
  `waitForNode` de `testutil/ComposeWaits.kt` después de guardar.
- `TestApp` trae `storage` e `importer` reales (archivos en el `filesDir` de Robolectric) y `appScope`;
  sus casos de uso usan el doble `attachmentFiles`, que registra commit, rollback, delete y limpieza
  sin mover archivos. Los selectores del sistema se reemplazan con un `ActivityResultRegistry` que
  responde al tiro (`EntryFormPickersTest`).

## Convenciones

1. Código, nombres y comentarios en inglés. Los textos de la UI van en español en
   `res/values/strings.xml`, nunca escritos en el código, y las cantidades con `plurals`.
2. El paquete `domain` no importa nada de Android. Fechas, proyecciones, recálculo y avisos tienen
   tests unitarios.
3. Cada pantalla tiene un `XxxRoute` que recibe el ViewModel y un `XxxScreen` sin estado, con
   `@Preview`. No hay lógica de negocio en Composables ni en DAOs.
4. Cada ViewModel expone un único `StateFlow<XxxUiState>`. Los formularios guardan su borrador en
   `SavedStateHandle` para sobrevivir a rotaciones y a la muerte del proceso.
5. Toda escritura que toca más de una tabla pasa por un caso de uso dentro de una transacción y termina
   recalculando los recordatorios automáticos afectados (SPEC 5.5).
6. La hora sale solo de `TimeProvider` (`today()`, `now()`, `zone()`). Nada de `LocalDate.now()` suelto.
7. `MainActivity` hereda de `FragmentActivity` (lo exige `BiometricPrompt`) y llama a `enableEdgeToEdge()`.
8. El manifest no declara permisos de internet ni de cámara (SPEC 12).
9. Una tarea se da por terminada con `./gradlew testDebugUnitTest lintDebug assembleDebug` en verde.

Detalles que conviene recordar:

- Los repositorios mantienen las columnas `*_norm` y las marcas `created_at`/`updated_at`; en un
  `update` nunca cambian `created_at`.
- En el código la actividad se llama `Task` (por la clase `Activity` de Android) y el estado guardado
  de un recordatorio es `ReminderState` (columna `status`), distinto del estado visible `ReminderStatus`.
- "Un solo `AUTO` por actividad" lo garantiza `RecalculateAutoReminders`, que además repara duplicados.
- Todo caso de uso que crea, cambia, completa, pospone o borra recordatorios avisa al terminar la
  transacción a `ReminderChangeListener` con los ids afectados: eso quita la notificación visible y
  reprograma la alarma exacta. El trabajo diario y el receptor de alarmas escriben `lastNotifiedOn`
  y `timedNotifiedAt` directo en el repositorio, sin avisar (no deben quitar lo que acaban de publicar).
- Receptores con Hilt: heredan de `HiltBroadcastReceiver` y llaman a `super.onReceive`; el trabajo
  va en `ApplicationScope` con `goAsync()`.
- El permiso de notificaciones lo piden los ViewModels con `NotificationPermissionRequester` después
  de guardar algo que deja un recordatorio; `MainActivity` muestra el diálogo.
- Los formularios guardan su borrador como JSON en `SavedStateHandle` con `SavedDraft` y nunca
  recargan desde la base si el borrador ya existe (vuelta tras la muerte del proceso).
- Botones flotantes con texto: usar `LabeledFab`. La variante `text`/`icon` de
  `ExtendedFloatingActionButton` (Material 3 1.5) borra la semántica del texto y TalkBack solo diría
  "botón".
- Los textos visibles que también usarán las notificaciones (fecha relativa, vencimiento, repetición,
  estado) son funciones de `Resources` en `core/ui/Formatting.kt`, con su versión `@Composable`.
- En tests de punta a punta, la hoja inferior es un diálogo: para distinguir sus acciones del resto
  de la pantalla usar `hasAnyAncestor(isDialog())`.
- APIs nuevas de Material 3 1.5: `ListItem(onClick = ...) { titulo }` (la variante con
  `headlineContent` está deprecada; sin `onClick` hay una no interactiva) y campos con
  `TextFieldState` cuando hace falta transformar lo que se muestra (`OutputTransformation`). Los
  números con separador de miles (costo, km) usan `GroupedNumberField`.
- Dentro de un `Dialog` (incluidos los destinos `dialog<>` de navegación) solo campos con
  `TextFieldState`: en Robolectric, un `OutlinedTextField(value, onValueChange)` dentro de un diálogo
  nunca queda idle y el test se cuelga. Por eso `DatePickerField` usa `TextFieldState`.
- Contador: el km de hoy se estima con `MeterProjection.estimate` (última lectura + ritmo);
  `EffectiveDue.remainingMeter(today)` da lo que falta. `RecalculateAutoReminders.forItem` informa
  también los automáticos por km del elemento, porque una lectura mueve su fecha proyectada.
- Los textos de km dependen de la unidad (`MeterKind`: km, h u otra) en `Formatting.kt`.
- Buscar desde Próximos: el NavHost marca `focusSearch` en el `savedStateHandle` de la entrada de
  Historial y `HistoryRoute` enfoca el buscador y lo desmarca.
- Adjuntos: se procesan al elegirlos hacia `files/attachments-pending/` (uno a la vez, con un
  `Mutex`); `SaveEntry` los pasa a `files/attachments/` con `AttachmentFiles.commit` antes de la
  transacción y `rollback` si no se guardan. El ViewModel del formulario borra los pendientes en
  `onCleared` si no se guardó. Los nombres internos son siempre nombres simples (`AttachmentStorage.isPlain`).
- `BitmapFactory.decodeStream` con `inJustDecodeBounds` siempre devuelve null: el tamaño sale de las
  opciones, no del resultado.
- Base de datos en versión 2. Un cambio de esquema sube `BitacoraDatabase.VERSION` con su `AutoMigration` y
  suma un caso a `DatabaseMigrationTest`, que arma la versión anterior desde `app/schemas/`. Los DTOs del
  respaldo agregan campos opcionales con valor por defecto, sin subir `formatVersion`.
- "Si se me pasa" (`Task.repeatOverdue`): `NoticePlanner.overdueRepeatDays` da `r = 0` al recordatorio
  automático de esa actividad; los manuales siguen Ajustes. `TaskDraft.repeatOverdue` nulo conserva el valor.
- "Lo hice hoy" guarda con `SaveEntry` (fecha de hoy, nada más) y "Deshacer" borra con `DeleteEntry`. No
  aparece en actividades por km de un elemento con contador.

## Comandos

Requieren `JAVA_HOME` apuntando a un JDK 21 (el de Android Studio o
`C:\Users\fmoraga\.jdks\jdk-21.0.13+9`). El SDK está en `C:\Users\fmoraga\AppData\Local\Android\Sdk`
(`local.properties`).

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug   # cierre de cada tarea
./gradlew testDebugUnitTest                            # solo tests (JVM, sin emulador)
./gradlew testDebugUnitTest --tests "*NoticePlannerTest"
./gradlew installDebug                                 # al teléfono con depuración USB
./gradlew assembleRelease                              # release con R8 (firmado si hay keystore)
```

La keystore del release va fuera del repositorio. Se crea una vez con
`keytool -genkeypair -v -keystore bitacora.jks -alias bitacora -keyalg RSA -keysize 2048 -validity 10000`
y sus datos van en `~/.gradle/gradle.properties`: `bitacora.keystore` (ruta), `bitacora.keystorePassword`,
`bitacora.keyAlias` y `bitacora.keyPassword`. Sin ellos `assembleRelease` deja el APK sin firmar.

En Git Bash: `export JAVA_HOME="C:\\Users\\fmoraga\\.jdks\\jdk-21.0.13+9"` antes de `./gradlew`.

## Notas del entorno

- En Windows, DataStore no puede sobrescribir su archivo en los tests de la JVM (`File.renameTo`), así
  que cada test de DataStore escribe una sola vez en su propio archivo. En el teléfono no pasa.
- Robolectric usa `android.app.Application` (`app/src/test/resources/robolectric.properties`): los
  tests no levantan Hilt, salvo los `@HiltAndroidTest`.
- `FakeTimeProvider.setNow(fecha, hora)` fija la hora exacta para probar la ventana del aviso diario
  y las alarmas; sin eso, "ahora" es mediodía del 19-11-2026.
- `testutil/TestApp` usa dobles que registran: `changes` (ids informados), `publisher` (avisos
  publicados), `permissionRequester` y `notificationControls`.
- Píxeles reales en tests: `@GraphicsMode(GraphicsMode.Mode.NATIVE)` funciona en Windows
  (`AttachmentImporterTest`, `EntryFormPickersTest`).
- FileProvider compara sus raíces con "/": en Robolectric sobre Windows `getUriForFile` falla. Los
  tests que lo usan (URI de cámara, abrir o compartir) se saltan ahí con `assumeFalse(File.separatorChar == '\\')`.
- `compose.waitUntil` con una condición que no toca la UI (archivos, base) no deja avanzar el hilo
  principal: llamar a `compose.waitForIdle()` dentro de la condición.
- Un `LazyColumn` solo compone lo visible: en tests de punta a punta, esperar un texto de arriba de la
  pantalla (el historial del elemento queda abajo y no aparece).
- `TestSecurityModule` reemplaza el bloqueo con `FakeDeviceLock` y `FakeUnlockPrompt`. Para abrir la
  app con un ajuste ya puesto (bloqueo, FLAG_SECURE), usar `createEmptyComposeRule` y
  `ActivityScenario.launch` después de `settings.update` (`PrivacyFlowTest`).
- `AppLock` lee el ajuste en `Dispatchers.Main.immediate`: con el valor ya disponible, el estado se
  decide antes del primer cuadro y el contenido no aparece por un instante antes del bloqueo.
- `AccessibilityFlowTest` recorre las pantallas con `@Config(qualifiers = "...-night", fontScale = 2.0f)`
  y revisa que todo nodo con acción de clic mida 48 dp o más (`touchBoundsInRoot`). Al agregar una
  pantalla, sumarla ahí.
- Widget en tests: `runGlanceAppWidgetUnitTest { provideComposable { WidgetBody(...) } }`. `hasText` de
  `androidx.glance.testing.unit` busca por subcadena (`hasTextEqualTo` es exacto) y
  `hasStartActivityClickAction(intent)` se importa de `androidx.glance.appwidget.testing.unit`.
- Un `@Before fun setUp() = runBlocking { ... }` necesita `: Unit`, o JUnit rechaza la clase
  ("Method setUp() should be void").
- Después de guardar un formulario, `waitForText(nombre)` encuentra el nombre que se acaba de escribir en
  el campo. Para esperar la fila de la lista usar `hasText(nombre) and !hasSetTextAction()`.
- Categorías: la semilla, las "Sugeridas" de Categorías y la categoría de cada plantilla salen de
  `CategoryCatalog`, y se comparan por nombre normalizado (`CategorySuggestion.matches`). Para una
  categoría nueva, el orden es `CategoryRepository.nextSortOrder()`. Los chips de Elementos e
  Historial solo muestran las categorías en uso (`chipCategories`), más la elegida.
- Hay 43 plantillas: en tests de punta a punta, buscar la plantilla con el buscador de "Nuevo
  elemento" en vez de desplazarse. En la fila de emojis sugeridos (un `LazyRow`), solo los primeros
  están compuestos.
- Las tarjetas de actividad dicen "Cada 6 meses · aviso 7 días antes": para buscar solo la repetición usar
  `substring = true`. Cada "Lo hice hoy" tiene la descripción "Lo hice hoy: actividad" (`task_done_today_named`)
  y el lápiz "Editar actividad" (`task_edit_named`), para distinguir una tarjeta de otra.
- Elegir una fecha en tests: el `DatePicker` usa los textos en inglés de Material 3 en Robolectric.
  Tocar "Switch to text input mode", escribir los dígitos "MMddyyyy" en el campo del diálogo y luego
  "Aceptar" (`TemplateFlowTest`).
