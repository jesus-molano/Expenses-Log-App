# Notificaciones del banco con MacroDroid

Una PWA no puede leer las notificaciones de otras apps. En Android,
[MacroDroid](https://play.google.com/store/apps/details?id=com.arlosoft.macrodroid)
las lee por nosotros y las reenvía a la app: cada pago con tarjeta, Bizum,
recibo o ingreso de BBVA o Sabadell llega a `POST /api/bank-notifications`, que
apunta el importe real, estima el saldo de la cuenta y avisa si la cuenta de
recibos ya no llega a lo que queda por pagar este mes.

## Activarlo

1. Entra con Google en la app (las notificaciones se guardan en tu cuenta).
2. Ajustes → **Notificaciones del banco** → **Configurar** → **Activar**.
3. La hoja enseña la **URL** y el **token** con un botón para copiar cada uno.
   El token es como una contraseña: quien lo tenga puede enviar movimientos a
   tu cuenta. Solo se muestra esa vez; si lo pierdes, **Crear un token nuevo**
   (pide confirmación) invalida el anterior y hay que pegar el nuevo en
   MacroDroid.
4. En Cuentas, edita cada cuenta y elige **Notificaciones de** (BBVA, Sabadell
   u otro banco). Si tienes dos cuentas del mismo banco, rellena los **últimos
   4 dígitos de la tarjeta** de cada una.

## La macro de MacroDroid

1. Instala MacroDroid desde Google Play y crea una macro nueva («Añadir
   macro»).
2. **Disparador**: «Notificación recibida» (si no lo encuentras, búscalo con
   la lupa). Elige «Seleccionar aplicaciones» y marca BBVA y Sabadell. Dale a
   MacroDroid acceso a las notificaciones cuando lo pida.
3. **Acción**: «Petición HTTP» (si no la encuentras, búscala con la lupa):
   - Método: `POST`.
   - URL: la que enseña la app (`https://<tu-dominio>/api/bank-notifications`).
   - Cabecera: `Authorization` con el valor `Bearer <token>` (la palabra
     Bearer, un espacio y el token).
   - Tipo de contenido: `application/json`.
   - Cuerpo:

     ```json
     {
       "app": "<nombre de la aplicación>",
       "title": "<título de la notificación>",
       "text": "<texto de la notificación>"
     }
     ```

     Sustituye cada `<…>` con el botón de **texto mágico** de MacroDroid
     (nombre de la aplicación, título y texto de la notificación), dejando las
     comillas. No hace falta escribir la sintaxis de las variables a mano. Si
     el texto trae saltos de línea, el servidor los lee como espacios.
     Opcional: `"postedAt"` con la hora de la notificación en ISO 8601 o en
     epoch; si no llega, se usa la hora de llegada.
4. **Batería**: Ajustes de Android → Aplicaciones → MacroDroid → Batería → «Sin
   restricciones» (el nombre cambia según el fabricante). Si no, Android puede
   dormir MacroDroid y perder avisos.

Los nombres exactos de los menús de MacroDroid no se han comprobado en un
móvil: si alguno no coincide, el buscador de disparadores y acciones lo
encuentra por su nombre.

## Probar

- **Probar** en la hoja de Ajustes manda una notificación de ejemplo a la misma
  ruta, con el token que se acaba de mostrar, sin guardarla, y enseña lo que se
  leyó ("Compra 12,00 € · PRUEBA MACRODROID · Sabadell · sale dinero").
- Después, haz un pago pequeño o un Bizum. En unos segundos aparece en Cuentas
  (el botón de actualizar trae los últimos movimientos). El servidor responde
  `{"stored":true}`, `{"duplicate":true}` (la misma notificación dos veces) o
  `{"ignored":true,"reason":"…"}` (un código, publicidad, sin importe…). Si no
  llega nada, el registro del sistema de MacroDroid dice si la petición falló.
- La fila de Ajustes dice cuándo llegó el último aviso.

## Qué hace la app con cada movimiento

- Un cargo que casa con un recibo pendiente del mes (importe parecido, fecha
  cercana y el comercio se parece al nombre del gasto) lo marca pagado con el
  importe real y avisa "Pagado desde la notificación del banco", con Deshacer.
- El resto solo cuenta para el saldo estimado de su cuenta: el último saldo
  anotado menos lo que salió y más lo que entró desde entonces (si el saldo se
  anotó hoy, cuenta lo de después de anotarlo). Si la notificación dice el
  saldo ("Saldo disponible: …"), ese manda.
- Lo que no se puede asignar a ninguna cuenta (o no se entiende bien) queda en
  **Por revisar**: asignarlo a una cuenta, "Es un recibo" (elegir cuál) o
  Ignorar.
- Tras una compra en la cuenta de recibos, si su saldo estimado menos lo que
  queda por pagar baja del **margen** (0 € por defecto), llega un aviso push:
  "Compra 12,00 € · MERCADONA / Sabadell: te quedan unos 198,00 € y faltan
  200,00 € de recibos (te faltan 2,00 €)". Se desactiva en la misma hoja.

## Privacidad

- Solo se guarda lo leído: importe, tipo, sentido, comercio, últimos 4 dígitos
  y el saldo si lo dice. Nunca el texto entero. Del comercio se quitan los
  números de cuenta y cualquier serie de 6 cifras o más (cuentas, teléfonos).
- Los códigos de un solo uso y los avisos de seguridad ("código", "clave",
  "OTP", "contraseña", "verificación", "no compartas"…) se descartan sin
  guardar nada.
- Los movimientos se borran a los 180 días.
- **Desactivar** revoca el token al momento.

## Si un aviso real no se lee bien

Las frases de cada banco están en tablas en `src/domain/bank-notifications.ts`
(`BANK_KIND_RULES` por banco y `COMMON_KIND_RULES`), escritas sin muestras
reales todavía. Para un aviso que no se entiende:

1. Copia el texto exacto de la notificación (sin códigos ni datos sensibles).
2. Añade la frase como una fila en la tabla de su banco, por ejemplo
   `{ kind: "purchase", direction: "out", phrases: ["pago con tarjeta"] }`.
3. Añade la muestra como caso en `src/domain/bank-notifications.test.ts`.
