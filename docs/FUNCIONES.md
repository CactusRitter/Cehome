# Funciones de Cehome
| Función | Dónde | Notas |
|---|---|---|
| Casa: una tarjeta por sala (interruptor y brillo de toda la sala; al tocarla, cada luz/enchufe y sus escenas) | `ui/HomeScreen.kt` | Cambia al momento en pantalla y luego confirma la casa |
| Altavoces y pantallas (encender, volumen) | `ui/HomeScreen.kt`, `google/GoogleHome.kt` | Los Nest Audio (llamados «Dormitorio» y «Salón»), el Surround Hub X y los proyectores |
| Hue en casa: buscar el puente (mDNS y discovery.meethue.com), emparejar con el botón, olvidar | `hue/HueBridge.kt`, `ui/ConnectionsPage.kt` | Certificado fijado al emparejar; si el router cambia la IP, se vuelve a buscar |
| Hue: salas, luces, enchufes, escenas y cambios al momento (event stream) | `hue/HueSource.kt` | Se reconecta mientras la app está abierta |
| Google Home: dar acceso, leer la casa y mandar órdenes (encender, brillo, volumen) | `google/GoogleHome.kt` | Reintenta una vez |
| Elegir de dónde vienen las luces (Hue si responde; si no, Google Home) | `home/HomeRepository.kt` | La barra de arriba dice «En casa» o «Fuera de casa» · Sin wifi ni se intenta el puente; al entrar o salir de la wifi con la app abierta se vuelve a leer la casa |
| Ajustes: Conexiones, Apariencia, Actualizaciones, Diagnóstico | `ui/SettingsScreen.kt` | Apariencia, actualizaciones y diagnóstico son del kit |
