# Notificaciones del banco con MacroDroid

Una PWA no puede leer las notificaciones de otras apps. En Android,
[MacroDroid](https://play.google.com/store/apps/details?id=com.arlosoft.macrodroid)
las lee por nosotros y las reenvia a la app: cada pago con tarjeta, Bizum,
recibo o ingreso de BBVA o Sabadell llega a `POST /api/bank-notifications`, que
apunta el importe real, estima el saldo de la cuenta y avisa si la cuenta de
recibos ya no llega a lo que queda por pagar este mes.

## Activarlo

1. Entra con Google en la app (las notificaciones se guardan en tu cuenta).
2. Ajustes → **Notificaciones del banco** → **Configurar** → **Activar**.
3. La hoja ensena la **URL** y el **token** con un boton para copiar cada uno.
   El token es como una contrasena: quien lo tenga puede enviar movimientos a
   tu cuenta. Solo se muestra esa vez; si lo pierdes, **Crear un token nuevo**
   invalida el anterior.
4. En Cuentas, edita cada cuenta y elige **Notificaciones de** (BBVA, Sabadell
   u otro banco). Si tienes dos cuentas del mismo banco, rellena los **ultimos
   4 digitos de la tarjeta** de cada una.

## La macro de MacroDroid

1. Instala MacroDroid desde Google Play y crea una macro nueva («Añadir
   macro»).
2. **Disparador**: «Notificación recibida» (en Aplicaciones). Elige
   «Seleccionar aplicaciones» y marca BBVA y Sabadell. Dale a MacroDroid acceso
   a las notificaciones cuando lo pida.
3. **Acción**: «Petición HTTP» (en Conectividad):
   - Método: `POST`.
   - URL: la que ensena la app (`https://<tu-dominio>/api/bank-notifications`).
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

     Sustituye cada `<…>` con el boton de **texto magico** de MacroDroid
     (nombre de la aplicacion, titulo y texto de la notificacion), dejando las
     comillas. No hace falta escribir la sintaxis de las variables a mano.
     Opcional: `"postedAt"` con la hora de la notificacion en ISO 8601 o en
     epoch; si no llega, se usa la hora de llegada.
4. **Bateria**: Ajustes de Android → Aplicaciones → MacroDroid → Bateria → «Sin
   restricciones». Si no, Android puede dormir MacroDroid y perder avisos.

## Probar

- **Probar** en la hoja de Ajustes manda una notificacion de ejemplo a la misma
  ruta, con el token que se acaba de mostrar, sin guardarla, y ensena lo que se
  leyo ("Compra 12,00 € · PRUEBA MACRODROID · Sabadell · sale dinero").
- Despues, haz un pago pequeno o un Bizum. En unos segundos aparece en Cuentas
  (el boton de actualizar trae los ultimos movimientos). El registro de
  MacroDroid ensena la respuesta del servidor: `{"stored":true}`,
  `{"duplicate":true}` (la misma notificacion dos veces) o
  `{"ignored":true,"reason":"…"}` (un codigo, publicidad, sin importe…).
- La fila de Ajustes dice cuando llego el ultimo aviso.

## Que hace la app con cada movimiento

- Un cargo que casa con un recibo pendiente del mes (importe parecido, fecha
  cercana y el comercio se parece al nombre del gasto) lo marca pagado con el
  importe real y avisa "Pagado desde la notificacion del banco", con Deshacer.
- El resto solo cuenta para el saldo estimado de su cuenta: el ultimo saldo
  anotado menos lo que salio y mas lo que entro desde entonces. Si la
  notificacion dice el saldo ("Saldo disponible: …"), ese manda.
- Lo que no se puede asignar a ninguna cuenta (o no se entiende bien) queda en
  **Por revisar**: asignarlo a una cuenta, "Es un recibo" (elegir cual) o
  Ignorar.
- Tras una compra en la cuenta de recibos, si su saldo estimado menos lo que
  queda por pagar baja del **margen** (0 € por defecto), llega un aviso push:
  "Compra 12,00 € · MERCADONA / Sabadell: te quedan unos 198,00 € y faltan
  200,00 € de recibos (te faltan 2,00 €)". Se desactiva en la misma hoja.

## Privacidad

- Solo se guarda lo leido: importe, tipo, sentido, comercio, ultimos 4 digitos
  y el saldo si lo dice. Nunca el texto entero.
- Los codigos de un solo uso y los avisos de seguridad ("codigo", "clave",
  "OTP", "contraseña", "verificacion", "no compartas"…) se descartan sin
  guardar nada.
- Los movimientos se borran a los 180 dias.
- **Desactivar** revoca el token al momento.

## Si un aviso real no se lee bien

Las frases de cada banco estan en tablas en `src/domain/bank-notifications.ts`
(`BANK_KIND_RULES` por banco y `COMMON_KIND_RULES`), escritas sin muestras
reales todavia. Para un aviso que no se entiende:

1. Copia el texto exacto de la notificacion (sin codigos ni datos sensibles).
2. Añade la frase como una fila en la tabla de su banco, por ejemplo
   `{ kind: "purchase", direction: "out", phrases: ["pago con tarjeta"] }`.
3. Añade la muestra como caso en `src/domain/bank-notifications.test.ts`.
