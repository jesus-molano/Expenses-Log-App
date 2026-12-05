# Modelo de dominio

El dominio vive principalmente en `src/domain` y define el contrato de datos de
la app. La persistencia actual guarda un `ExpenseStore` completo en localStorage
y, si el usuario esta autenticado, en Supabase `app_stores`.

## Store raiz

`ExpenseStore` contiene:

- `categories`: categorias de gasto con icono y tono visual.
- `templates`: definiciones recurrentes o puntuales de gastos.
- `overrides`: cambios sobre ocurrencias concretas.
- `finance`: ingresos, salario, objetivos y aportaciones reales de ahorro.
- `deleted`: tombstones para evitar que deletes reaparezcan al mezclar stores.
- `preferences`: tema e idioma.

La normalizacion garantiza arrays y objetos minimos aunque se importe o cargue
un store antiguo o parcial.

## Gastos recurrentes

Un `ExpenseTemplate` representa la serie:

- Nombre, descripcion, importe y moneda `EUR`.
- Categoria.
- Fecha de inicio y posible fecha de fin.
- Dia de vencimiento.
- Regla de recurrencia.
- `reminder`: recordatorio opcional antes del cobro, con `enabled` y
  `daysBeforeCharge` de 1 a 5.
- `amountChanges`: precios con fecha (`{from, amount}`). Cada cobro cuesta el
  precio del ultimo cambio que ya habia empezado en su fecha
  (`templateAmountOn`); antes del primero rige `amount`.
- `pauses`: rangos de fechas (`{from, to?}`, ambos incluidos; sin `to`, hasta
  reanudar) en los que no se generan cobros.
- Datos de contrato opcionales (`ExpenseDetails`, `src/domain/expense-details.ts`):
  `notes`, `cancellationUrl` (solo http/https), `commitmentEndDate` (fin de la
  permanencia; `commitmentStatus` avisa en los ultimos 30 dias),
  `paymentMethod` (`card`, `direct_debit`, `transfer`, `cash`, `bizum`,
  `paypal`, `other`) y `paymentMethodDetail`.
- Estado `active`.
- Timestamps de creacion y actualizacion.

La recurrencia soporta:

- `once`: gasto puntual.
- `monthly`: mensual.
- `quarterly`: trimestral.
- `yearly`: anual, con `annualMonth` cuando aplica.
- `custom`: intervalo por dia, semana, mes o anio.
- `rrule`: preparado para reglas RRULE.

Una `ExpenseOccurrence` no es una entidad persistida por si misma. Se deriva de
un template, una fecha de ocurrencia y sus overrides. Incluye fecha estimada de
cobro, estado y orden visual.

La fecha estimada de cobro (`estimateChargeDate`) es el vencimiento o, si cae
en fin de semana o festivo bancario, el siguiente dia habil. Los festivos salen
de `src/domain/holidays.ts`, una tabla pura: los nueve nacionales de fecha fija,
Jueves y Viernes Santo (desde el domingo de Pascua) y los cierres de TARGET2
(Lunes de Pascua y 26 de diciembre), que liquida los adeudos SEPA. No incluye
festivos autonomicos ni locales ni traslados al lunes. "Atrasado" se mide
contra esta fecha.

Finalizar una suscripcion fija `endDate` en su ultimo cobro (incluido) y
pausarla añade un rango a `pauses`; ninguno de los dos tapa un cobro ya pagado.
Cambiar el importe de la serie desde un mes fija con override el importe que
tenian los cobros pagados y los del mes cerrado, y quita los cambios de precio
que empezaban antes; los meses anteriores ya son registros y no cambian.

## Overrides

`ExpenseOccurrenceOverride` guarda excepciones para una ocurrencia concreta:

- Estado: `due`, `paid` o `skipped`.
- Fecha movida (`dueDate`) cuando cambia respecto a la ocurrencia original.
- Orden manual (`sortOrder`).
- Cambios puntuales de nombre, importe o categoria.
- Datos de pago (`paidAt`, `amountPaid`). `amountPaid` es lo que costo de
  verdad: un recibo variable conserva lo previsto (`amount` de la serie o del
  override) y se ve la diferencia.
- Metadata de recordatorio descartado:
  `reminderDismissedAt` y `reminderDismissedChargeDate`.
- Nota opcional.

El patron importante es que el template conserva la serie, y el override cambia
solo una ocurrencia. Mover toda la serie actualiza el template; mover solo una
ocurrencia crea o actualiza un override.

## Categorias

Las categorias tienen `id`, `userId`, `name`, `icon`, `tone` y `updatedAt`. Los
tonos validos son `blue`, `green`, `orange`, `rose`, `violet` y `slate`. El
color real lo resuelve el design system mediante tokens de categoria.

Hay quince preset (`PRESET_EXPENSE_CATEGORIES`) y el usuario puede crear las
suyas (icono `Tag`), renombrarlas, cambiarles el color o borrarlas pasando sus
gastos a otra. `buildCategoryOptions` da la lista que se elige: las preset con
el color del usuario y despues las propias.

Cuando se crea un gasto desde texto o formulario, la app reutiliza la
categoria guardada con ese nombre (sin tildes ni mayusculas) o crea la preset
equivalente (General si no hay ninguna).

Los nombres guardados son los de las categorias preset y no llevan tildes
(`Alimentacion`, `Vehiculo`, `Educacion/Trabajo`). No se renombran para no romper
los stores existentes: `resolvePresetCategory` compara sin tildes y
`categoryLabel` (`src/shared/category-labels.ts`) muestra la etiqueta con tildes
y traducida. `resolveCategoryName` hace el camino inverso (de la etiqueta, en
cualquiera de los dos idiomas, al nombre guardado) para la importacion CSV.

## Ordenes de la captura

`src/domain/capture-commands.ts`: una `CaptureCommand` (`pay`, `skip` o
`move`) se refiere a un gasto existente por su nombre. `resolveCaptureCommand`
elige la serie mas parecida (`rankTemplatesForTarget`; si empatan, el usuario
elige), el cobro del mes que se mira o del mes nombrado, y detecta lo que no se
puede aplicar (ya pagado, ya saltado, sin fecha, a un mes cerrado). El mes que
se mira y el mes abierto siguen el ciclo de Ajustes, y mover usa los mismos
limites que la hoja de acciones del cobro (`occurrenceMoveRange` y
`canMoveOccurrence` en `budget-month.ts`). Mover toda la serie solo se ofrece
en un mensual que se queda en su mes, como al arrastrar.

## Finanzas

`FinanceStore` contiene:

- `incomeEvents`: ingresos puntuales con importe, fecha y nota.
- `monthlySalary`: salario por mes, indexado por `YYYY-MM`. Vale desde su mes
  hasta el siguiente con sueldo propio; uno con `onlyThisMonth` ("solo este
  mes") solo vale para su mes.
- `salaryExtraPays`: pagas extra vigentes desde su mes (meses 1-12 y, si no es
  un sueldo mas, su importe).
- `salaryReceipts`: respuesta a "¿Has cobrado?" por mes. Lo cobrado sustituye
  al sueldo previsto (fijo mas paga extra) de ese mes.
- `monthlySavingsTargets`: objetivo habitual efectivo desde un mes.
- `monthlySavingsContributions`: transferencia real registrada para cada mes.
- `monthClosures`: meses dados por terminados para pasar al siguiente.
- `budgetCycle`: `{anchor, updatedAt}`, mes natural (`calendar`, por defecto)
  o desde el dia de cobro (`payday`). Se elige en Ajustes.
- `balanceCheckins`: saldos de la cuenta `primary` por fecha
  (`{amount, updatedAt, deletedAt?}`). Es el registro de saldo de antes de las
  cuentas, que los builds anteriores siguen leyendo y escribiendo.
- `balanceAccounts`: cuentas por id (`{name, role, order, createdAt, updatedAt,
  deletedAt?}`). La `primary` solo aparece aqui cuando se edita.
- `accountCheckins`: saldos de las demas cuentas, uno por cuenta y dia, con la
  clave `${accountId}:${YYYY-MM-DD}` y el mismo valor que `balanceCheckins`.

La pestaña Mes (`/money`) calcula un `MonthlyMoneyPlan` con ingresos, gastos
planificados, ahorro reservado, capacidad, restante y faltantes.

Semantica de producto:

- Sueldo fijo, dia de cobro y objetivo habitual forman la base del plan.
- `monthlySavingsTargets` expresa cuanto se quiere ahorrar habitualmente.
- `monthlySavingsContributions` expresa cuanto se transfirio realmente ese mes.
- El restante es una proyeccion del mes completo. No es el saldo bancario y no
  incluye los gastos pequeños del dia a dia.
- La capacidad maxima es ingreso previsto menos gasto recurrente previsto; no
  presupone que todo ese importe vaya a ahorrarse.
- Cada cobro cuenta en el mes de su `dueDate`. La fase de un mes se mide contra
  el mes activo (el natural, o el siguiente si el natural esta cerrado en
  `monthClosures`): el activo es `current`, lo anterior `registered` y lo
  posterior `projected`.
- En un mes `registered` el ahorro reservado es solo la aportacion real: un
  objetivo que no se cumplio no resta del libre (M17).
- El dia de cobro solo cuenta con un sueldo configurado y se acota al ultimo
  dia del mes. "Hasta el cobro" (`buildPaydayOutlook`) suma lo pendiente que se
  carga antes del proximo cobro, atrasos incluidos.
- Hay una sola regla de dia de cobro (`salaryPaydayOf`): en el mes natural, su
  dia de cobro; con el ciclo anclado al cobro, el dia que abre el mes. La usan
  "Hasta el cobro", "¿Has cobrado?" y el aviso push del dia de cobro.
- El sueldo de un mes (`getMonthSalary`) es lo cobrado si se confirmo en
  "¿Has cobrado?" y, si no, el fijo mas la paga extra si toca. Lo leen el plan
  del mes, el resumen del mes y el coste por categoria.
- Un gasto creado con inicio en un mes pasado puede marcar sus cobros
  anteriores como pagados o saltados (`previousMonthsChargeDates`, M18).

## Cuentas

Las cuentas (`src/domain/balance-accounts.ts`) sirven para anotar a mano lo que
dice el banco en cada una y compararlo con el plan. Cada una tiene nombre,
papel y orden:

- `bills` ("Recibos"): de ella salen los recibos. Su ultimo saldo se compara con
  lo que queda por pagar en el mes activo, con la misma regla que "Por pagar"
  de Gastos (`monthPendingSummary`, via `pendingInBudgetMonth`): "Saldo X ·
  quedan Y por pagar · te sobran Z" o, si no llega, "te faltan Z" en color de
  aviso. Con varias cuentas de recibos se suma el ultimo saldo de cada una
  (`billsCoverage`). Si el saldo mas antiguo de los sumados es de antes del
  primer dia del mes activo, se dice de que fecha es.
- `savings` ("Ahorro"): su ultimo saldo junto al objetivo de ahorro del mes
  activo (`getMonthlySavingsTarget`) y el cambio desde el saldo anterior.
- `spending` ("Libre"): el dia a dia; su ultimo saldo y el cambio desde el
  anterior.

Lo que ensena cada papel sale de `accountInsight` y `billsCoverage`
(`src/features/plan/lib/account-summary.ts`).

Opcionalmente, una cuenta dice de que banco le llegan las notificaciones
(`bankSource`: `bbva`, `sabadell` u `other`) y los ultimos 4 digitos de su
tarjeta (`cardLast4`). Con ellos sus movimientos del banco se apuntan solos y
su saldo pasa a ser estimado (ver "Movimientos del banco").

Reglas:

- Un saldo por cuenta y dia: anotar otro el mismo dia lo sustituye. Se admiten
  saldos negativos.
- La cuenta `primary` es el registro de saldo de antes de las cuentas. Sin
  metadatos es una cuenta de recibos llamada "Cuenta de recibos" ("Bills
  account"), la primera de la lista, y solo se muestra si tiene saldos; asi un
  usuario nuevo empieza sin cuentas. Al renombrarla, cambiarle el papel o
  moverla se guardan sus metadatos en `balanceAccounts.primary`, pero sus
  saldos siguen en `balanceCheckins`. Borrar uno de sus saldos guarda tambien
  sus valores por defecto (con fecha de 1970, para que cualquier edicion real
  gane al fusionar): borrar saldos nunca borra la cuenta, tampoco el ultimo.
- Si alguna cuenta de recibos no tiene saldos, no entra en la suma y la
  comparacion lo dice.
- Un nombre vacio es el nombre por defecto de su papel ("Cuenta de recibos",
  "Cuenta de ahorro", "Cuenta del dia a dia").
- El orden se cambia de uno en uno (subir o bajar). Las cuentas que cambian de
  puesto se numeran de nuevo, asi que dos cuentas con el mismo orden (creadas a
  la vez en dos dispositivos) se separan al mover una.
- Borrar una cuenta pide confirmacion y deja `deletedAt` en la cuenta y en cada
  uno de sus saldos. Ese borrado gana siempre al fusionar; una cuenta borrada no
  admite saldos ni vuelve aunque otro dispositivo la edite.

La normalizacion v3 acepta stores antiguos. Antes de descartar datos bancarios
legacy convierte conciliaciones explícitas en overrides pagados. Si ya existe
un pago persistido para la misma ocurrencia, conserva su correccion manual y no
la reemplaza con el movimiento antiguo. No conserva movimientos, alias ni
cuentas que la app ya no usa.

## Movimientos del banco

Los movimientos leidos de las notificaciones del banco (MacroDroid, ver
[macrodroid.md](./macrodroid.md)) no viven en el store: los guarda el servidor
en `bank_events` y la app los lee con su sesion. Es una decision de producto
nueva (el importador bancario legacy sigue retirado): solo importe, tipo,
comercio, tarjeta y saldo leidos de cada aviso, nunca el texto.

Modelo (`BankEvent`, `src/domain/bank-events.ts`):

- `bank`: `bbva`, `sabadell` u `other`, por el nombre de la app o del paquete.
- `kind`: `purchase` (compras, pagos con tarjeta, retiradas de efectivo),
  `bizum_out`, `bizum_in`, `direct_debit` (recibo, cargo de recibo,
  domiciliacion, adeudo), `transfer_out`, `income` (nomina, ingreso, abono,
  transferencia recibida, devolucion) o `unknown`.
- `direction` (`out`/`in`) y `amount` siempre positivo.
- `merchant` (60 caracteres como mucho), `cardLast4`, `reportedBalance` (si el
  aviso dice "saldo…") y `occurredAt`.
- `status`: `new` (recien llegado), `needs_review` (no se sabe que es, en que
  sentido va o a que cuenta), `applied` (ya cuenta) o `ignored`.
- `accountId`: la cuenta a la que va; null si no se pudo asignar.

Lectura (`parseBankNotification`, `src/domain/bank-notifications.ts`): pura y
con tablas de frases por banco (`BANK_KIND_RULES`) y comunes
(`COMMON_KIND_RULES`), de la mas concreta a la mas general ("Devolucion de una
compra" es un ingreso). Importes en formato español ("12,00 €", "1.234,56 €",
"-12,00 EUR", "12.00 EUR", "12 euros"); el primero que no es un saldo es el del
movimiento y uno precedido de "saldo", "saldo disponible", "saldo actual"… es
`reportedBalance`. Se descartan enteros los codigos y avisos de seguridad y,
frase a frase, la publicidad; sin importe o sin palabra de movimiento no hay
movimiento. La clave de duplicado mezcla banco, texto normalizado y minuto de
publicacion. Las frases son supuestas: aun no hay muestras reales.

Cuenta de un movimiento (`resolveBankEventAccount`): la elegida a mano; si no,
la de esa tarjeta (`cardLast4`); si no, la unica de ese banco (`bankSource`);
con varias, la `spending` para compras y la `bills` para recibos; si no, sin
asignar (queda por revisar).

Casar con recibos (`matchBankEventToOccurrence`, `bank-matching.ts`): solo
cargos (`out`) y solo recibos pendientes del mes activo o que quedaron del
anterior (`matchableOccurrences`). Casa si el importe esta a ±1 € o ±5 % (lo
mayor), la fecha a 5 dias o menos del cargo previsto y, ademas, el comercio
contiene el nombre del gasto o esta contenido en el en palabras completas
("NETFLIX.COM" y "Netflix"), empieza una palabra con el si tiene 4 letras o
mas ("VODAFONEONO" y "Vodafone"), comparten una palabra de 4 letras o mas, o
es el unico recibo con ese importe exacto en esas fechas. Un trozo de palabra
no basta: "Gas" no casa con "GASOLINERA" ni "Bar" con "BARBERIA". Con
varios posibles gana el que tiene el nombre, luego el importe y luego la fecha
mas cercanos. La app lo usa para pagarlo con el importe real
(`planBankEventApplication`: un recibo solo lo paga un movimiento) y el
servidor para no avisar de un recibo que ya se esperaba.

Saldo estimado (`estimateAccountBalance`): el ultimo saldo anotado menos lo que
salio y mas lo que entro despues (`isAfterCheckin`), sin los ignorados. El dia
del movimiento se cuenta en la zona de los avisos, la misma en la app y en el
servidor. Despues son los dias siguientes y, si el saldo se anoto ese mismo
dia (su `updatedAt` cae en su fecha), lo de despues de anotarlo: anotar 210 €
por la mañana y comprar por la tarde ya resta la compra. Un saldo anotado otro
dia para una fecha pasada incluye todo ese dia. Un movimiento con `reportedBalance` sustituye la estimacion desde
ese punto. Sin saldo anotado ni saldo del banco no hay estimacion. La cuenta
enseña "Saldo estimado" con el ultimo saldo anotado debajo y los movimientos
desde entonces, y la cobertura de recibos (`billsCoverage`, via
`currentBalance`) suma el estimado de cada cuenta de recibos y lo dice.

## Mes del presupuesto

Gastos y Mes reparten los recibos por meses de presupuesto con id `YYYY-MM`
(`src/domain/budget-cycle.ts`). Por defecto son meses naturales. Con el ciclo
anclado al cobro, cada mes empieza el dia de cobro configurado para ese mes y
termina el dia antes del siguiente inicio, y lleva el nombre del mes que tiene
la mayor parte de sus dias:

- Cobro del 16 al 31: "noviembre" empieza el dia de cobro de octubre (cobro el
  28: del 28 de octubre al 27 de noviembre).
- Cobro del 1 al 15: "noviembre" empieza el dia de cobro de noviembre (cobro el
  5: del 5 de noviembre al 4 de diciembre).
- Un cobro el 29, 30 o 31 cae el ultimo dia de los meses mas cortos.
- Un mes sin sueldo configurado es natural, pero termina donde empieza el
  siguiente: los meses se encadenan sin huecos ni solapes aunque cambie el dia
  de cobro.

El mes activo, los cierres (tambien el cierre con restos), el "Por pagar",
"Hasta el cobro", la timeline, el plan del mes, el anual, la revision y el
cambio de importe de una serie "desde este mes" o "desde el mes que viene"
(`activeBudgetMonth`) usan esos dias. El sueldo, el ahorro y los cierres siguen
indexados por el id del mes; con el ciclo anclado al cobro, la nomina que abre
un mes es el sueldo de ese mes (la del 28 de octubre es la de "noviembre"), y
"¿Has cobrado?" la guarda en ese mes. El historial que se congela en
`occurrenceRecords` se cierra siempre por mes natural.

## Preferencias

Las preferencias persistidas son:

- `theme`: una de las paletas declaradas en `AppTheme`, incluidas las de
  Noctalia.
- `language`: `es` o `en`.

El tema se aplica al DOM con `data-theme`. El idioma se aplica al atributo
`lang`. Ambos tambien se guardan en cookies para mantener la shell visual y de
idioma entre cargas.

## Tombstones

`deleted` conserva ids eliminados de:

- Categorias.
- Templates.
- Overrides.
- Income events.
- Registros históricos de ocurrencias.
- Aportaciones reales de ahorro.

Esto evita que un elemento borrado en un dispositivo reaparezca cuando se mezcla
con un store cloud o local que todavia lo tenia. Los tombstones son parte del
modelo actual y deben preservarse en persistencia y sync.

## Invariantes utiles

- La moneda de gastos e ingresos es `EUR`.
- El store debe pasar por normalizacion antes de usarse si viene de Supabase o
  almacenamiento local antiguo.
- Los comandos deben mantener la forma completa de `ExpenseStore`.
- Los ids de entidades sincronizables no deben reutilizarse.
- Los deletes deben anadir tombstones cuando el dato puede existir en otro
  dispositivo.
