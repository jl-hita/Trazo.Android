# Diseño: modo de carga por ejercicio (`loadMode`) y peso corporal del usuario

Estado: propuesta para revisar. Afecta al backend (`Trazo`) y a la app. Origen: auditoría UI/UX del 2026-12-01.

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
- Los isométricos (`plank`, `side-plank`) se miden en segundos, no en repeticiones, y el modelo actual no lo recoge. Fuera de
  alcance aquí; se anota en §9.

## 2. Propuesta: un campo `loadMode` de cuatro valores

| Valor | Qué significa el peso | Campo de peso en la app | Cómo progresa |
|---|---|---|---|
| `External` | La carga que mueves (barra, mancuerna, máquina) | Obligatorio | Doble progresión actual |
| `Bodyweight` | No hay carga | Oculto | Repeticiones; al tope del rango, variante más difícil |
| `BodyweightLoadable` | Lastre añadido; vacío o 0 = «solo mi cuerpo» | Opcional («Lastre, kg») | Repeticiones; al tope, lastre mínimo |
| `Assisted` | La ayuda que se resta del cuerpo | Obligatorio, con texto «ayuda» | Doble progresión **invertida** (menos ayuda) |

Un enum en vez de dos booleanos evita combinaciones absurdas y deja sitio para `Assisted`. Va en el catálogo y en cada ejercicio
del plan. `isBodyweight` se mantiene por compatibilidad.

Principio de clasificación: si el catálogo ya tiene una variante con carga como ejercicio propio (`weighted-pull-up`,
`weighted-dip`, `goblet-squat`, `reverse-lunge`), la versión corporal es `Bodyweight` y la progresión es **cambiar de variante**,
no añadir lastre. `BodyweightLoadable` queda para los ejercicios sin variante propia.

## 3. Clasificación propuesta de los 31 (editando el seed, no con el endpoint de administración)

**`BodyweightLoadable` (4):** `glute-bridge` y `single-leg-glute-bridge` (decidido), `bodyweight-calf-raise`, `step-ups`.

**`Bodyweight` (27):**
- Flexiones y pino: `push-up` (decidido), `knee-push-ups`, `incline-push-ups`, `pike-push-up`, `elevated-pike-push-up`, `handstand-push-up`.
- Tracción y fondos: `pull-up`, `chin-ups`, `negative-pull-up`, `parallel-bar-dips`, `bent-knee-inverted-row`. Dominadas y fondos
  tienen `weighted-pull-up` y `weighted-dip` como variante siguiente.
- Piernas: `bodyweight-squat` (→ `goblet-squat`), `bodyweight-reverse-lunge` (→ `reverse-lunge`), `pistol-squat`,
  `nordic-hamstring-curl`, `reverse-nordic-curl`, `standing-hip-abduction`, `side-lying-hip-abduction`, `side-lying-hip-adduction`.
- Core: `plank`, `side-plank`, `dead-bug`, `dragon-flag`, `lying-leg-raise` (elevación de piernas tumbado, en el suelo),
  `hanging-leg-raise` (elevación de piernas colgado de la barra, avanzado), `hanging-knee-raise`, `captains-chair-knee-raise`.

**`Assisted` (1):** `assisted-pull-ups` (hoy `External`).

Datos a revisar en el seed: `bent-knee-inverted-row` figura como `isBodyweight` pero exige barra y rack; `nordic-hamstring-curl`
exige glute-ham developer.

## 4. Payload y compatibilidad

- Campo `loadMode` en `GET /exercises*` y en cada ejercicio de `plans/current/*`.
- El servidor solo lo envía a las apps que declaran la capacidad (el mismo mecanismo que `technique`). Una app antigua sigue
  viendo el campo de peso en todo.
- Registro de series: `weightKg` sigue siendo opcional; para `Bodyweight` la app lo envía vacío.
- Los datos actuales son de prueba: no hace falta migrar historiales (un peso tecleado en un ejercicio `Bodyweight` se ignora).

## 5. Motor (backend)

1. `AnalyzeExposure`: para `Bodyweight` el peso no se valida ni se exige; para `BodyweightLoadable` es opcional y 0 es válido.
2. Progresión de `Bodyweight`: `AddRepetitions` como hoy. Al tope del rango, dos exposiciones seguidas, una acción nueva
   `AdvanceVariation` propone la variante siguiente (buscador de alternativas existente, respetando nivel mínimo y equipo); si no
   hay, mantiene y sube el rango. La cadena de variantes se declara en el seed (`progressesTo`).
3. Progresión de `BodyweightLoadable`: al tope, el lastre mínimo del motor, sin superar el porcentaje máximo de subida.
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

1. Backend A: `loadMode` en el seed, el catálogo y el payload del plan (con capacidad) + motor tolerante (`Bodyweight`,
   `BodyweightLoadable`, `Assisted`).
2. App: ocultar el campo, textos, etiquetas, plan manual y progreso.
3. Backend B: `bodyWeightKg` (consentimiento, exportación, borrado) y app: pantalla y aviso.
4. `AdvanceVariation` y `progressesTo` (cadena de variantes); puede ir después de 1 y 2.

## 9. Preguntas abiertas

- Confirmar la clasificación de §3, sobre todo dominadas y fondos (`Bodyweight` con variante lastrada) y `step-ups` y gemelos
  (`BodyweightLoadable`).
- Qué hacer al tope de un ejercicio `Bodyweight` sin variante siguiente: subir el rango de repeticiones o solo mantener.
- Isométricos (plancha): un modelo de «segundos» como medida alternativa a las repeticiones.
- Si `Assisted` entra en la primera entrega o se corrige aparte (hoy es un fallo latente).
