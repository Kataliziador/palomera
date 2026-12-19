package org.jellyfin.androidtv.auth.model

import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.exception.TimeoutException

/**
 * Cuántos fallos de conexión seguidos aguanta el sondeo del código antes de
 * rendirse.
 *
 * **Tres, o sea unos 15 s** a un sondeo cada 5 s. El número sale de para qué
 * sirve: tiene que cubrir un bache de red de unos segundos —que es lo medido— y
 * no tiene que dejar a una caja sin red enseñando indefinidamente un código que
 * nadie va a poder autorizar.
 *
 * **Antes era cero**, sin que nadie lo escribiera: el bucle hacía `break` al
 * primer fallo.
 */
const val FALLOS_SEGUIDOS_TOLERADOS = 3

/**
 * Si el sondeo del código de activación sigue tras [err].
 *
 * @param fallosSeguidos cuántos van seguidos, contando éste.
 *
 * **La distinción que no había:** el SDK convierte `ConnectException`,
 * `InterruptedIOException` y `UnknownHostException` las tres en
 * [TimeoutException] —leído del bytecode de `jellyfin-api-okhttp-jvm` 1.7.1—,
 * así que «no llegó una petición» llegaba aquí con la misma forma que «este
 * servidor no hace Quick Connect». Lo primero se reintenta; lo segundo no.
 *
 * Cualquier respuesta **con** código HTTP se rinde a la primera: un 404 dice que
 * el secreto se consumió o caducó, y los demás que algo va mal de una forma que
 * un reintento no arregla. Sondear un código muerto es peor que volver al
 * formulario, porque el abonado sigue leyendo unos dígitos que ya no sirven.
 */
fun seguirSondeando(err: ApiClientException, fallosSeguidos: Int): Boolean =
	err is TimeoutException && fallosSeguidos <= FALLOS_SEGUIDOS_TOLERADOS

/**
 * Cómo acabó un sondeo del código.
 *
 * Antes esto era un `Boolean`, y ahí se perdía lo único que distingue un bache
 * de red del final del flujo: los dos valían `false`. Es el mismo arreglo que
 * [SessionOutcome] le hizo a la puerta de la sesión el 28-oct.
 */
sealed interface SondeoDelCodigo {
	/** Sigue pendiente de autorización; el código se mantiene en pantalla. */
	data object Vivo : SondeoDelCodigo

	/** Se acabó: autorizado, sin secreto o sin servidor. */
	data object Terminado : SondeoDelCodigo

	/** No se pudo preguntar. **Puede ser un bache**, lo decide [seguirSondeando]. */
	data class Fallido(val err: ApiClientException) : SondeoDelCodigo
}

/**
 * Recorre una tanda de sondeos y dice si el código sigue en pantalla al final.
 *
 * **Es la regla del bucle, extraída para poder probarla.** Escrita dentro del
 * `while` de `UserLoginViewModel` no había forma de ejercitarla sin levantar
 * Koin y un servidor, que es justo por lo que el defecto vivió hasta el 19-dic:
 * la decisión estaba enterrada en un `break`.
 *
 * Un sondeo bueno **pone la cuenta a cero**, y eso importa: sin reinicio, tres
 * baches sueltos a lo largo de media hora acabarían tirando una pantalla que
 * funciona.
 */
fun elCodigoSigueEnPantalla(sondeos: List<SondeoDelCodigo>): Boolean {
	var fallosSeguidos = 0
	for (r in sondeos) when (r) {
		is SondeoDelCodigo.Vivo -> fallosSeguidos = 0
		is SondeoDelCodigo.Terminado -> return false
		is SondeoDelCodigo.Fallido -> {
			fallosSeguidos++
			if (!seguirSondeando(r.err, fallosSeguidos)) return false
		}
	}
	return true
}
