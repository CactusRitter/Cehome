# Cambios de Cehome

## Sin publicar
- **Películas, escanear:** una caja que la tienda llama «Belle 4K (Blu-ray)» entra como 4K, y la película con el título exacto sale antes que las parecidas («La Belle»).

## 3.14.2 — 2026-12-31
- **Películas, packs:** una caja que solo dice en su edición cuántas películas trae («3-Movie Collection», «4-Filme Set») entra como caja con todas, no como la primera película.

## 3.14.1 — 2026-12-29
- **Al salir de casa sin internet:** las luces prueban también por la red que Android da a la rutina, y se reintenta antes (al minuto, a los 2, 5, 15 y 30).
- **Diagnóstico:** si la nube de Hue no contesta, dice si el móvil estaba sin conexión o si no se la daba a Cehome.
- **Batería:** con Cehome cerrada ya no se pregunta a Spotify qué suena. Inicio y Música lo hacían cada 5 o 10 segundos, también de noche, hasta que Android cerraba la app.
- El registro dice de qué tipo es cada paso de una rutina.

## 3.14.0 — 2026-12-28
- **Hue fuera de casa:** en Ajustes → Conexiones se conecta la cuenta de Philips Hue, una vez por móvil. Fuera de casa, las luces, los enchufes y las escenas van entonces por la nube de Hue y no por Google Home. Pensado para «Salir de casa», que fallaba con el móvil bloqueado.
- **Al llegar, con la cuenta de Hue conectada,** las luces no esperan a la wifi.
- **Al salir de casa:** si Google Home no contesta en 8 segundos con Cehome en segundo plano, se estrena la conexión, y el primer reintento es al minuto. Sirve cuando el móvil está desbloqueado; bloqueado, Google Home no contesta a ninguna app (fallo suyo sin arreglar).
- **Al llegar a casa:** se espera a la wifi 45 segundos, no 4 minutos; si no está, las luces van por Google Home. Solo las rutinas con pasos del Hub esperan más, porque lo necesitan.
- **Diagnóstico:** cada rutina dice si el móvil estaba bloqueado, por qué red iba, cómo está la nube de Hue, de dónde salieron las luces y lo que tardó cada paso; cada orden a la nube, su respuesta y su tiempo.
- El registro dice cuándo se renueva la conexión con Google Home y cuándo empieza cada reintento.

## 3.13.1 — 2026-12-27
- **Idiomas:** cada idioma enseña todas sus pistas (Dolby Atmos, TrueHD 7.1, DTS-HD…), no solo la primera.
- Dentro de una serie, cada caja dice si es serie o película, y las temporadas cuántos episodios tienen.

## 3.13.0 — 2026-12-27
- **Películas y series:** una serie con varias cajas ocupa un solo sitio en la estantería. Al tocarla salen sus temporadas y sus películas en orden, y debajo las que quieres, con «Ya la tengo» y «Añadir a…». Las películas se unen por el nombre; se cambia en «Pertenece a».
- **Anime:** se marca solo (animación japonesa) y se puede cambiar a mano.
- Filtros Todas, Películas, Series, Anime y Quiero; 4K, Blu-ray y 3D están en «Formato», junto al orden, y se combinan con los otros.
- **«Elige por mí» propone solo películas**, no temporadas.
- **Idiomas:** botón en la ficha que abre una ventana con el audio (y cómo suena) y los subtítulos de cada disco. Se buscan solos por el código de barras; si faltan o están mal, se ponen a mano.

## 3.12.2 — 2026-12-26
- **Al llegar a casa las luces se encienden sin esperar a Google Home.** Si tardaba en contestar, la rutina se quedaba 20 segundos parada aunque el puente de Hue ya estuviera listo. Vale para todos los pasos de luces, escenas y enchufes en casa.

## 3.12.1 — 2026-12-24
- **Al salir de casa, si Google Home no contesta, lo vuelve a intentar** a los 2, 5, 10, 20 y 30 minutos, mientras sigas fuera; el aviso «no se pudo» desaparece solo cuando lo consigue.
- Ajustes → Casa: permiso para funcionar sin el límite de batería de Android, que puede dejar a Cehome sin internet con el móvil dormido.

## 3.12.0 — 2026-12-24
- Películas también **como lista**, con el título entero, el año, la dirección, los discos y la nota: el botón está junto al orden, como en Música.
- Filtro **Blu-ray** (las que no traen 4K). «Escanear» está ahora en el menú del «+».
- **Elegir la carátula:** al tocarla en la ficha salen todas las que tiene TMDB de esa película o temporada.
- **Buscar por título** enseña también la caja con todas las películas de una saga («Jurassic Park»), sin tener que elegir «Caja»; si escribes «trilogía», deja elegidas las tres primeras.

## 3.11.2 — 2026-12-24
- Escanear una temporada compara con el nombre de la temporada: TMDB tiene, como películas, una obra de teatro y un recopilatorio de casi cada una (Demon Slayer).
- «¿No es esta?» en la ficha: vuelve a buscar el código y cambia la película equivocada.
- Una trilogía escrita a mano se completa con la saga; la foto solo propone títulos que se leen en ella.

## 3.11.1 — 2026-12-24
- Escanear compara películas y series y elige la que mejor encaja con el nombre de la caja: con las cajas de Demon Slayer salía una película de terror de 2003.

## 3.11.0 — 2026-12-24
- **Escanear conoce también las cajas británicas** (iMusic): las seis de Demon Slayer. Entiende las temporadas por su nombre y las partes («Part 2»).
- Un código que nadie conoce se vuelve a escanear solo, por si se leyó mal (pasaba con uno de cada cinco); si sale el mismo, ofrece la foto y lo demás.
- La cabecera se desenfoca más despacio, sin que se note la línea.
- **Ficha de una película:** dirección, reparto y género; en una trilogía, duración y dirección de cada una. Las que ya tenías se completan solas al abrir Películas. Buscar encuentra también por director o actor.

## 3.10.0 — 2026-12-24
- **Escanear conoce muchas más cajas:** pregunta primero a bluray-disc.de, que da la edición exacta y sus discos (11 de las 12 primeras cajas de César; antes 5), luego al catálogo de las bibliotecas alemanas y por último a las tiendas.
- Reconoce trilogías (se guardan con sus tres películas), temporadas y discos importados que lista esa web; si nadie conoce el código, «Buscar en internet».
- La película que propone sale en grande, con «Añadirla» y «La quiero»: un toque la guarda con su código, su edición y sus discos.
- Un código leído sin su primer número ya no se busca en vano: se pide escanear otra vez.
- Ya no salen películas que no tienen nada que ver (con «2001» salían las de Kirk Douglas).
- **Cabecera:** lo que pasa por debajo al deslizar se desenfoca en vez de cortarse en seco, en todas las pantallas.

## 3.9.0 — 2026-12-24
- **Escanear reconoce la película:** busca el código en una base de datos de tiendas (UPCitemdb), entiende los títulos en alemán o español y propone cuál es, primero las de tu estantería; se guarda con un toque y sigues con «Escanear otra». Si es nueva, la añade con su carátula y sus discos.
- Si nadie conoce el código, se hace una foto de la carátula o del lomo y Cehome lee el título.
- Al escribir en Ajustes, la página ya no se sube por debajo de la hora ni se corta antes del teclado.
- El botón para desconectar TMDB decía «Desconectar Spotify».

## 3.8.0 — 2026-12-23
- **Películas** (menú ☰): la estantería de los discos que tienes y los que quieres comprar, con carátulas, nota en estrellas (de 1 a 10), el código de barras de cada caja y su edición. Busca por título, edición o código; filtra por 4K, 3D y «Quiero»; ordena por título, nota, año o últimas añadidas; y «Elige por mí» saca una cualquiera.
- El código se lee con la cámara (sin que Cehome pida permiso) o se escribe; avisa si los números no cuadran. Escanear en una tienda dice si ya tienes esa caja.
- Las carátulas y los datos salen de TMDB con una clave propia, gratis (Ajustes → Conexiones). También hay series por temporadas y cajas con varias películas, cada una con su nota.
- La copia de seguridad lleva las películas aparte, con su casilla.

## 3.7.0 — 2026-12-23
- **Salir de casa:** si Google Home tarda en contestar, Cehome le vuelve a preguntar antes de dar la rutina por fallida. A veces no apagaba las luces hasta que tocabas el aviso.
- Un nombre largo ya no queda pegado al interruptor de su tarjeta.
- En los diseños que no son Cristal, todas las tarjetas tienen las esquinas igual de redondas; unas las reducían dos veces.
- Brutalista: ya no sale un hilo blanco en la esquina de abajo a la derecha de tarjetas y botones.

## 3.6.0 — 2026-12-23
- **Salas:** la pantalla de una sala enseña sus luces, cada una con su interruptor; tocar el nombre abre la luz y volver regresa a la sala.
- **Editor de rutinas:** la cabecera ya no se va al bajar; los «Añadir…» están en línea con las filas; «No repetir durante» es ahora «Repetir», con su flecha; los siete días caben en una línea; y ya no se dice dos veces si tienen que cumplirse todas las condiciones.
- El aviso de una rutina que necesita tu casa mandaba a un sitio equivocado: se marca en Ajustes → Casa.
- **Surround Hub:** en casa está siempre en Dispositivos, aunque Google Home no conteste, y tocar «Hub activado» en Inicio lo abre. «Ajustes avanzados» es una fila con su flecha, y dentro hay más aire y los botones − y + están en línea.
- Los altavoces se encienden con el mismo interruptor que las luces; lo que está apagado no enseña barra, y no se repite la sala dentro de su pestaña.
- **Widgets con el aspecto de los de Celander.** «Música»: bajar y subir el volumen ya no llevan el mismo dibujo, y pequeño quita lo que no cabe en vez de cortarlo. «Mi hogar»: dice cuántas luces hay encendidas, y si no encuentra ningún favorito enseña las salas.
- Retoques: el número de rutinas es el de las que hay debajo; sin favoritos a mano no queda su rótulo suelto; en la tableta, la ventana de un aparato empieza a la altura de las columnas y el número de altavoces lleva su icono; mismos rótulos, letra y márgenes en las pantallas de una luz, una sala y el Hub.

## 3.5.1 — 2026-12-23
- **Puente Hue: emparejar uno nuevo no funcionaba desde la 3.3.3**, y uno emparejado antes no llegaba a guardar su certificado. Arreglado: el certificado se toma de la propia conexión.
- «Apagar todo» (rutinas y widget) apaga todas las luces a la vez: si una falla, las de las demás salas ya no se quedan encendidas. Y el widget avisa si no hay conexión con la casa, en vez de darlo por hecho.
- Escenas con un enchufe dentro: se envía al puente solo lo que entiende (antes iba un dato de más con los blancos).
- Si el puente está ocupado (admite unas diez órdenes por segundo), se le vuelve a pedir en vez de fallar.
- Rutinas: «entre las 8:00 y las 8:00» es todo el día, no nunca. Una rutina con algo que no se puede leer se queda desactivada, en vez de ejecutarse sin su condición. Restaurar una copia sin rutinas no borra las que hay.
- Música: un momento sin red no borra lo que suena ni los altavoces.
- Si los servicios de Google no contestan, Cehome deja de esperarlos a los 20 segundos.
- Pruebas automáticas: de 47 a 132, con una casa de prueba (puente Hue por HTTPS, Google Home, Spotify y Surround Hub), y dos más en Android para el emparejado.

## 3.5.0 — 2026-12-22
- Rutinas: Guardar, Probar, Duplicar y Eliminar están en una barra abajo, como la de los eventos de Celander. Guardar está siempre a la vista y se ilumina cuando hay cambios.
- Tableta: en Inicio, las tarjetas empiezan a la misma altura que los paneles de los lados. Sin rutinas, la pestaña dice cómo crear la primera.
- Diseño Brutalista: la sombra de los botones de arriba es cuadrada, como el botón, y no redonda. En los demás diseños esa sombra ya no se corta en círculo.
- Música: al tocar un Nest que lleva un rato parado no pasaba nada. Spotify no deja que otra app empiece a sonar en él; ahora Cehome lo dice y abre Spotify para elegirlo ahí.

## 3.4.0 — 2026-12-22
- Ajustes: las tarjetas dejan ver el fondo, como en el resto de la app, y los botones para elegir tienen un borde que se nota. Las páginas largas siguen hasta el borde de abajo en vez de cortarse en seco.
- Ajustes, igual en todas las apps: los mismos iconos en «Copia de seguridad» y «Diagnóstico», y los botones «Crear copia» y «Restaurar copia».
- Los rótulos de sección empiezan a la misma distancia del borde en todas las pestañas.
- «Dispositivos» dice qué hacer cuando aún no hay nada conectado, en vez de quedarse en blanco.
- «Orden de las salas» y «Enchufes»: la explicación va en su tarjeta y no suelta sobre el fondo.

## 3.3.3 — 2026-12-22
- Puente Hue: emparejar otra vez el mismo puente ya no borra la huella de su certificado (sin ella, un aparato que se hiciera pasar por el puente podía recibir la clave de las luces). Si ya había pasado, se repara sola la primera vez que Cehome habla con el puente en casa.
- Rutinas: otra aplicación del móvil ya no puede ejecutarlas.
- Ajustes rápidos: con el móvil bloqueado, un enchufe pide el desbloqueo. Las luces siguen como estaban.
- La copia que hace Android ya no lleva la clave del puente Hue ni la sesión de Spotify, y solo se sube si va cifrada con el bloqueo del móvil. En un móvil nuevo hay que emparejar el puente otra vez.
- Diagnóstico: avisa de que el registro dice cuándo llegas y sales de casa y los nombres de tus aparatos.
- Actualizaciones: antes de abrir el instalador se comprueba que el archivo es una versión más nueva de esta misma app, con su firma. Si no, se borra.
- Copias de seguridad: un archivo dañado o manipulado ya no puede dejar la app sin arrancar.

## 3.3.2 — 2026-12-22
- Rutinas: «Salir de casa» ya no se ejecuta estando en casa cuando la ubicación da un salto. Al salir del círculo, Cehome espera 90 s y, si el puente Hue sigue respondiendo o una lectura nueva de la ubicación dice que sigues en casa, no cuenta como salida (y tampoco se ejecuta después «Llegar a casa»). Mientras tanto vuelve a mirar cada 10 minutos, para que la salida de verdad no se pierda.
- Rutinas: si el móvil estaba apagado o sin ubicación cuando saliste de casa, Cehome se da cuenta después y «Salir» y «Llegar a casa» funcionan. Si se apaga la ubicación, la vigilancia de casa se recupera sola.
- Rutinas: «Solo si: en casa / fuera» ya no toma cualquier wifi por la de casa.
- Rutinas: las esperas largas y «apagar después de» se cumplen a su hora aunque el móvil esté en reposo, y siguen tras un reinicio. Si no se pueden terminar, llega un aviso.
- Rutinas: una rutina con muchas esperas cortas ya no se corta ni vuelve a empezar; si Android la para, sigue por donde iba. El aviso «no se ha podido terminar» sigue desde el paso que falló, no desde el principio.
- Rutinas: una rutina que no pudo empezar a su hora (sin conexión) ya no se ejecuta horas después: pasada media hora se deja, se apunta en Actividad y, si era de horario, avisa. «Salir de casa» solo se ejecuta si sigues fuera.
- Rutinas: el día del cambio de hora se ejecutan a su hora (antes, una hora antes o después).
- Rutinas: «cuando una luz se enciende o se apaga» cuenta solo lo que cambia con Cehome abierta; abrirla ya no ejecuta rutinas por cambios de hace horas.
- Rutinas: una espera de 1 min 30 s ya no se muestra como «1 min».
- Rutinas: las que lanzas a mano (también desde el widget) siguen aunque salgas de Cehome.
- Rutinas: volver a Cehome desde las apps recientes ya no repite una rutina reintentada desde un aviso.
- Surround Hub X: los pasos del Hub en una rutina funcionan con Cehome cerrada (antes fallaban si la habías abierto antes).
- Spotify: la sesión ya no se pierde si cambias de pestaña justo cuando se renueva. En las rutinas, si Spotify no está conectado o no encuentra el altavoz, el paso falla y avisa, en vez de darlo por hecho o sonar en otro sitio.
- Por dentro: CeKit al día (barra de acciones común; Cehome no la usa).
- Rutinas: al reintentar desde el aviso «no se pudo terminar», la rutina ya no se ejecuta dos veces.

## 3.3.1 — 2026-12-20
- Ajustes: «Copia de seguridad» pasa al final, justo antes de «Diagnóstico».
- Ajustes: la sombra de la primera tarjeta ya no sale cortada por arriba.
- El Hub, los dispositivos y las rutinas se abren con fluidez y sin el tinte azul del principio: las tarjetas mostraban, desenfocada, la pantalla de debajo.
- Los ajustes avanzados del Hub son como los Ajustes de la app: misma cabecera fija, mismas animaciones y, en la tableta, se pueden mover a los lados.
- Rutinas: toda la fila de un interruptor responde al toque.
- Rutinas: los cambios ya no se guardan solos. Aparece un botón «Guardar» y, si sales sin pulsarlo, Cehome pregunta si los descartas. «Probar ahora» vuelve al guardar.
- Los avisos de abajo ocupan solo lo que su texto y, si no tienen «Deshacer», dejan tocar lo de debajo.

## 3.3.0 — 2026-12-20
- Animaciones en todo lo que aparecía de golpe: abrir y cerrar un aparato o una rutina, el Hub y sus ajustes avanzados, el panel de la tableta, buscar, filtros, listas, diálogos, colores de las tarjetas y la selección.
- Las filas de salas y de escenas se difuminan por donde siguen, en vez de salir cortadas.
- Color: en la pantalla de una luz o sala ya no se cambia sin querer al deslizar; un botón «Color y temperatura» muestra el color actual y abre el selector. Las escenas suben encima del brillo.
- Los porcentajes se redondean como en Hue (60 % y no 59 %).
- La barra de abajo tiene pestañas algo más anchas.
- Las pantallas de cada aparato tienen el título centrado como las demás; los filtros se difuminan por donde siguen.
- Diseño: botones redondos más pequeños y en el mismo sitio en todas las pantallas, Ajustes sin barra y con todas las filas iguales.
- Surround Hub X: se quita el botón de silencio (basta bajar el volumen a 0) y el lápiz queda como icono suelto.

## 3.2.3 — 2026-12-20
- Ajustes > Orden de las salas: arrastra cada sala para ponerla donde quieras (vale para Inicio, Dispositivos y widgets).

## 3.2.2 — 2026-12-19
- Rutinas: una rutina con «Esperar» lanzada a mano desde Inicio ya no se corta si cambias de pantalla durante la espera.

## 3.2.1 — 2026-12-19
- Surround Hub X: su pantalla es como la de los demás aparatos, con la estrella de favorito arriba a la derecha y el interruptor de encendido debajo (antes el botón de encender ocupaba el sitio de la estrella).
- Inicio: sin favoritos elegidos las salas ya no salen dos veces; en tableta las tarjetas se encajan sin huecos y una sala sin luces ni escenas no ocupa sitio.
- En español, «Aparatos» pasa a llamarse «Dispositivos».

## 3.2.0 — 2026-12-19
- Aspecto nuevo. Inicio es ahora una centralita (móvil y tableta), Aparatos agrupa las salas y los tipos, y en tableta un aparato se abre en un panel fijo sin flecha de volver.
- Música: reproductor de cristal esmerilado teñido con dos colores de la carátula (tarjeta, controles, volumen, fondo de la pestaña y sombra de cada lista), línea de reproducción en onda con una bolita blanca que se arrastra, «Reproducir en», «Lo último», tus álbumes y, en tableta, la cola.
- «Lo último» pide un permiso nuevo de Spotify: cierra la sesión de Spotify (Ajustes > Conexiones) y vuelve a iniciarla para verlo. Hasta entonces todo lo demás funciona como antes.
- Rutinas: filtros (Todas / Al llegar y salir / Horario), tarjeta «Siguiente» con la hora de la próxima rutina de horario, etiquetas de lo que hace cada una y su última ejecución, y en tableta la rutina en tres bloques (Cuándo / Solo si / Entonces) con «Ejecutar ahora» y «Editar».
- Rutinas: lista de Actividad con las ejecuciones de hoy (y de ayer en tableta), incluidas las veces que una rutina no se ejecutó y por qué (no se cumplía una condición, estaba en descanso o desactivada).
- El aviso de actualización pone el nombre de la propia app en vez de «Cenotes».

## 3.1.0 — 2026-12-19
- La barra inferior (Inicio, Aparatos, Música, Rutinas) se puede arrastrar de punta a punta: la cápsula te sigue, el icono se ilumina según pasas y cambia de pestaña al cruzar cada una, con el mismo háptico que Cenotes y Celander. Tocar sigue igual.
- Salas: la fila de escenas se queda con los arrastres que empiezan sobre ella; al llegar a la última escena ya no salta a la sala siguiente (para cambiar de sala se desliza fuera de la fila). Si caben todas, deja pasar el gesto.
- Ajustes: la lista principal sigue el mismo orden en todas las apps (Apariencia, Copia de seguridad, lo propio de la app, Actualizaciones y, al final, Diagnóstico). Solo cambia el orden, no los textos.

## 3.0.0 — 2026-12-18
- Surround Hub X con interruptor (Ajustes > Conexiones), apagado por defecto: apagado, Cehome no lo busca, no se conecta y no enseña nada de él (ni en Inicio, ni en Aparatos, ni como paso nuevo de una rutina; un paso de Hub que ya exista se queda, y si el Hub está apagado falla sin esperar). Un móvil que ya conocía el Hub lo conserva encendido. Encendido es lo de siempre (buscar, límite, olvidar). El estado viaja en la copia de seguridad.
- Copia de seguridad (Ajustes > Copia de seguridad), con la pantalla común de CeKit como Cenotes y Celander: guarda en un .zip, a elegir, el Surround Hub (IP, nombre, nombres de entradas y límite de volumen; las curvas del ecualizador viven en el propio Hub), las rutinas con el lugar de casa (no su historial) y los ajustes con los favoritos y los enchufes tratados como luces. No lleva nada de conexiones (puente Hue, Google Home, Spotify): en otro móvil se vuelven a conectar. Al restaurar rutinas se rehacen las alarmas y la vigilancia de casa.
- Google Home: un «no permitido» al arrancar (el SDK aún despertaba) ya no esconde los altavoces y los favoritos: se esperan unos segundos a que diga que sí antes de creerlo.
- Casa: «marcar casa» sale de Rutinas (se podía pulsar por error) y pasa a Ajustes > Casa. Se muestra la dirección actual; para cambiarla se escribe una dirección (se busca y se pide confirmar) o se usa la ubicación estando en casa, también con confirmación. Si una rutina necesita casa y no está marcada, Rutinas lo dice y apunta a Ajustes.
- Rutinas: la vigilancia de casa ya no se vuelve a registrar cada vez que se toca una rutina (eso repetía el aviso de «llegada» y llenaba el registro).

## 1.2.0 — 2026-12-18
- Luces de color: en la pantalla de la luz, «Color» va primero y es lo que se abre; «Temperatura» queda como segunda opción.
- Tableta: los Ajustes se pueden llevar a la izquierda, al centro o a la derecha con las flechas de los lados (deslizando en el espacio libre), igual en todas las apps Ce; se quedan donde los dejes. Viene de CeKit (`Dockable`).
- Tableta: un aparato se abre en una ventana de cristal transparente con bordes redondeados. En Ajustes > Apariencia, «Ventana del aparato» elige entre «Lateral» (a un lado, del tamaño de lo que contiene, entrando deslizada; el lado se elige en «Lado de la ventana») y «Flotante» (junto a la tarjeta que la abre, creciendo desde ella; un toque fuera la cierra).
- El menú (☰) ya no se abre deslizando desde el borde: solo con su botón, igual en todas las apps Ce. Deslizar sí lo cierra.
- Tableta: en Aparatos, «Todos» pone las salas una al lado de otra, en columnas, cada una con sus aparatos; Ajustes, Rutinas y las pantallas de cada aparato se quedan en el centro en vez de estirarse (con `Centered` de CeKit, como Cemail y Cenotes).

## 1.1.0 — 2026-12-18
- Rutinas nuevas, como las de Google Home y SmartThings: tocar una abre su pantalla con «Cuándo», «Solo si» y «Entonces», además de activada, avisarme, historial, Probar, Duplicar y Borrar. Los cambios se guardan al momento.
- Cuándo: solo a mano, a una hora (días de la semana o un día), al amanecer o al atardecer (con minutos antes o después), al llegar o al salir de casa, o cuando una luz o un enchufe se enciende o se apaga (con Cehome en marcha). También «no repetir durante». Las horas van con alarmas exactas y funcionan con la app cerrada.
- Solo si: entre dos horas (también del atardecer al amanecer), de día o de noche, días de la semana, entre dos fechas, en casa o fuera, o el estado de una luz, una sala o un enchufe. Se elige si tienen que cumplirse todas o basta con una.
- Pasos, en el orden que se arrastren: luces y salas (varias a la vez, con brillo y color o «como estaban», encendido suave y «apagar después de»), una escena, apagar todas las luces, un enchufe, esperar, Spotify (lista, pausa, volumen), un altavoz o proyector, el Surround Hub X (encender, entrada, modo, volumen), un aviso u otra rutina. Si un paso falla, la rutina se para.
- Los enchufes ya pueden ir en las rutinas, pero solo como paso propio: una sala, una escena o «Apagar todas las luces» siguen sin tocarlos nunca.
- Las rutinas de antes («Llegar a casa», «Salir de casa» y las manuales) pasan solas al formato nuevo; las vacías desaparecen.

## 1.0.5 — 2026-12-18
- Altavoces y proyectores ya no desaparecen y vuelven: con Cehome abierta, la conexión con el puente Hue se cerraba y se volvía a leer toda la casa cada 3 segundos (lo que se veía en el diagnóstico como «Event stream closed: canceled»). Y si Google Home tarda en dar permiso al arrancar, se quedan los altavoces vistos la última vez.
- Escenas: al elegir una, la app la marca a ella y desmarca la anterior (antes la anterior se quedaba marcada aunque las luces sí cambiaban).
- Rutinas con las mismas tarjetas que los aparatos: una manual se ejecuta con su botón ▶; una automática (al llegar, al salir) se activa o desactiva con su botón de encendido; tocar el resto abre sus pasos.

## 1.0.4 — 2026-12-18
- Tarjetas más pequeñas, con un botón de encendido a la derecha en todas partes (Inicio, Aparatos): el botón enciende o apaga y el resto de la tarjeta abre los controles. Ya no hay que mantener pulsado; los favoritos se eligen con la estrella de la pantalla del aparato.
- En una sala, «Encender luces» y «Apagar luces» (solo luces, nunca enchufes), y detrás «Brillo» y las escenas.
- Pantalla de cada aparato: interruptor en vez de la tarjeta grande y deslizadores en vez de barras que se rellenan.
- Encender o apagar un enchufe desde su botón pide confirmación.
- Ajustes > Enchufes: lista los enchufes de la casa y permite tratar uno como una luz (solo si alimenta una lámpara), con confirmación a pantalla completa.
- Inicio: «Luces» y el Hub son filas finas; las rutinas, pastillas.

## 1.0.3 — 2026-12-17
- Enchufes a salvo: ninguna orden de sala, rutina, escena, «Apagar todo», widget o atajo toca un enchufe; va luz por luz.
- Diagnóstico: los nombres de las partes de cada aparato (pantalla, altavoz) se leen también en la versión publicada.

## 1.0.2 — 2026-12-17
- Favoritos fijos: si un aparato elegido faltaba un momento, Inicio enseñaba todas las habitaciones en su lugar. Ya solo salen las habitaciones si no hay ningún favorito elegido (también en el widget).
- Los altavoces y pantallas se recuerdan entre arranques, y si Google Home se deja uno en una respuesta no desaparece: hace falta que falte 12 lecturas seguidas (1 minuto).
- El Surround Hub X en Aparatos y Favoritos dice en casa lo que dice el propio Hub (encendido y volumen), no Google Home, que siempre lo da por encendido; encender y apagar desde ahí va también directo al Hub.
- Diagnóstico: apunta cada cambio de lo que contestan Google Home y el Hub, las órdenes a altavoces y pantallas, de dónde salen las luces y qué favoritos se ven.

## 1.0.1 — 2026-12-17
- Volumen de altavoces, pantallas y proyectores por Google Home: se leía y mandaba de 0 a 254 cuando Google usa de 0 a 100, así que el número era falso y casi ningún cambio valía. Arreglado.
- Un proyector o TV apagado ya no sale a veces como encendido (Google da dos estados, el de la pantalla y el del altavoz, que siempre dice «encendido»): pone «Apagado o sin conexión» y no cuenta en el aviso.
- «Hay que echarle un vistazo» dice qué aparatos son; si es uno lo abre, si son varios salen juntos arriba en Aparatos.
- Altavoces y pantallas se actualizan solos cada 5 s con Cehome abierta, y no desaparecen si Google Home falla un momento.

## 1.0.0 — 2026-12-17
- Surround Hub X, Altavoces: intercambiar dos altavoces de sitio («Intercambiar» y tocar el otro en el dibujo). La distancia, el nivel y la curva se quedan en el sitio. Tarda unos 5 s y se completa aunque se salga de la app; si se corta la wifi, se reintenta hasta 40 s.

## 0.6.0 — 2026-12-17
- Surround Hub X: pantalla propia con volumen, silencio, entrada, modo de sonido (Dolby Music, Dolby Movie, DTS…), encendido y la señal que recibe. Se busca en Ajustes > Conexiones y se abre desde Inicio o desde su tarjeta en Aparatos. Solo en casa. Las entradas pueden llevar tu nombre y hay un volumen máximo (30 al principio). Al final de la pantalla, «Ajustes avanzados»: retardo del sonido y nivel de la entrada, un dibujo de la sala con los seis altavoces (distancia, nivel, graves del subgrave y tono de prueba de 4 segundos), volumen máximo del Hub y su barra sobre la imagen.
- Surround Hub X, ajustes avanzados ordenados en cinco apartados: la entrada, Altavoces (ahora dice cuáles están emparejados), Graves (nuevo: desde qué frecuencia suena cada grupo y hasta cuál el subgrave), Ecualizador (nuevo: una curva para cada altavoz) y El Hub (nuevo: mando y versiones).
- Música: la portada del reproductor sigue la forma, el borde y la sombra de cada diseño (en Brutalista y Retro 98 salía con las esquinas cortadas). Las listas miden todas lo mismo, la primera ya no se corta por la izquierda y un botón cambia entre portadas y lista (se recuerda).
- Los títulos de sección se leen sobre el fondo de Retro 98.
- Icono nuevo: símbolo centrado y punto coral arriba a la derecha, igual en todas las apps Ce.

## 0.5.0 — 2026-12-15
- Inicio: reproductor pequeño con pausa, aviso «Hay que echarle un vistazo» si hay aparatos sin conexión y tirar hacia abajo para actualizar (probado en el OPPO).
- Spotify en un altavoz Google Cast (Nest): las órdenes (pausa, reproducir, volumen) funcionaban pero se daban por fallidas porque Spotify contesta con un texto que no es JSON; arreglado y probado en el OPPO con el Nest del dormitorio. Los Nest solo aparecen en la lista de Spotify mientras suenan o acaban de sonar.
- Cabecera como en Cenotes y Cemail (pedido por César, 2026-12-15): menú ☰ arriba a la izquierda (Inicio, Aparatos, Música, Rutinas y Conexiones, con Ajustes en la esquina), título en el centro, sin botón de actualizar y sin «Menú» en la barra de abajo.
- Conectar Spotify está ahora en Ajustes > Conexiones (con «Desconectar»); la pestaña Música, si no hay Spotify, trae un botón que lleva allí.
- Música muestra los altavoces de la casa (Google Home) aunque Spotify no los liste; probado en el OPPO con Spotify real.

## 0.1.0 — 2026-12-15
- Primera versión (0.1.0): salas, luces, enchufes y escenas del puente de Hue en casa; Google Home fuera de casa; altavoces y pantallas; diseño, ajustes, actualizaciones y diagnóstico de CeKit.
- Aspecto al estilo SmartThings (2026-12-13): barra inferior con nombres (Inicio, Aparatos, Música, Rutinas, Menú); Inicio con panel de luces, favoritos (mantener pulsado) y rutinas para ejecutar; Aparatos con una pestaña por sala y secciones plegables en «Todos»; tarjetas a dos columnas con icono según el tipo de lámpara; pantalla propia por aparato con brillo o volumen grande y escenas.
- Color y temperatura de las luces Hue: cuatro blancos (de muy cálido a frío) y ocho colores, por luz o por sala (solo en casa, por el puente).
- Música con Spotify y rutinas al llegar y al salir de casa.
- Rutinas propias de ejecución manual: se crean con «+» (nombre y pasos), se ejecutan desde Inicio o Rutinas y se pueden borrar.
- Color y temperatura como en SmartThings: pestañas «Temperatura» y «Color», plano de color (tono y intensidad) y barra de cálido a frío, además de los círculos rápidos.
- Las casillas de dispositivos son más compactas (icono más pequeño): los nombres como «Dormitorio» o «Escritorio 1» ya no se parten a mitad de palabra en pantallas estrechas.
- Reproductor de música nuevo: la portada desenfocada de fondo y grande al centro, barra de progreso (se puede mover), anterior/pausa/siguiente y volumen.
- Música en un widget propio (portada, canción, anterior, pausa, siguiente y volumen) y en dos azulejos de ajustes rápidos («Música», que pausa y reproduce, y «Siguiente»), que funcionan con la app cerrada.
- Preparada para sensores de Hue (movimiento, temperatura, luz): si algún día hay, las salas muestran su temperatura; sin sensores no se ve nada.
- Widget para la pantalla de inicio (favoritos y rutinas propias con un toque, y «Apagar luces») y azulejos de ajustes rápidos («Apagar luces» y los tres primeros favoritos), que funcionan con la app cerrada.
- Fuera de casa: escenas (las del puente, reproducidas luz por luz por Google Home) y color y temperatura.
- «Al salir de casa» funciona con la app cerrada; las órdenes de Google Home se reintentan y una luz que falle ya no para las demás.
- Los favoritos se mantienen al pasar de casa a fuera.
- «Apagar en» 15 min, 30 min, 1 h o 2 h para una luz o una sala, con apagado suave; lo cuenta el puente, así que funciona con la app cerrada.
- El inicio de sesión de Spotify deja en Diagnóstico el motivo si no se completa.
- Probado en el S26 (2026-12-13): puente emparejado, Mesa de noche por el puente y por Google Home, cambio automático casa/fuera al entrar o salir de la wifi.
- Spotify (2026-12-13): app de desarrollador «Cehome» creada (plan Personal); la vuelta del inicio de sesión cerraba la app (la actividad de AppAuth necesita un tema AppCompat, como en Celander). Probado en el S26: conectar, qué suena, pasar al PC, siguiente, volumen, poner una lista y pausa.
