# Cehome: la casa (luces Hue, enchufes, altavoces) en una sola app
App Android (Kotlin + Compose) de la familia Ce. Normas de la familia: `D:\cesar\Documents\Claude Projects\Ce\CLAUDE.md` (leerlo). Lo común vive en el submódulo `CeKit/` (repo CactusRitter/CeKit): **no se copia código común a la app**; se arregla en CeKit y se actualiza el puntero (`git -C CeKit pull origin main`).

- Paquete `com.cehome.app` · versión `0.1.0` (versionCode 1, sin publicar) · **minSdk 29** (las Google Home APIs piden Android 10) · targetSdk 36 · repo `https://github.com/CactusRitter/Cehome` (pendiente de crear).
- Gradle: raíz `.`. Compilar/tests: `./gradlew.bat :app:testDebugUnitTest :app:assembleDebug`; `powershell -File CeKit\scripts\test.ps1`.
- SDK de Google Home: no está en Maven; ver `docs/HOME_SDK.md` (se descomprime en `~\.m2`). Exige kotlinx-coroutines 1.11.
- Firma: `keystore/cehome-release.jks` (copia en Drive `Ce Apps\Común`). **Debug también se firma con la clave de release**: el cliente OAuth de Google (proyecto `cehome`, ver `Ce/docs/NUBE.md`) va atado a su SHA-1.
- Emulador: solo con el turno (`Ce\scripts\emu-lock.ps1 acquire <Sesion>` / `release`), siempre `adb -s emulator-5554`, nunca `installDebug`/`connectedAndroidTest` sin `ANDROID_SERIAL=emulator-5554`. Hue y Google Home solo se pueden probar de verdad en el S26 (cuenta y wifi de César).
- Publicar: solo con orden de César o de la sesión Ce → `CeKit\scripts\release.ps1 -Version x.y.z` (notas en `release-notes\x.y.z.md`). Mientras: «Sin publicar» en CHANGELOG.md.
- Textos solo en `values`, `values-es`, `values-de` (alemán «du»); los comunes están en el kit.
- Diseño: solo CeTheme/glass del kit; sin colores, radios ni animaciones propios.
- Específico de Cehome: en casa las luces van por la API local del puente de Hue (CLIP v2, certificado fijado en el primer emparejamiento); fuera, por Google Home (las órdenes solo funcionan con la app delante y a veces fallan una vez: se reintenta). Altavoces/TV/proyectores, siempre por Google Home. Estudio y pruebas: `Ce/docs/CEHOME.md`.
