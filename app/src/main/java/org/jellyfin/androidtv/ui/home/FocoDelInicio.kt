package org.jellyfin.androidtv.ui.home

/**
 * Cada cuánto se vuelve a pedir el foco mientras el inicio se llena.
 *
 * No hay callback que avise de cuándo Leanback terminó de insertar filas, así
 * que se pregunta. 150 ms es invisible para quien mira y son ~7 intentos por
 * segundo, nada al lado de la red que está cargando esas filas.
 */
const val FOCO_INICIO_REINTENTO_MS = 150L

/**
 * Hasta cuándo se insiste.
 *
 * **Medido el 29-dic en la Skyworth**, cuatro entradas a un perfil: la peor
 * tardó **19,8 s** en terminar de crear sus 53 filas. 25 s deja margen sobre
 * esa medida sin quedarse pidiendo el foco para siempre en un inicio que no
 * tiene ninguna fila —un abonado sin bibliotecas visibles—, donde no hay nada
 * que pueda recibirlo.
 */
const val FOCO_INICIO_TOPE_MS = 25_000L

/**
 * Si hay que volver a pedir el foco para las filas del inicio.
 *
 * **La falla, medida el 29-dic en la Skyworth con Edgar delante.** Al entrar al
 * perfil Oficina el mando dejaba de responder: `WindowManager` registró
 * **30 teclas seguidas** como «Unhandled key» durante 9 s, y en otra entrada
 * durante 19,5 s. Las flechas llegaban a la ventana de la app y nadie las
 * atendía.
 *
 * **No es que el inicio tarde en llenarse, y eso costó un intento fallido.**
 * La primera versión de esta función paraba en cuanto algo tenía el foco, y no
 * arregló nada: medido el 30-dic en la Skyworth, las 27 filas de Oficina
 * terminaron de cargar a los **+2,2 s** y las teclas siguieron muertas hasta
 * **+11,2 s**, con la app muda en medio. La carga no lo explicaba.
 *
 * **Lo que pasa de verdad**, medido en la tele virtual retrasando las filas 15 s
 * y registrando dentro del propio bucle:
 *
 * ```
 * t=1  findFocus=VerticalGridView  pedir=ok     ← y el bucle terminaba aquí
 * ```
 *
 * La petición **funciona a la primera**, y se la queda el contenedor de filas
 * de Leanback **todavía vacío**. Un contenedor sin hijos tiene el foco y no
 * tiene a dónde mover la selección, así que toda flecha cae al vacío; y cuando
 * las filas llegan, nadie vuelve a mover el foco dentro. Se recupera pulsando
 * arriba porque eso lo saca del contenedor vacío y lo lleva a la barra.
 *
 * Así que «algo tiene el foco» no era la pregunta. La pregunta es **si hay una
 * fila pintada que pueda recibir una flecha**.
 *
 * @param filasPintadas si el contenedor de filas ya tiene algún hijo.
 * @param laFilaTieneElFoco si el contenedor de filas, o algo dentro, lo tiene.
 * @param algoFueraTieneElFoco si lo tiene la barra. Se mira para **no quitarle
 *   el foco a nadie**: si el abonado se movió a la barra a propósito, esto se
 *   para.
 *
 *   **Este dato se lo tiene que dar Compose, y preguntárselo a Android fue el
 *   segundo intento fallido.** Medido el 30-dic en la Skyworth al entrar a un
 *   perfil: `fuera=AndroidComposeView`, o sea que el foco de Android estaba en
 *   el contenedor de toda la pantalla mientras dentro de Compose no lo tenía
 *   nadie y las teclas caían al vacío —16 pulsaciones perdidas en 4,8 s—. El
 *   `findFocus()` de Android devuelve ese mismo contenedor **también** cuando
 *   lo tiene un botón de la barra, porque los botones de Compose no son vistas
 *   de Android: los dos casos son indistinguibles desde fuera, y tomarlos por
 *   «alguien lo tiene» apagaba el bucle entero. Ahora la barra avisa ella
 *   misma con `onFocusChanged`.
 * @param transcurridoMs desde que se empezó a pedir.
 */
fun hayQuePedirElFoco(
	filasPintadas: Boolean,
	laFilaTieneElFoco: Boolean,
	algoFueraTieneElFoco: Boolean,
	transcurridoMs: Long,
	topeMs: Long = FOCO_INICIO_TOPE_MS,
): Boolean = when {
	transcurridoMs >= topeMs -> false
	algoFueraTieneElFoco -> false
	laFilaTieneElFoco && filasPintadas -> false
	else -> true
}
