# DESIGN.md — Expense Log (Instrumento de Bolsillo)

## Dirección (5 líneas)
- **Producto**: Registro móvil de recibos recurrentes y ahorro mensual para una persona que controla cuánto le falta por pagar cada mes y cuánto lleva ahorrado.
- **Uso**: En un Samsung S26 Ultra con una mano; consultas de 5 segundos entre semana y cierre de mes; máxima legibilidad nocturna y objetivos táctiles ≥ 48 dp en el tercio inferior.
- **Mundo y carácter**: Instrumento táctil de precisión mate (referencia Braun / Dieter Rams / cámara telemétrica) — seco, calibrado, arquitectónico.
- **Momentos**: (1) **Eje temporal cronológico del mes** con cabecera flotante compacta al hacer scroll, espina continua y marcador físico «Hoy»; (2) **Medidor segmentado de ahorro (`SavingsMeter`)** con un segmento por apunte del mes. El resto es superficie mate y filetes de 1 px.
- **Firma**: Radios técnicos fieles a cada tema Noctalia (`4–8 dp` en Field Instrument, Sumi Ink, Kuroi Carbon; `8–12 dp` en Washi Paper; `10–14 dp` en Obsidian Amber, Jade Terrace, Meridian Islands, Atlas, Vice Afterglow), par **IBM Plex Sans + JetBrains Mono** (`tnum`) y física de muelle 120 Hz con háptica semántica.

## Clichés prohibidos
- Sin brillos/glows ambientales, gradientes radiales de fondo ni falsos cristales con bordes blancos superpuestos.
- Sin iconos repetidos dentro de círculos tinted en cada fila ni pills/badges decorativos en datos neutros.
- Sin encabezados de saludo, copy de relleno, pesos 700–900 ni etiquetas en mayúsculas con tracking agresivo.
- Sin tiradores decorativos inertes, animaciones en bucle ni acciones destructivas junto a acciones primarias.
- Sin cajas dentro de cajas (`InstrumentPanel` eliminado): la pantalla y la hoja inferior ya son el contenedor; las secciones se separan con filetes de 1 px a sangre, controles tonales sin borde y aire vertical. Se admiten filetes sutiles de `0,5 dp` en las tarjetas mate del timeline y en la cabecera flotante de Mes; `borderControl` (≥ 3:1) queda reservado a inputs de texto/importe.

## 9 paletas oficiales Noctalia (`~/.config/noctalia/palettes/`)
| ID | Nombre | Modo | Fondo | Superficie | Acento | Radio base |
| --- | --- | --- | --- | --- | --- | --- |
| `field-instrument` *(default)* | Field Instrument | Oscuro | `#11110f` | `#161614` / `#1f1f1c` | `#ff4f00` | `6 dp` |
| `washi-paper` | Washi Paper | Claro | `#f4f0e8` | `#faf7f2` / `#eae4d8` | `#b93d25` | `8 dp` |
| `sumi-ink` | Sumi Ink | Oscuro | `#0a0908` | `#0e0c0b` / `#171412` | `#e8523a` | `4 dp` |
| `obsidian-amber` | Obsidian Amber | Oscuro | `#070604` | `#0a0907` / `#181510` | `#ffc857` | `12 dp` |
| `jade-terrace` | Jade Terrace | Oscuro | `#070c0a` | `#0a110e` / `#121c17` | `#3fd49b` | `12 dp` |
| `kuroi-carbon` | Kuroi Carbon | Oscuro | `#070709` | `#0b0b0d` / `#141418` | `#ff4260` | `6 dp` |
| `meridian-islands` | Meridian Islands | Oscuro | `#090c10` | `#0d1015` / `#151a22` | `#5ed3e6` | `12 dp` |
| `atlas` | Atlas | Oscuro | `#090a0d` | `#14171c` / `#1b1f26` | `#ff5b4d` | `10 dp` |
| `vice-afterglow` | Vice Afterglow | Oscuro | `#070810` | `#0c0d1b` / `#18182d` | `#f77e9c` | `12 dp` |

## Tipografía, contraste y movimiento
- Texto: **IBM Plex Sans** (400, 500, 600). Cifras, fechas y códigos: **JetBrains Mono** (`fontFeatureSettings = "tnum"`).
- Texto principal, secundario, sutil y acento de texto ≥ `4.5:1` WCAG AA en las 9 paletas (verificado por `ThemeContrastTest`). Controles interactivos con borde separado ≥ `3:1`.
- Movimiento: curva enfatizada `(0.2, 0, 0, 1)` y muelle `damping=0.82, stiffness=480` para hojas/gestos; predictive back real; respeto estricto a `ANIMATOR_DURATION_SCALE == 0`.
- Regla de interacción: tocar un cobro abre `OccurrenceSheet`; alcance antes de escribir («Solo este cobro» / «Este y los siguientes»); guardado inmediato con `UndoBar` sync-safe; previsto y pagado siempre visibles como dos datos.
