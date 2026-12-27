# DESIGN.md — Expense Log (Instrumento de Bolsillo)

## Dirección (5 líneas)
- **Producto**: Registro móvil de recibos recurrentes y ahorro mensual para una persona que controla cuánto le falta por pagar cada mes y cuánto lleva ahorrado.
- **Uso**: En un Samsung S26 Ultra con una mano; consultas de 5 segundos entre semana y cierre de mes; máxima legibilidad nocturna y objetivos táctiles ≥ 48 dp en el tercio inferior.
- **Mundo y carácter**: Instrumento táctil de precisión mate (referencia Braun / Dieter Rams / cámara telemétrica) — seco, calibrado, arquitectónico.
- **Momentos**: (1) **Eje temporal cronológico del mes** con cabecera flotante compacta al hacer scroll, espina continua y marcador físico «Hoy»; (2) **Medidor segmentado de ahorro (`SavingsMeter`)** con un segmento por apunte del mes. El resto es superficie mate y filetes de 1 px.
- **Firma**: Cada tema define no solo su paleta sino su geometría y estilo de indicadores (`4–16 dp` de radio base, checkbox técnico vs circular, `TOP_BAR` vs `FLOATING_PILL` en pestañas, `UNDERLINE_TICK` vs `TONAL_PILL` en controles segmentados), par **IBM Plex Sans + JetBrains Mono** (`tnum`) y física continua de muelles 120 Hz con háptica semántica.

## Clichés prohibidos
- Sin brillos/glows ambientales, gradientes radiales de fondo ni falsos cristales con bordes blancos superpuestos.
- Sin iconos repetidos dentro de círculos tinted en cada fila ni pills/badges decorativos en datos neutros.
- Sin encabezados de saludo, copy de relleno, pesos 700–900 ni etiquetas en mayúsculas con tracking agresivo.
- Sin tiradores decorativos inertes, animaciones en bucle ni acciones destructivas junto a acciones primarias.
- Sin cajas dentro de cajas (`InstrumentPanel` eliminado): la pantalla y la hoja inferior ya son el contenedor; las secciones se separan con filetes de 1 px a sangre, controles tonales sin borde y aire vertical. Se admiten filetes sutiles de `0,5 dp` en las tarjetas mate del timeline y en la cabecera flotante de Mes; `borderControl` (≥ 3:1) queda reservado a inputs de texto/importe.

## 6 paletas Noctalia diferenciadas
| ID | Nombre | Modo | Fondo | Superficie | Acento | Radio base | Indicadores |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `field-instrument` *(default)* | Field Instrument | Oscuro | `#141412` | `#1b1b18` / `#252420` | `#ff5500` | `4 dp` | `TOP_BAR` / `UNDERLINE_TICK` |
| `obsidian-amber` | Obsidian Amber | Oscuro | `#000000` | `#0a0907` / `#16130e` | `#ffc857` | `14 dp` | `FLOATING_PILL` / `TONAL_PILL` |
| `jade-terrace` | Jade Terrace | Oscuro | `#0e1713` | `#14211b` / `#1d2f27` | `#3fd49b` | `16 dp` | `FLOATING_PILL` / `TONAL_PILL` |
| `meridian-islands` | Meridian Slate | Oscuro | `#0f1724` | `#162133` / `#202f47` | `#5ed3e6` | `10 dp` | `FLOATING_PILL` / `TONAL_PILL` |
| `washi-paper` | Washi Paper | Claro | `#f4efe5` | `#fcf9f3` / `#eae2d3` | `#b93d25` | `6 dp` | `TOP_BAR` / `UNDERLINE_TICK` |
| `nordic-day` | Nordic Day | Claro | `#edf2f7` | `#f9fbfd` / `#dfe7f0` | `#0b6b82` | `14 dp` | `FLOATING_PILL` / `TONAL_PILL` |

IDs retirados/legacy se migran en `AppTheme.normalize(...)`: `sumi-ink`/`atlas` → `field-instrument`, `kuroi-carbon` → `obsidian-amber`, `nord`/`tokyo-night`/`vice-afterglow`/`catppuccin`/`rose-pine`/`dracula`/`dark` → `meridian-islands`, `light` → `washi-paper`.

## Tipografía, contraste y movimiento
- Texto: **IBM Plex Sans** (400, 500, 600). Cifras, fechas y códigos: **JetBrains Mono** (`fontFeatureSettings = "tnum"`).
- Texto principal, secundario, sutil, acento de texto y los 4 colores de estado ≥ `4,5:1` WCAG AA en las 6 paletas (verificado por `ThemeContrastTest`). Controles interactivos con borde separado ≥ `3:1`.
- Movimiento 120 Hz: muelles continuos (`springSpatial`, `springSnappy`, `springGentle`) sin paradas bruscas, transición suave de color al cambiar de tema, selectores con animación detallada (`InstrumentCheckbox` con trazo progresivo `PathMeasure`, `InstrumentSwitch` arrastrable con squash & stretch, `SegmentedControl` deslizante, `InstrumentChip`), deslizamiento elástico con retorno preservando velocidad (`SwipeableExpenseRow`, `MonthNavigatorHeader`, `UndoBar`), recolocación suave con `animateItem`, predictive back real y respeto estricto a `ANIMATOR_DURATION_SCALE == 0`.
- Regla de interacción: tocar un cobro abre `OccurrenceSheet`; alcance antes de escribir («Solo este cobro» / «Este y los siguientes»); guardado inmediato con `UndoBar` sync-safe; previsto y pagado siempre visibles como dos datos.
