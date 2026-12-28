package org.jellyfin.androidtv.ui.apertura

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.jellyfin.livetv.LiveTuning
import org.jellyfin.livetv.config.ACENTO_NEUTRO
import org.jellyfin.livetv.config.Apertura
import org.jellyfin.livetv.config.EfectoDeApertura
import org.jellyfin.livetv.config.aperturaTerminada
import org.jellyfin.livetv.diagnostics.LiveLog
import java.io.File

/**
 * El estado de la apertura mientras dura, compartido entre la pantalla que la
 * pinta y la actividad que tiene que esperarla.
 *
 * **Es un objeto de proceso y no una dependencia inyectada** porque vive menos
 * que cualquier otra cosa de la app: empieza con el primer fotograma y termina
 * antes de la primera pantalla de verdad. Meterlo en Koin habría pedido tocar
 * el grafo entero para algo que sólo existe dos segundos.
 *
 * **Empieza terminada, y eso es deliberado.** Quien la espera tiene que poder
 * hacerlo aunque la apertura no llegue a mostrarse nunca —con
 * `EXTRA_HIDE_SPLASH`, o si el fragmento muere antes de tiempo—. Lo contrario
 * sería colgar el arranque, que es exactamente lo que esto no puede hacer.
 */
object ProgresoDeApertura {

	private val _terminada = MutableStateFlow(true)
	val terminada = _terminada.asStateFlow()

	private val _plan = MutableStateFlow(Apertura.SOLO_PALOMERA)
	val plan = _plan.asStateFlow()

	/** Si esta caja ya tenía en disco el logo de apertura de algún ISP. */
	private val _marcaGuardada = MutableStateFlow(false)
	val marcaGuardada = _marcaGuardada.asStateFlow()

	private val _logoDelIsp = MutableStateFlow<File?>(null)
	val logoDelIsp = _logoDelIsp.asStateFlow()

	private val _efecto = MutableStateFlow(EfectoDeApertura.NINGUNA)
	val efecto = _efecto.asStateFlow()

	private val _simboloDelIsp = MutableStateFlow<File?>(null)
	val simboloDelIsp = _simboloDelIsp.asStateFlow()

	private val _nombreDelIsp = MutableStateFlow<File?>(null)
	val nombreDelIsp = _nombreDelIsp.asStateFlow()

	private val _acento = MutableStateFlow(ACENTO_NEUTRO)
	val acento = _acento.asStateFlow()

	private var inicioMs = 0L

	/**
	 * Avisa de que **va a haber** apertura, antes de saber cuál.
	 *
	 * Sin esto hay una carrera que se ve en la caja, y se vio: resolver la
	 * marca lleva una ida y vuelta al registro, y mientras tanto una sesión ya
	 * restaurada llegaba a [espera] con el estado todavía en «terminada» y se
	 * la saltaba entera. Medido el 28-dic en la Android TV virtual: la apertura
	 * empezó 102 ms **después** de que el inicio ya estuviera pintado.
	 *
	 * Lo llama la actividad de arranque en el mismo sitio donde enseña la
	 * pantalla, para que no puedan separarse.
	 */
	fun prepara(hayMarcaGuardada: Boolean) {
		_terminada.value = false
		_marcaGuardada.value = hayMarcaGuardada
		// **Se empieza en «resolviendo», no en «solo Palomera»**: enseñar el
		// logo nuestro para cambiarlo medio segundo después por el del ISP
		// sería un parpadeo, y un parpadeo en la primera pantalla parece una
		// app que falla. Quien decide qué se ve mientras tanto es
		// `loQueSePinta`, y necesita saber si ya hay marca en disco — por eso
		// el dato entra aquí y no se descubre después.
		_plan.value = Apertura.RESOLVIENDO
		_logoDelIsp.value = null
		_simboloDelIsp.value = null
		_nombreDelIsp.value = null
		_efecto.value = EfectoDeApertura.NINGUNA
		_acento.value = ACENTO_NEUTRO
		inicioMs = 0L
	}

	/** Arranca la apertura con el plan que toque. */
	@Suppress("LongParameterList")
	fun empieza(
		plan: Apertura,
		logo: File?,
		efecto: EfectoDeApertura,
		simbolo: File? = null,
		nombre: File? = null,
		acento: Int = ACENTO_NEUTRO,
	) {
		_plan.value = plan
		_logoDelIsp.value = logo
		_simboloDelIsp.value = simbolo
		_nombreDelIsp.value = nombre
		_efecto.value = efecto
		_acento.value = acento
		if (plan != Apertura.MARCA_DEL_ISP) {
			// Sin marca del ISP no hay nada que esperar: la apertura de
			// Palomera es la de siempre y dura lo que tarde el arranque.
			_terminada.value = true
			return
		}
		inicioMs = System.currentTimeMillis()
		_terminada.value = false
		LiveLog.info("apertura.empieza", "plan" to plan.name)
	}

	/** Cualquier tecla. */
	fun saltar() = cierra(teclaPulsada = true, suspendido = false, motivo = "tecla")

	/** Llegó un 403: hay algo más urgente que enseñar que la marca. */
	fun cortaPorSuspension() = cierra(teclaPulsada = false, suspendido = true, motivo = "suspension")

	/** Se cumplió el tope. */
	fun cumpleElTope() = cierra(teclaPulsada = false, suspendido = false, motivo = "tope")

	private fun cierra(teclaPulsada: Boolean, suspendido: Boolean, motivo: String) {
		if (_terminada.value) return
		val transcurrido = System.currentTimeMillis() - inicioMs
		if (!aperturaTerminada(transcurrido, teclaPulsada, suspendido)) return
		_terminada.value = true
		LiveLog.info("apertura.termina", "motivo" to motivo, "ms" to transcurrido)
	}

	/**
	 * Espera a que la apertura acabe, **con su propio tope**.
	 *
	 * El `withTimeoutOrNull` no es paranoia: si el fragmento que pinta la
	 * apertura se destruye antes de que salte su temporizador, nadie cerraría
	 * esto y el arranque se quedaría colgado para siempre. Una marca que no se
	 * ve es un defecto; una caja que no arranca es una llamada a soporte.
	 */
	suspend fun espera() {
		if (_terminada.value) return
		// El tope de seguridad cuenta también lo que puede tardar en
		// resolverse la marca: si no, cortaría la apertura justo cuando el
		// registro ha ido despacio, que es cuando más falta hace que no se
		// corte nada a medias.
		val tope = LiveTuning.APERTURA_ESPERA_REGISTRO_MS +
			LiveTuning.APERTURA_MAX_MS +
			LiveTuning.APERTURA_MARGEN_MS
		val llego = withTimeoutOrNull(tope) {
			terminada.first { it }
		}
		if (llego == null) {
			LiveLog.warn("apertura.noCerro", "detalle" to "se siguió sin ella")
			_terminada.value = true
		}
	}
}
