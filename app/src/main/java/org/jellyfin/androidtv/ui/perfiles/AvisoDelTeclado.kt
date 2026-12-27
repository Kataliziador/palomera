package org.jellyfin.androidtv.ui.perfiles

/** Lo que ocupa el hueco de aviso del teclado del PIN. */
enum class AvisoDelTeclado { NINGUNO, ENTRANDO, ERROR }

/**
 * Qué se lee en ese hueco, que es uno solo y lo piden dos mensajes.
 *
 * **Esperando gana**, y es lo único que esta función decide. El error es del
 * intento **anterior**; dejarlo puesto mientras se comprueba el de ahora le
 * dice «PIN incorrecto» a quien acaba de teclear bien, durante los 756 ms que
 * tarda el cambio —medido el 26-dic en la Skyworth, una corrida—.
 *
 * Vive fuera del componible porque dentro no habría forma de ejercitarla sin
 * levantar Compose, que es como el teclado se quedó mudo hasta hoy.
 */
fun avisoDelTeclado(esperando: Boolean, hayError: Boolean): AvisoDelTeclado = when {
	esperando -> AvisoDelTeclado.ENTRANDO
	hayError -> AvisoDelTeclado.ERROR
	else -> AvisoDelTeclado.NINGUNO
}
