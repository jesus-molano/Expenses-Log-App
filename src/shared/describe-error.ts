// Para los logs del servidor: solo el nombre, el código y el mensaje del
// error, nunca los datos de la petición ni del store.
export function describeError(error: unknown) {
  if (error instanceof Error) return { name: error.name, message: error.message };
  if (error && typeof error === "object") {
    const { code, message } = error as { code?: unknown; message?: unknown };
    return { code, message };
  }
  return { message: String(error) };
}
