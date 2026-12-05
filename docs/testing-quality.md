# Testing y calidad

La app combina tests unitarios de dominio/store/helpers con Playwright para
flujos criticos de UI y PWA. La validacion debe escalar segun el riesgo del
cambio.

## Scripts oficiales

```bash
npm run lint
npm run test
npm run build
npm run e2e
npm run e2e:offline
```

- `lint`: ESLint y reglas de Next/TypeScript.
- `test`: Vitest para dominio, stores, persistencia, helpers y APIs testeables.
- `build`: build de Next, service worker y `scripts/verify-sw.mjs`.
- `e2e`: Playwright para flujos de navegador.
- `e2e:offline`: arranques en frio sin conexion (`tests/e2e-offline`). Necesita
  un `npm run build` previo, porque cada test arranca y para su propio
  `next start` en el puerto 3200 (`E2E_OFFLINE_PORT` lo cambia).
  - Prepara el service worker con conexion, vacia la cache HTTP de Chromium
    (como cuando iOS la libera) y cierra el navegador.
  - Vuelve a abrir cada ruta principal con el servidor caido (`dead`) y con un
    servidor que acepta conexiones y nunca responde (`blackhole`).
  - `deployment-id.spec.ts` repite el arranque (`dead`) con un build hecho con
    `NEXT_DEPLOYMENT_ID`, como el de Vercel con Skew Protection: comprueba que
    el HTML pide los assets con `?dpl=` y que salen del precache. Ese build se
    compila en la raiz (el base se aparta mientras tanto y vuelve a su sitio
    aunque la ejecucion se corte) y se guarda en `.e2e-builds/dpl/`, que se
    reutiliza mientras el build base no cambie. La primera vez suma lo que
    tarda un `npm run build`.
  - Proyectos: `chromium-pixel7` corre todo; `webkit-iphone` solo los cortes
    `dead` y `blackhole`, y se salta con el motivo si Playwright es anterior a
    1.64 o WebKit no esta instalado (el harness nunca instala navegadores).
  - Si el Chromium instalado no coincide con el de Playwright, usa
    `PLAYWRIGHT_CHROMIUM_EXECUTABLE=/ruta/a/chromium`.

Para cambios solo documentales, basta revisar diff, formato Markdown y enlaces.

## Cobertura existente

Hay tests de:

- Auth callback y sanitizacion de redirects.
- API de parseo AI/local.
- Limpieza de sync metadata.
- Service worker y fallback offline.
- Navegacion interna entre las cuatro pestañas y Ajustes sin red, incluida la
  vuelta de Ajustes a la pestaña de la que se vino.
- Chip "Sin conexion" en las cabeceras: aparece con `setOffline(true)`,
  desaparece al volver la red y no mueve la cabecera a 360 px.
- Persistencia local y normalizacion de store.
- Migracion v3, incluida la prioridad de pagos corregidos sobre movimientos
  bancarios legacy.
- Politica de sync y mensajes.
- Comandos de store.
- Rutas push, concurrencia y recuperacion de un lease abandonado.
- Recurrencias, finanzas, parser (altas y ordenes), labels, timeline y DnD.
- Campos de contrato, categorias propias, catalogo, primeros pasos y ordenes de
  la captura (resolucion, aplicar y deshacer).
- Mes activo y cierre de mes: sugerencias, restos, "Hasta el cobro", fases del
  plan, cobros anteriores de un gasto nuevo y la hoja de cierre (hook y
  componente), mas e2e con `page.clock` el 28-oct y el 1-nov.
- Exportar e importar JSON y CSV (ida y vuelta, incluidos los datos de contrato
  y las categorias propias, CSV de Excel en espanol, errores), combinar o
  sustituir (incluida la fusion posterior con los datos antiguos) y la politica
  de copias automaticas.
- Estilos del design system.
- Contraste AA de `--app-text-subtle` en todos los temas
  (`src/shared/theme-contrast.test.ts`) y ausencia de ternarios de texto por
  idioma en la interfaz (`src/shared/i18n-audit.test.ts`).
- Flujos e2e de dashboard, tooltip de la grafica, menus sin recorte y
  accesibilidad critica, y de F3 (`tests/e2e/f3-ux.spec.ts`): primeros pasos,
  catalogo, datos de contrato, gestor de categorias y ordenes con deshacer.
- Flujos e2e de copias (`tests/e2e/backup.spec.ts`): exportar JSON y CSV,
  sustituir con una copia y restaurar la anterior, combinar un CSV de Excel,
  errores de importacion y copia diaria.
- Notificaciones del banco: lectura de avisos de BBVA y Sabadell (todos los
  tipos, OTP y publicidad descartados, miles, signos, saldo, espacios y saltos
  de linea), casar con recibos, saldo estimado, cuenta de cada movimiento,
  rutas (`/api/bank-notifications` con token, 401/400/413/429, duplicados, OTP
  sin guardar y aviso solo bajo el margen y sin recibo que case; `/token` y
  `/events`, con un Supabase falso en memoria), el plan de aplicar movimientos,
  el hook de movimientos y el de Ajustes. E2E (`tests/e2e/bank-notifications.spec.ts`,
  rutas `/api/bank-notifications*` simuladas con `page.route`): activar con URL,
  token y pasos, probar y desactivar en Ajustes; saldo estimado, movimientos,
  "Por revisar" e ignorar o pagar un recibo en Cuentas.

## Cuando agregar tests

Agregar o actualizar Vitest cuando se toque:

- Recurrencias, fechas o calculos monetarios.
- Parser local o contrato de parseo AI.
- Store commands.
- Normalizacion, migraciones de store o merge cloud/local.
- Preferencias de tema/idioma.
- APIs route handlers con seguridad o fallback.

Agregar o actualizar Playwright cuando se toque:

- Flujos principales de dashboard, money o settings.
- Acciones de fila, swipe, botones o menus.
- Sheets, dialogs, overlays o navegacion por teclado.
- PWA offline, install/reload o notificaciones.
- Layout responsive mobile-first.

## Checklist antes de mergear

Cambios de dominio:

- Logica pura aislada.
- Tests unitarios con casos limite.
- Sin dependencia de React, DOM, Next ni Supabase.

Cambios de estado/sync:

- Mantener `ExpenseStore` completo y normalizado.
- Preservar tombstones.
- Probar merge local/cloud si cambia persistencia.
- No crear stores paralelos fuera de `ExpenseStoreProvider`.

Cambios de API/auth:

- Validar metodo HTTP correcto.
- Validar input con esquema o checks explicitos.
- Mantener sesion requerida cuando el endpoint sea sensible.
- Comprobar fallbacks y estados de error.
- No filtrar secrets.

Cambios PWA:

- Validar carga inicial.
- Validar reload offline y navegacion interna entre las rutas principales.
- Pasar `npm run e2e:offline` si cambian `sw.ts`, `serwist.config.mjs`, las
  rutas precacheadas o como Next pide los assets.
- Revisar cache name y assets precacheados si cambian iconos o shell.
- Confirmar que API, origenes externos y peticiones no GET siguen fuera del
  cache.
- Borrar el artefacto versionado antiguo si reaparece; `public/sw.js` debe ser
  generado por build e ignorado por Git.

Cambios UI:

- Probar mobile y desktop.
- Revisar safe areas, bottom nav y FAB.
- Confirmar que texto no se solapa ni se corta de forma critica.
- Verificar focus-visible, Escape en overlays y labels accesibles.
- Mantener alternativas a gestos cuando aplique.

## Criterios mobile/accessibility

- La primera pantalla debe ser la app util, no una landing.
- Las acciones frecuentes deben ser rapidas en tactil.
- Los controles compactos deben tener targets suficientemente comodos.
- El contenido no debe quedar tapado por bottom nav o safe area.
- Los overlays deben gestionar foco y cierre.
- Los menus deben soportar teclado basico.
- Los listbox deben poder salir de su superficie padre o usar scroll propio sin
  cortar opciones.
- El swipe no debe bloquear scroll vertical normal.
