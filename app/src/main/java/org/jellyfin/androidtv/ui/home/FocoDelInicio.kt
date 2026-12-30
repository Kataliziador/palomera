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
 * atendía, porque no había nada con el foco.
 *
 * **No era el PIN**, que es lo que parecía. La ventana muerta coincide con lo
 * que tarda el inicio en terminar de cargar sus filas, y el perfil Oficina ve
 * todas las bibliotecas mientras que el infantil ve cuatro:
 *
 * | perfil  | filas | última fila | teclas muertas hasta |
 * |---------|-------|-------------|----------------------|
 * | Peques  |     6 |     +1,6 s  |  +4,7 s              |
 * | Oficina |    53 |    +19,8 s  | +19,5 s              |
 * | Peques  |     6 |     +0,9 s  |  ninguna             |
 * | Oficina |    27 |     +2,2 s  |  +2,5 s              |
 *
 * La causa está en `HomeFragment`, que es **código del upstream** y pide el
 * foco una sola vez, al componerse, cuando el fragmento de filas de Leanback
 * todavía está vacío. El propio upstream deja escrito ahí que el foco de
 * Leanback «doesn't work properly with Compose view interop». Esa petición no
 * encuentra nada a lo que dárselo y **nadie la repite**, así que el inicio se
 * queda sin foco hasta que llega una fila o hasta que una flecha arriba
 * alcanza la barra, que sí es enfocable.
 *
 * @param algoTieneElFoco si **cualquier** cosa de la pantalla lo tiene ya. Se
 *   mira la pantalla entera y no sólo las filas, para no robarle el foco a
 *   quien se haya movido a la barra a propósito.
 * @param transcurridoMs desde que se empezó a pedir.
 */
fun hayQuePedirElFoco(
	algoTieneElFoco: Boolean,
	transcurridoMs: Long,
	topeMs: Long = FOCO_INICIO_TOPE_MS,
): Boolean = !algoTieneElFoco && transcurridoMs < topeMs
