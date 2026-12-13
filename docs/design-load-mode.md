# Diseño: modo de carga por ejercicio (`loadMode`) y peso corporal del usuario

Estado (2026-12-02): primera entrega fusionada. Hecho: `loadMode` en seed, catálogo, plan y admin, motor por modo (incluido `Assisted`) y
campo de peso por modo en la app (Trazo#306, Trazo.Android#149). Pendiente: subida del rango de repeticiones hasta ~30, cadena de
variantes (`progressesTo`), isométricos (`measure`), peso corporal del usuario y renombrar la elevación de talones.
Afecta al backend (`Trazo`) y a la app. Origen: auditoría UI/UX del 2026-12-01.

## 1. Problema (verificado leyendo el código, no probado de extremo a extremo)

- La app pide peso en **todos** los ejercicios, también en plancha, flexiones o dead bug, donde no tiene sentido.
- El catálogo trae `isBodyweight` (31 de 149 ejercicios), pero el plan (sesión y entreno) no lo envía y la app no lo muestra.
- El motor de progresión (`TrainingExerciseProgressionEngine`) exige peso > 0 en todas las series efectivas; con el peso vacío el
  registro es «dato inválido» y el ejercicio **nunca progresa**. Si el usuario teclea su peso corporal como carga, el motor lo
  toma como carga y puede recomendar «sube de 80 a 82,5 kg».
- El estimador de 1RM ignora las series sin peso > 0, así que un lastre de 0 («solo mi cuerpo») no cuenta.
- Caso inverso: `assisted-pull-ups` (máquina asistida) es un ejercicio de carga externa donde el peso es la **ayuda**; subir el
  número lo hace más fácil. El motor no lo distingue y, al llegar al tope del rango, recomendaría subir la ayuda. A verificar y
  corregir con este mismo cambio.
- Los isométricos (`plank`, `side-plank`) se prescriben con tiempo y volumen, no con repeticiones, y el modelo actual no lo
  recoge (§2b). El paseo del granjero (`dumbbell-farmers-walk`) es un caso parecido (carga transportada, medida en tiempo o distancia).

## 2. Propuesta: un campo `loadMode` de cuatro valores

| Valor | Qué significa el peso | Campo de peso en la app | Cómo progresa |
|---|---|---|---|
| `External` | La carga que mueves (barra, mancuerna, máquina) | Obligatorio | Doble progresión actual |
| `Bodyweight` | No hay carga | Oculto | Repeticiones (el rango sube hasta ~30); después, variante con carga |
| `BodyweightLoadable` | Lastre añadido; vacío o 0 = «solo mi cuerpo» | Opcional («Lastre, kg») | Doble progresión con lastre desde 0 |
| `Assisted` | La ayuda que se resta del cuerpo | Obligatorio, con texto «ayuda» | Doble progresión **invertida** (menos ayuda) |

Un enum en vez de dos booleanos evita combinaciones absurdas y deja sitio para `Assisted`. Va en el catálogo y en cada ejercicio
del plan. `isBodyweight` se mantiene por compatibilidad.

Criterio de clasificación (decidido):
- `BodyweightLoadable`: el peso corporal interviene pero el ejercicio se carga de forma habitual con peso externo
  (mancuernas, barra, lastre): sentadilla, zancada, dominadas, puentes de glúteo, elevaciones de talón, subidas al escalón.
- `Bodyweight`: no se carga de forma habitual, o su progresión natural es pasar a **otra variante** ya presente en el catálogo
  (fondos → `weighted-dip`, flexiones → variantes más difíciles).
- Un `Bodyweight` sin variante con carga **sube el rango de repeticiones** hasta un tope razonable de hipertrofia (en torno a 30
  si se llega cerca del fallo) y, a partir de ahí, migra a un ejercicio de carga externa.

## 2b. Medida del ejercicio: `measure` (repeticiones o tiempo)

Los isométricos (`plank`, `side-plank`) se prescriben con **tiempo y volumen** (series × segundos), no con repeticiones.
Campo nuevo `measure` (`Repetitions` | `Duration`), independiente de `loadMode`:
- Prescripción: rango de segundos (`minSeconds`/`maxSeconds`) en lugar de repeticiones; el registro de series lleva `durationSeconds`.
- Progresión: sube el tiempo dentro del rango; al tope, variante más difícil o paso a un ejercicio con carga. El tope de tiempo y la
  cadena de variantes son decisión de producto (pendiente, §9).
- App: la tabla de series muestra «Segundos» en vez de «Repeticiones» y, en sesión y entreno, «3 × 30–45 s».
- Candidatos hoy: `plank`, `side-plank`. El paseo del granjero (carga transportada) podría entrar después con su propia medida.

## 3. Clasificación de los 31 (editando el seed, no con el endpoint de administración)

**`BodyweightLoadable` (8):** `glute-bridge` y `single-leg-glute-bridge` (decidido), `pull-up`, `chin-ups` (decidido: se cargan con
barra o mancuernas), `bodyweight-squat`, `bodyweight-reverse-lunge` (decidido), `bodyweight-calf-raise` (elevación de talones de pie),
`step-ups` (subida a un cajón o banco con una pierna).

**`Bodyweight` (23):**
- Flexiones y pino: `push-up` (decidido), `knee-push-ups`, `incline-push-ups`, `pike-push-up`, `elevated-pike-push-up`, `handstand-push-up`.
- Tracción y fondos: `parallel-bar-dips` (decidido; variante siguiente `weighted-dip`), `negative-pull-up`, `bent-knee-inverted-row`.
- Piernas: `pistol-squat` (decidido), `nordic-hamstring-curl`, `reverse-nordic-curl`, `standing-hip-abduction`, `side-lying-hip-abduction`, `side-lying-hip-adduction`.
- Core: `plank` y `side-plank` (además `measure = Duration`), `dead-bug`, `dragon-flag`, `lying-leg-raise` (elevación de piernas
  tumbado, en el suelo), `hanging-leg-raise` (elevación de piernas colgado de la barra, avanzado), `hanging-knee-raise`,
  `captains-chair-knee-raise`.

**`Assisted` (1):** `assisted-pull-ups` (hoy `External`). Entra en la primera entrega (decidido).

Nota de nombres: «Elevación de Gemelos con Peso Corporal» nombra un músculo, no el movimiento. El ejercicio es la **elevación de
talones** (de puntas); se propone renombrarlo así en el seed, y revisar el resto de «elevación de gemelos» por coherencia.

**`weighted-pull-up` (recomendación):** con `pull-up` y `chin-ups` cargables, `weighted-pull-up` (hoy `External`, avanzado, exige
mancuerna) duplica el movimiento y haría que el buscador de alternativas ofreciera lo mismo dos veces. Marcarlo **inactivo** (`IsActive = false`,
que ya lo oculta del catálogo y de la generación) en vez de borrarlo, para no perder referencias de planes que ya lo usen. `weighted-dip`
se queda: es la variante siguiente de los fondos.

**Cómo llega el cambio a la base de datos.** En `main` el seed **gana sobre la base de datos**: en cada arranque reescribe los
metadatos de los ejercicios que contiene (`docs/exercise-catalog-seeding.md`), así que basta editar el seed, subir la `version` de las
entradas que cambian y desplegar. (Una primera versión de este documento decía lo contrario por leer un código antiguo.)

Datos a revisar en el seed: `bent-knee-inverted-row` figura como `isBodyweight` pero exige barra y rack; `nordic-hamstring-curl`
exige glute-ham developer.

## 4. Payload y compatibilidad

- Campo `loadMode` en `GET /exercises*` y en cada ejercicio de `plans/current/*`.
- `loadMode` se envía siempre, sin capacidad: es un campo nuevo que una app antigua ignora (Gson), y sigue mostrando el campo de
  peso en todo. (Se descartó la capacidad del diseño inicial porque el campo por sí solo no cambia nada en una app antigua.)
- Registro de series: `weightKg` sigue siendo opcional; para `Bodyweight` la app lo envía vacío.
- Los datos actuales son de prueba: no hace falta migrar historiales (un peso tecleado en un ejercicio `Bodyweight` se ignora).

## 5. Motor (backend)

1. `AnalyzeExposure`: para `Bodyweight` el peso no se valida ni se exige; para `BodyweightLoadable` es opcional y 0 es válido.
2. Progresión de `Bodyweight`: `AddRepetitions` como hoy. Al tope del rango, dos exposiciones seguidas:
   - con variante siguiente en el catálogo (`progressesTo`, p. ej. fondos → `weighted-dip`): acción nueva `AdvanceVariation`,
     respetando nivel mínimo y equipo;
   - sin variante con carga: **sube el rango de repeticiones** hasta el tope de hipertrofia (en torno a 30 si se llega cerca del
     fallo); alcanzado el tope, `AdvanceVariation` hacia un ejercicio de carga externa del mismo patrón.
3. Progresión de `BodyweightLoadable`: doble progresión como un ejercicio de carga, con el lastre empezando en 0 («solo mi cuerpo»);
   al tope del rango, el lastre mínimo del motor, sin superar el porcentaje máximo de subida.
4. `Assisted`: la recomendación de carga se invierte (menos ayuda) y no se aplica 1RM.
5. El 1RM y el «Volumen total» usan solo carga externa o lastre; el lastre nunca se compara con la carga de otros ejercicios.
6. Endpoint de progreso: para `Bodyweight` devuelve repeticiones máximas y volumen en repeticiones, no 1RM.
7. Las correcciones que no dependen del peso (series, RIR, dolor, recuperación, descarga) no cambian.

## 6. App

- Ocultar el campo de peso en `Bodyweight`; «Lastre (kg, opcional)» en `BodyweightLoadable`; «Ayuda (kg)» en `Assisted`.
- Texto de primera vez según el modo (`External`: elegir peso; `Bodyweight`: «empieza por las repeticiones del rango»). Sustituye
  al texto genérico de la rama `feature/first-session-guidance`.
- Etiqueta por ejercicio en la sesión y el entreno («Peso corporal», «Peso corporal + lastre opcional»).
- Editor de plan manual: sin peso objetivo para `Bodyweight`. Progreso: repeticiones en vez de 1RM.
- Las series hechas no deben exigir peso cuando el campo está oculto.

## 7. Peso corporal del usuario

Para dominadas, fondos o flexiones, el peso del usuario es lo que hace comparable el rendimiento entre semanas.

- Campo opcional `bodyWeightKg` (más `bodyWeightUpdatedAt`) en los datos personales; hoy no existe.
- **Es un dato de salud.** Debe pedirse con el consentimiento de salud que ya existe (`healthConsent`, `LocalHealthGate`), ser
  opcional y entrar en «Descargar mis datos» y en el borrado de cuenta.
- Cuándo invitarlo: la primera vez que aparece un ejercicio donde importa (dominadas, fondos, flexiones), con un aviso que se
  puede saltar («Para seguir tu progreso en dominadas, añade tu peso. Es opcional.»), y siempre desde Cuenta.
- Uso previsto en la primera entrega: una «carga efectiva» (cuerpo + lastre) solo para dominadas y fondos, y con ella la tendencia
  de rendimiento relativo. Sin peso corporal, todo funciona con repeticiones y lastre. Los coeficientes por ejercicio (qué parte
  del peso se mueve) son una decisión de producto y quedan para una segunda fase.
- Un único valor actual al principio; un historial con fechas solo si el peso cambia mucho en el uso real.

## 8. Orden de trabajo

1. Backend A: `loadMode` en el seed, el catálogo y el payload del plan + motor tolerante (`Bodyweight`,
   `BodyweightLoadable`, `Assisted`) + corrección del fallo latente de `assisted-pull-ups`. Incluye el renombrado de la elevación de talones.
2. App: ocultar el campo, textos, etiquetas, plan manual y progreso.
3. Backend B y app: `measure` / `Duration` para isométricos (prescripción, registro, progresión y tabla de series).
4. Backend C y app: `bodyWeightKg` (consentimiento, exportación, borrado), pantalla y aviso.
5. `AdvanceVariation`, `progressesTo` y el ascenso del rango de repeticiones hasta el tope; puede ir con 1 si el equipo lo prefiere.

## 9. Decisiones y preguntas abiertas

Decidido: `Assisted` entra en la primera entrega; los `Bodyweight` sin variante con carga suben el rango hasta ~30 repeticiones y luego
migran a carga externa; el tope se aplica según el **RIR del último registro** («cerca del fallo»); los isométricos se prescriben con
tiempo y volumen; sentadilla, zancada y dominadas son `BodyweightLoadable`; fondos y `pistol-squat` son `Bodyweight`; edición por seed.

Abiertas:
- Tope de tiempo de los isométricos y su cadena de variantes: ver la investigación de §10.
- `weighted-pull-up`: recomendación en §3 (marcarlo inactivo); pendiente de que se confirme.

## 10. Investigación: tope de tiempo de los isométricos

Resultado honesto: **no hay una fuente primaria que fije un tope de tiempo para la plancha ni una cadena de variantes**. Lo que sí hay:

- Lum y Barbosa (2019), revisión narrativa sobre entrenamiento isométrico de fuerza: para hipertrofia, contracciones de 3–30 s por
  repetición al 70–75 % de la fuerza máxima voluntaria, con más de 80–150 s de contracción total por sesión durante más de 36 sesiones;
  para fuerza máxima, 1–5 s al 80–100 % ([PubMed](https://pubmed.ncbi.nlm.nih.gov/?term=10.1055%2Fa-0863-4539)). Está pensado para
  contracciones de alta intensidad; una plancha es de baja intensidad relativa, así que estas cifras **no se aplican directamente**.
- Revisión sistemática de Oranchuk et al. (2019): los isométricos a longitudes musculares mayores dan más hipertrofia a igual volumen,
  y hay mejoras de hipertrofia y fuerza con distintas intensidades ([PubMed](https://pubmed.ncbi.nlm.nih.gov/30580468/)). No fija
  duración de la tenida.
- Normas de plancha hasta el fallo o pérdida de técnica en 168 universitarios: unos 106 s (mujeres) y 118 s (hombres)
  ([Linfield](https://digitalcommons.linfield.edu/symposium/2014/all/8)). Es una referencia de condición física, no una prescripción.
- Stuart McGill recomienda series repetidas de unos 10 s para el cuidado lumbar, pero solo he encontrado esa cifra en prensa y no en su
  obra; es opinión de experto, no un ensayo.
- No he encontrado una fuente fiable que ordene variantes de plancha por dificultad ni dé tiempos de progresión; la cadena de
  variantes habrá que curarla nosotros.
- Sobre el tope de ~30 repeticiones de los `Bodyweight` con repeticiones: la hipertrofia aparece con 5 a 30 o más repeticiones si las
  series se llevan cerca del fallo ([Schoenfeld et al., 2021](https://pmc.ncbi.nlm.nih.gov/articles/PMC7927075/)). Un estudio de 2022,
  «Progressive overload without progressing load?», compara progresar por carga con progresar por repeticiones
  ([Plotkin et al.](https://pmc.ncbi.nlm.nih.gov/articles/PMC9528903)); ambos respaldan la decisión de subir repeticiones antes de cambiar
  de ejercicio.

**Propuesta de producto** (marcada como decisión nuestra, no como guía de la literatura): prescribir el volumen como series × rango de
segundos, p. ej. 3 × 20–40 s; subir el tiempo en pasos de unos 5 s hasta un tope de **60 s por serie** (más allá de lo que la plancha
aporta como estímulo de fuerza, y cercano a las normas de 100–120 s hasta el fallo menos un margen de RIR); al tope, pasar a una
variante más difícil, y si no existe, mantener. Para usuarios con molestias lumbares, un modo opcional de tenidas cortas (≈10 s, varias
series) como en la propuesta de McGill. La cadena de variantes depende del catálogo y hay que curarla; hoy solo hay `plank` y `side-plank`.

## Qué pesos se nombran (INC-089)

La app no calcula ningún peso. Muestra los que vienen del servidor o los que la persona anotó.

`lastPerformance.loadGuidance` es un campo opcional de la semana:

| Valor | Significado | En la app |
|---|---|---|
| `next_available` | Toca subir (con asistencia, menos ayuda) y no se sabe qué peso hay | Texto sin cifra; los campos parten de la última carga |
| `lower_available` | La última carga fue demasiado alta | Texto sin cifra; los campos no se rellenan con esa carga |
| ausente | Servidor antiguo, sin cambio que proponer o sin Premium | Como antes |

El aviso tras la primera serie solo dice en qué dirección cambiar (`FirstSetLoadHint`), sin peso ni botón para aplicarlo.

## La pregunta del siguiente peso (D-P14)

La semana puede traer `lastPerformance.loadQuestion` = `{fromKg, direction: "heavier"|"lighter", recommendableKg, plausibleKg}`. La app
pregunta dentro de la tarjeta del ejercicio («¿Cuál es el siguiente peso que tienes?»), sin diálogo y sin bloquear nada: se puede
contestar, decir «No lo sé» o ignorar. Los límites son los del servidor.

- Respuesta válida: va en `loadAnswers` con el registro (`{exerciseId, fromKg, direction, nextKg}`; sin `nextKg` = no lo sabe) y se guarda
  en el borrador, así que sobrevive a cerrar la app y a la cola sin conexión.
- Se pone en las series pendientes solo si ninguna está hecha, el campo no lo ha escrito la persona, el plan no es manual, no supera
  `recommendableKg` y, si pide más, no hay dolor ni molestias marcadas.
- En un plan manual no se rellena nada: el cambio llega como recomendación para aceptar.
- Solo kilogramos, y «como anotas tus series» (por mancuerna o total, según lo anote la persona).
- Un servidor antiguo no envía `loadQuestion` y la app no pregunta.
