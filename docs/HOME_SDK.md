# SDK de las Google Home APIs

No está publicado en Maven. Se descarga de `https://storage.googleapis.com/home_sdk_android/home.android.sdk_<versión>.zip`
(bucket `home_sdk_android` del proyecto `home-api-public-beta`; lista en https://developers.home.google.com/apis/android/sdk)
y se descomprime tal cual en `%USERPROFILE%\.m2\repository`. `settings.gradle.kts` lo toma de `mavenLocal()` solo para
`play-services-home` y `play-services-home-types`. Versión actual: 1.12.0 (17.12.0). Pide kotlinx-coroutines 1.11 o más.
