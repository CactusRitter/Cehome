# Diseño de Cehome: referencia SmartThings (César, 2026-12-13)
Misma estructura que SmartThings, con el estilo Ce (cristal, resortes, acentos de CeKit; nada de colores, radios ni animaciones propios).
- Barra inferior flotante **con etiquetas**: Inicio · Dispositivos · Música · Rutinas · (Menú/Ajustes). La activa lleva píldora detrás.
- Cabecera: nombre del hogar grande a la izquierda; acciones (+, más) a la derecha. Sin tarjeta envolvente.
- **Inicio**: «Favoritos», rejilla de 2 columnas: tarjetas de dispositivo (sala arriba, nombre, estado «Activado/Desactivado», icono grande en un cuadro redondeado a la derecha) y de rutina manual («Rutina» + nombre + icono redondo). Un panel resumen «Luces · N encendidas».
- **Dispositivos**: pestañas de texto arriba (Todos, una por sala; la activa en negrita), deslizables. En «Todos», salas plegables con flecha. En una sala: pastilla resumen arriba y rejilla de 2 columnas.
- Tarjeta: encendida = fondo más opaco y texto pleno, icono con acento; apagada = translúcida y atenuada. Icono propio por tipo (techo, pie, mesa, tira, grupo, enchufe). Tocar el icono enciende/apaga; tocar el resto abre el detalle.
- **Detalle de luz** (pantalla, no hoja): título + «Hogar - Sala»; tarjeta grande «Activado» con botón de encender; tarjeta «Atenuador y color» donde el fondo es el deslizador (%); preajustes en círculos; selector de color.
- **Rutinas**: secciones plegables «De ejecución manual» y «Automáticas» (Llegar a casa / Salir de casa), tarjetas 2 columnas.

## Hecho (2026-12-13) y lo que falta
Hecho: barra con etiquetas, cabecera, Inicio, Aparatos con pestañas, tarjetas, pantalla de detalle, rutinas en tarjetas.
Color y temperatura: hechos con círculos (4 blancos, 8 colores), sin selector libre, por simplicidad (César: «no quiero que las cosas sean muy difíciles»).
Hechos (2026-12-14): temporizador «Apagar en» (con apagado suave; no hay modo de sueño aparte), rutinas propias de ejecución manual y «+» en Rutinas para crearlas.
Hechos después (2026-12-14): widget, azulejos de ajustes rápidos, escenas y color fuera de casa, «al salir» con la app cerrada.
No se hará en Cehome: añadir aparatos nuevos (se hace en la app de Hue o de Google Home).
Cambio respecto a lo anterior: el brillo ya no se cambia deslizando sobre la tarjeta (el gesto lateral cambia de sala); se cambia en la pantalla del aparato.
