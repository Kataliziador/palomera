package org.jellyfin.androidtv.ui.livetv

/**
 * Qué tiene que hacer la pantalla cuando cambia el estado del contrato.
 *
 * Está aquí, fuera de `MainActivity`, porque dentro del `onEach` no había
 * forma de ejercitarla sin levantar una actividad y un servidor — que es
 * exactamente por lo que la regla de «no mandar al inicio a quien nunca
 * estuvo suspendido» se puede romper sin que nadie se entere.
 */
enum class MovimientoPorSuspension {
	/** Descargar lo que suene y poner el aviso encima. */
	AL_AVISO,

	/** El contrato revivió: volver al inicio, que ya contesta. */
	DE_VUELTA,

	/** Ni una cosa ni la otra. */
	QUIETO,
}

/**
 * **El `estuvoSuspendido` no es un detalle.** El flujo del vigilante es un
 * `StateFlow`, así que lo primero que entrega al suscribirse es su valor
 * actual: `false` en cuanto se abre la app. Sin esa memoria, abrir la app en
 * cualquier pantalla la mandaría de cabeza al inicio.
 */
fun movimientoPorSuspension(
	suspendido: Boolean,
	estuvoSuspendido: Boolean,
): MovimientoPorSuspension = when {
	suspendido -> MovimientoPorSuspension.AL_AVISO
	estuvoSuspendido -> MovimientoPorSuspension.DE_VUELTA
	else -> MovimientoPorSuspension.QUIETO
}
