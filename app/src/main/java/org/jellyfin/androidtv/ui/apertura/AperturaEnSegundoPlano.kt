package org.jellyfin.androidtv.ui.apertura

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import org.jellyfin.livetv.diagnostics.LiveLog

/**
 * Dónde corre la resolución de la marca de apertura.
 *
 * **Un ámbito del proceso, y no el de la actividad.** `StartupActivity` se
 * destruye un par de segundos después de navegar al inicio —medido en la caja
 * el 28-dic: navega a las 16:48:54.068 y se destruye a las 16:48:56.015—, así
 * que una descarga atada a su `lifecycleScope` se corta a media bajada. Eso es
 * justo lo que hacía que `files/livetv/` siguiera vacío arranque tras arranque
 * y que la marca del ISP **no saliera nunca**, ni al décimo.
 *
 * Lo que corre aquí no bloquea nada: el arranque lo espera con
 * `marcaSiLlegaATiempo`, que tiene su propio plazo. Si no llega, la apertura se
 * queda en Palomera y esto sigue hasta dejar los PNG en disco para la próxima.
 */
object AperturaEnSegundoPlano {

	private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.IO)

	/**
	 * Lanza el trabajo y devuelve su promesa.
	 *
	 * Nunca lanza: un fallo de red o de disco deja la apertura en Palomera, que
	 * es el comportamiento de siempre, y queda registrado.
	 */
	fun <T> resuelve(trabajo: suspend () -> T?): Deferred<T?> = ambito.async {
		runCatching { trabajo() }
			.onFailure { LiveLog.warn("apertura.noSeResolvio", "detalle" to (it.message ?: it::class.simpleName)) }
			.getOrNull()
	}
}
