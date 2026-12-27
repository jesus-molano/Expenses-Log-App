# Releases firmadas y corte en Samsung Galaxy S26 Ultra

La app nativa Android (`android/`) vive junto a la web congelada en la raíz del repositorio. **Nunca crees una carpeta `app/` en la raíz** (Next.js la priorizaría sobre `src/app/`).

Esta guía resume las tres acciones que dependen directamente del dueño del repositorio antes y durante el corte en el Galaxy S26 Ultra.

---

## 1. Supabase Auth y desarrollo local

1. En el panel de **Supabase → Authentication → URL Configuration → Redirect URLs**, añade estas dos URLs exactas:
   - **Release:** `expenselog://auth/callback`
   - **Debug:** `expenselog-debug://auth/callback`
2. En local, el build Android **reutiliza automáticamente** `NEXT_PUBLIC_SUPABASE_URL` y `NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY` (o `NEXT_PUBLIC_SUPABASE_ANON_KEY`) del `.env.local` de la WebApp en la raíz si existe (nunca lee `SUPABASE_SERVICE_ROLE_KEY` ni claves privadas). Si no tienes `.env.local`, puedes definirlas en `android/local.properties` (ignorado por Git):

```properties
SUPABASE_URL=https://<tu-proyecto>.supabase.co
SUPABASE_PUBLISHABLE_KEY=<tu-clave-publishable-o-anon>
```

> El repositorio es público: **jamás** pongas `service_role`, claves privadas de Gemini ni keystores dentro de `android/` o en el APK.

---

## 2. Clave de firma, GitHub Releases y Obtainium

El workflow [`.github/workflows/android-release.yml`](../.github/workflows/android-release.yml) compila y firma automáticamente el APK release al publicar un tag `v*` desde `main`, calcula `versionCode = mayor*10000 + menor*100 + parche`, verifica la firma con `apksigner` y publica el APK junto a `SHA256SUMS.txt`.

### 2.1. Generar el keystore PKCS12

```bash
keytool -genkeypair -v \
  -storetype PKCS12 \
  -keystore expenselog-release.jks \
  -keyalg RSA -keysize 4096 -validity 10000 \
  -alias expenselog
```

Guarda **dos copias offline** fuera de GitHub (por ejemplo gestor de contraseñas + disco cifrado). Si pierdes el keystore no podrás actualizar la app instalada sin desinstalar y perder datos locales.

### 2.2. Obtener `KEYSTORE_BASE64`

```bash
base64 -w 0 expenselog-release.jks
```

### 2.3. Cargar los 6 secretos del entorno `release` en GitHub

En **Settings → Environments → `release` → Environment secrets**, añade:

| Secreto | Valor |
| --- | --- |
| `SUPABASE_URL` | URL del proyecto Supabase |
| `SUPABASE_PUBLISHABLE_KEY` | Clave publishable/anon pública |
| `KEYSTORE_BASE64` | Salida de `base64 -w 0 expenselog-release.jks` |
| `KEYSTORE_PASSWORD` | Contraseña del keystore |
| `KEY_ALIAS` | Alias (`expenselog`) |
| `KEY_PASSWORD` | Contraseña de la clave privada |

### 2.4. Publicar `v1.0.0` y configurar Obtainium

1. Fusiona los cambios en `main` y crea el tag:
   ```bash
   git tag -a v1.0.0 -m "Primera release nativa Android"
   git push origin v1.0.0
   ```
2. Comprueba que el workflow termina en verde y publica el APK + `SHA256SUMS.txt` en **Releases**.
3. En el Samsung Galaxy S26 Ultra, instala **Obtainium** y añade la URL de este repositorio de GitHub para recibir actualizaciones automáticas de cada APK firmado.

---

## 3. Checklist de corte en Samsung Galaxy S26 Ultra

1. **Confirmar última sincronización en la PWA:** abre la web actual y verifica que no hay cambios pendientes sin subir.
2. **Exportar copia JSON de seguridad:** descarga una copia JSON completa desde Ajustes de la web y guárdala fuera del teléfono.
3. **Instalar el APK firmado `v1.0.0`:** descárgalo desde GitHub Releases / Obtainium.
   - *Nota One UI:* si **Auto Blocker (Bloqueador automático)** de Samsung bloquea la instalación directa, desactívalo temporalmente solo durante la instalación o instala por ADB (`adb install -r`) y vuelve a activarlo después.
4. **Iniciar sesión con Google y contrastar datos:** entra en **Ajustes → Cuenta** y compara al menos **3 meses** de recibos pendientes, pagados, saltados y ahorro frente a la web.
   - Los datos de ahorro existentes (`monthlySavingsContributions`) se migran automáticamente a apuntes con id determinista `legacy:<monthId>` sin duplicarse.
   - El tema Noctalia elegido vive solo en `DevicePrefs` del móvil para no alterar la web congelada.
5. **Desactivar automatizaciones antiguas:** una vez validada la app nativa en uso real, apaga las reglas de **MacroDroid** y el **cron de avisos Web Push**.
   - **No borres** las tablas `bank_events` ni `bank_ingest_tokens` en Supabase hasta decidirlo explícitamente en un paso aparte.
6. **Retirar la web en un PR posterior:** **desconecta Vercel de Git antes** de fusionar el borrado de los ficheros web congelados en la raíz del repo.
