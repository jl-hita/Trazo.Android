# Auditoría UI/UX de la app Android — 2026-12-01

**Método.** Build debug (`0.2.2`) en el emulador Pixel 10 Pro (1280×2856, tema oscuro, español), contra un servidor mock
(`tools/mock-api/server.py`) envuelto con un script de variantes (fuera del repo) para forzar estados que el mock no
cubre: primera sesión, sin carga objetivo, técnicas/superseries, plan bloqueado por Premium, sesión hecha, semana de
descarga, plan terminado, semana vacía, espera por recuperación, reentrada, plan atrasado, modo sin fechas, sin plan,
sin conexión y opciones de «punto de partida». Todo lo de abajo está visto en pantalla salvo lo marcado «por revisar».

Prioridad: **P1** corrige un fallo o confunde en un momento clave · **P2** mejora clara · **P3** pulido.

---

## 1. Vista de sesión y entrenamiento: primera sesión vs. siguientes

| Caso | Sesión (prescripción) | Entrenamiento (registro) |
|---|---|---|
| Normal (hay histórico) | «Objetivo: 22,5 kg» + calentamiento | «Última vez (fecha): 60 kg × 8 · 60 kg × 8 …», peso precargado con el objetivo |
| **Primera sesión** | Sin objetivo, sin histórico; solo aparece «Series de calentamiento: 2 — nota» | Campos de peso **vacíos**, sin «última vez» ni guía |
| Sin objetivo pero con histórico | Sin «Objetivo» | «Última vez» + propuesta (subir / repetir / estimar) |
| Con técnica / superserie | 4–5 líneas de texto por ejercicio | Bloque de técnica entre las preguntas de recuperación y la tabla |
| Sesión hecha | «Series realizadas», «Sesión registrada», «Corregir este entreno» | — |
| Plan bloqueado (sin Premium) | Aviso + «Hazte Premium» **al final** de la lista | — |

**Hallazgos**

- **P1 · Primera sesión sin ayuda para elegir peso.** El usuario nuevo ve tres cajas vacías por serie sin ninguna indicación
  (ni en la sesión ni en el entreno). Es justo la persona que más ayuda necesita. *Propuesta:* una línea contextual
  «Primera vez con este ejercicio: elige un peso con el que llegues a 8–12 repeticiones dejando 2 en reserva», y un
  texto en la sesión del tipo «Sin objetivo: lo calibras tú hoy». Si hay propuesta del servidor, mostrarla también aquí.
- **Retirado (error de la prueba) · Pregunta de recuperación en la primera sesión.** En una primera prueba salía «¿te habías
  recuperado desde la última vez?» sin haber entrenado nunca, pero era un artefacto: el mock servía la semana 3 y la app
  solo oculta la pregunta antes del primer registro (`hasTrainedBefore`). Con un plan de semana 1 sin historial la pregunta
  ya no aparece (verificado). Sigue siendo válida la idea, más suave, de compactar los bloques de tres botones por músculo
  cuando hay varios (P3).
- **P1 · El calentamiento no aparece en el entreno.** La sesión dice «Series de calentamiento: 2 — Empieza con poco
  peso…», pero la vista de entreno (la que se mira con la barra en la mano) no muestra ni el número ni la nota.
  *Propuesta:* línea «Calentamiento: 2 series» sobre la tabla, o filas «C1/C2» opcionales.
- **P2 · «Última vez» ilegible cuando hay muchas series.** «60 kg × 8 · 60 kg × 8 · 60 kg × 7 · 60 kg × 7» salta de línea
  partiendo «60 / kg × 7». *Propuesta:* agrupar: «60 kg × 8, 8, 7, 7» (mismo peso) y evitar cortes dentro de una serie.
- **P2 · Jerarquía plana en la sesión con técnicas.** Técnica, objetivo, superserie y enlaces comparten el mismo azul; un
  ejercicio con técnica + motivo + calentamiento + «Sustituido» llega a 6 líneas de texto pequeño. *Propuesta:* chip
  para la técnica (icono + nombre), el motivo solo al pulsar «i», y reservar el azul para acciones.
- **P2 · «Sustituido» es críptico** (¿por qué? ¿por cuál?). → «Sustituido por ti (antes: Sentadilla frontal)».
- **P2 · Sesión sin RIR objetivo** (ej. ejercicio sin `targetRir`) muestra «3 × 8–12 · Descanso» sin el campo; correcto,
  pero conviene un texto («RIR libre») para que no parezca un fallo.
- **P2 · Plan bloqueado:** el motivo (Premium) solo se ve tras recorrer toda la lista; arriba no hay pista y el botón
  «Empezar» desaparece sin explicación. *Propuesta:* aviso fijo bajo la barra superior + botón deshabilitado con motivo.
  Además «Hazte Premium» es de ancho parcial y alineado a la izquierda, a diferencia de «Empezar entrenamiento» (ancho completo).
- **P2 · Sesión hecha sin resumen.** Solo lista de series. *Propuesta:* cabecera con series completadas, volumen,
  duración y RPE, y destacar las «sin hacer». «Corregir este entreno» enterrado al final → mover a menú «⋮».
- **P3 · «0 de 13 series» sin barra de progreso** y sin enlace rápido al siguiente ejercicio pendiente.
- **P3 ·** «Editar sesión» flota como enlace suelto sobre el primer ejercicio; mejor acción de la barra superior.

### Diálogo «Terminar sesión»
- **P2 ·** Muy cargado para un modal (fecha, motivo, esfuerzo, dolor, notas). Tras terminar 1 de 13 series el motivo es
  obligatorio y el aviso «Elige un motivo para enviar» es pequeño y gris; «Enviar» deshabilitado no explica por qué.
- **P2 ·** El control de esfuerzo es un slider de 10 puntos sin etiquetas (solo «sin indicar»). *Propuesta:* extremos
  rotulados («muy fácil» / «máximo») y valor visible al mover.
- **P3 ·** Si el entreno está completo, ocultar «¿Por qué no se completó?» (verificado que se muestra solo al faltar series).

### Pantalla de resultado («Así se adapta tu plan»)
- Clara y bien jerarquizada. **P3:** sin barra superior ni «atrás»; solo «Volver al plan» (aceptable, pero un cierre «×» daría salida).
  Los títulos en mayúsculas diminutas («AVISOS», «CAMBIOS APLICADOS») tienen poco contraste.

---

## 2. Pestaña Plan

- **P1 · Semana de descarga: texto duplicado.** «Bloque 1 · Descarga · descarga · semana 3 de 4» (el tipo se pinta dos
  veces). Bug de composición de la cadena.
- **P1 · Plan terminado incoherente.** Con el aviso «Has completado tu plan», la tarjeta sigue ofreciendo «Siguiente
  sesión · Ver sesión · Omitir» y las sesiones siguen «Pendiente». *Propuesta:* retirar la tarjeta de siguiente sesión y
  poner «Crear el siguiente plan» como acción principal arriba.
- **P2 · Plan bloqueado:** «Ver sesión» y «Omitir esta sesión» siguen activos y llevan a un callejón. Deshabilitar o
  sustituir por «Hazte Premium».
- **P2 · Formato de fecha inconsistente.** En espera: «Disponible a partir de: 3/12/26, 5:39.» frente a «Miércoles · 2
  dic 2026» en el resto y «30/11/26, 18:00» en Historial. Unificar (fecha larga + hora 24 h con ceros).
- **P3 · «Omitir esta sesión»** es un enlace pequeño pegado al botón principal. Sí pide confirmación con motivo (comprobado
  en el código), así que el riesgo es bajo; solo conviene separarlo un poco.
- **P2 · Acciones secundarias enterradas.** «Ver el bloque / Ver el plan completo / Ajustes de TRAZO / Historial de
  sesiones» son 4 botones apilados bajo el pliegue. «Ajustes de TRAZO» se confunde con la pestaña Cuenta (y es en realidad
  el historial de adaptaciones del motor). *Propuesta:* renombrar («Qué ha ajustado TRAZO»), agrupar en una fila de
  accesos o un menú «⋮».
- **P2 · Estado «Pendiente»/«Hecha»:** gris sobre fondo oscuro, bajo contraste; añadir icono (✓ / ○).
- **P3 ·** Semana vacía: gran hueco con texto centrado; bien, pero sin acción («Añadir sesión»).
- **Bien:** modo sin fechas (ciclo/sesión N), espera por recuperación con alternativa, aviso de reentrada, plan atrasado
  con «Recolocar desde hoy» — todos legibles y accionables.

### Tu bloque / Tu plan / Historial
- **Tu bloque:** lista larga de semanas con viñetas; funcional. **P3:** colapsar semanas pasadas y resaltar la actual.
- **Tu plan:** gráfica de carga correcta con nota explicativa. **P2:** «Cambiar el tiempo por sesión», «Me he hecho daño
  fuera del entrenamiento» y «Cambiar prioridades» son enlaces del mismo estilo que texto informativo; el perfil es
  texto plano («Objetivo: …») sin estructura de ficha.
- **Historial:** correcto pero casi vacío con un registro; **P3** agrupar por semana.
- **Ajustes de TRAZO:** en el mock devolvió «No se ha encontrado lo que buscabas» (el mock no sirve ese endpoint; no es un
  fallo confirmado de la app). El mensaje de error no dice qué pasó ni qué hacer salvo «Reintentar».

---

## 3. Creación de plan

### Elección inicial
Clara: dos tarjetas con viñetas, «Recomendado» y enlace a programas. **P2:** «Recomendado» es gris diminuto; y
«Empezar con un programa preparado» (probablemente lo mejor para principiantes) es solo un enlace.

### Wizard automático (formulario único de ~14 secciones)
- **Sobre tu petición — «Tu punto de partida» como desplegable:** estoy de acuerdo. Son 3 opciones excluyentes con
  etiquetas largas («Entreno con regularidad», «Soy nuevo en el gimnasio», «Vuelvo tras una pausa») que ocupan dos filas y
  dejan una opción huérfana; además al elegir «Vuelvo tras una pausa» se despliegan debajo un texto, otro grupo de chips
  (pausa corta/larga), un slider y otro texto que empujan el formulario. Un desplegable ahorra una fila, es coherente con
  los selectores de **Idioma** y **Prioridad por músculo**, y deja el detalle (pausa/semanas de preparación) como
  bloque secundario bajo el selector. Mantener chips para Objetivo y Nivel (3 opciones cortas, una fila).
  **Mismo criterio para «Reparto de las sesiones»**: 4 opciones, ya parte en dos filas con una huérfana.
- **P1 · «Generar mi plan» deshabilitado sin explicación** hasta elegir días. Mostrar el motivo («Elige entre 2 y 6 días»
  en rojo/ámbar junto al botón) o un contador «0/2 días».
- **P2 · Orden del bloque de pausa:** el texto «Si empiezas o vuelves…» aparece antes de los chips de pausa y habla de
  decisiones de diseño y de pauta médica; reescribir en positivo y breve.
- **P2 ·** Preselecciona «Principiante» e «Hipertrofia» sin avisar; marcar «sugerido» o dejar sin selección obligatoria.
- **P2 ·** «Prioridad por músculo»: 10 filas de desplegable + párrafo largo con términos sin definir («Énfasis»,
  «Mantener»). Plegarlo como sección avanzada («Opcional») cerrada por defecto.
- **P2 ·** Slider de duración con pulgar poco visible y sin pasos numéricos; añadir −/+ o campo numérico.
- **P3 ·** 7 chips de día muy ajustados al ancho (toque justo); aceptable por tamaño pero sin margen en pantallas estrechas.
- **Recomendación estructural:** dividir en 3 pasos (Tú → Tu semana → Detalles) con barra de progreso; hoy es una
  columna de unas 3–4 pantallas de scroll con la acción final fuera de vista.

---

## 4. Progreso y Ejercicios

- **Progreso (con datos):** buenas tarjetas KPI y récords. **P2:** «1RM est.» es jerga (→ «Máximo estimado»), «7 sem.»
  abreviado; el gráfico de barras por músculo no tiene ejes ni etiquetas de semana (solo la última en verde).
  Resto de la pantalla (detalle por ejercicio): por revisar con más detalle.
- **Progreso (sin entrenos):** solo un párrafo centrado en pantalla vacía. **P2:** añadir CTA «Ir a mi plan» y una
  vista previa atenuada de lo que se verá.
- **Ejercicios:** buscador + «Filtros» como enlace de texto a la derecha, desalineado en altura con el campo y sin
  indicación de filtros activos. **P2:** botón con icono y contador (p. ej. «Filtros · 2»), chips rápidos por músculo.
  Lista clara con miniaturas; el contador «149 ejercicios» está bien. Diálogo de detalle y panel de filtros: por revisar.

---

## 5. Cuenta y pantallas secundarias

- **P2 · Premium:** el precio se muestra «€7.49 · renovación automática». El texto del precio (separador decimal, moneda)
  lo da Google Play según la cuenta, no la app, así que no es un fallo de la app; lo que sí falta es el periodo («/mes»,
  que el modelo ya trae en `billingPeriod`). Texto centrado verticalmente sin lista de ventajas ni
  mención de prueba; «Ya me he suscrito: restaurar» y «Ahora no» son enlaces tenues.
- **Cuenta (larga, ~10 secciones):** **P2** el orden mezcla negocio (suscripción, invitar), plan (archivar, revisión),
  preferencias (idioma, apariencia), seguridad (2FA, Google, cerrar sesiones), privacidad (salud, mejora, datos) y legal.
  Proponer agrupar en filas navegables («Suscripción», «Plan», «Seguridad», «Privacidad»), no una columna única.
  - «TRAZO es gratis por ahora: no necesitas suscripción» coexiste con la pantalla Premium: mensaje contradictorio.
  - «Archivar mi plan actual» (acción destructiva) tiene el mismo estilo que «Enviar comentarios»; distinguirla.
  - «Ayudar a mejorar TRAZO (opcional)»: un muro de ~11 líneas junto a un interruptor; resumir en 2 líneas + «Saber más».
  - «Apariencia» (Oscuro / Claro / Automático) queda cortada bajo la barra al cargar; el desplegable de Idioma
    usa un patrón distinto (dropdown) al de Apariencia (chips).
  - Enlaces legales sin separación táctil visible; «Eliminar cuenta» pequeño (bien, intencionadamente discreto).
- **Invitar:** buena. **P3:** «Compartir invitación» parte en dos líneas y queda más alto que «Copiar código»; igualar.
- **Comentarios:** limpia. **P3:** botón «Enviar» deshabilitado sin contador/mínimo de caracteres visible.
- **Eliminar cuenta:** clara pero muy escueta: no lista qué se pierde (suscripción activa, copias de seguridad) y el campo
  de contraseña no muestra alternativa si la cuenta es de Google (cubierto por el mock solo con contraseña).

---

## 6. Transversal

- **P1 · Sin conexión:** pantalla completa «No hay conexión con TRAZO… Reintentar» que sustituye al contenido. Si ya se
  cargó un plan, debería mostrarse lo último conocido con un banner «Sin conexión» (por verificar si el caché lo hace
  en producción: en la prueba el estado previo era «sin plan»).
- **P2 · Contraste del texto secundario** (gris azulado sobre fondo casi negro, cuerpo pequeño): notas, «Pendiente»,
  «Series de calentamiento», títulos de sección en mayúsculas espaciadas. Medir con el verificador y subir a ≥ 4,5:1.
- **P2 · Barras superiores:** Plan sí tiene título, Progreso y Ejercicios no; las subpantallas sí. Unificar.
- **P2 · Uso del color:** el azul sirve a la vez para enlaces, objetivos, técnicas y notas; el verde para éxito y para la
  semana actual. Definir roles (acción / dato / estado).
- **P3 · Terminología:** RIR, 1RM, RPE, superserie, «descarga» — añadir glosario accesible (el icono «i» del RIR es un buen patrón: extenderlo).
- **Bien:** tamaños táctiles ≥ 48 dp, tipografía legible, botón primario siempre al pie en sesión/entreno, estados
  vacíos con mensaje, diálogos de confirmación al salir del entreno, jerarquía clara en pantallas de resultado.

---

## 7. No cubierto (por revisar)

Editor de plan manual y de sesión, lista y detalle de programas, ficha de ejercicio y panel de filtros, login/registro/2FA/
recuperación de contraseña, detalle de progreso por ejercicio, tema claro, tamaños de fuente grandes, tablet/horizontal,
TalkBack, RTL y los otros 10 idiomas (textos largos), flujo de pago real, notificaciones y temporizador con la app en
segundo plano, y validación de campos (valores extremos de peso/reps).

## 8. Orden de trabajo sugerido

1. Duplicado «descarga · descarga», plan terminado incoherente y formato de fecha (hecho en `fix/ui-audit-quick-wins`).
2. Primera sesión: guía de peso y calentamiento en el entreno (hecho en `feature/first-session-guidance`, PR #147).
3. Wizard: desplegable para «Tu punto de partida» y «Reparto» (hecho); motivo del botón deshabilitado, plegar prioridades.
4. Acciones del Plan (renombrar «Ajustes de TRAZO», agrupar accesos), formatos de fecha, estados con icono.
5. Rediseño de Cuenta por grupos y banner sin conexión con caché.
