package org.jellyfin.livetv.config

/** Qué se pinta en la sección de canales según lo que dijo el servidor. */
enum class PantallaDeAcceso {
	/** La lista, como siempre. */
	CANALES,

	/** Servicio suspendido: hay que pagar, no activar. */
	SUSPENDIDO,

	/** La sesión no vale para los canales: hay que volver a activar la caja. */
	REACTIVAR,
}

/**
 * La tabla de decisiones, en una función para que la prueba mida **esto** y no
 * una copia suya.
 *
 * Estuvo un rato escrita dentro de la prueba, que es el error clásico: se
 * probaba a sí misma y habría pasado en verde aunque la pantalla hiciera algo
 * distinto.
 */
fun pantallaPara(acceso: AccesoAlConfig): PantallaDeAcceso = when (acceso) {
	AccesoAlConfig.SESION_NO_VALE -> PantallaDeAcceso.REACTIVAR
	AccesoAlConfig.SUSPENDIDO -> PantallaDeAcceso.SUSPENDIDO
	// **Un 503 no enseña nada.** Se sigue con lo que había, que es la fila del
	// contrato que impide que un servidor caído apague una televisión.
	AccesoAlConfig.OK, AccesoAlConfig.NO_SE_SUPO -> PantallaDeAcceso.CANALES
}

/**
 * Si esa respuesta cierra también las películas. **Siempre `false`.**
 *
 * Se escribe como función, y no como un comentario, porque es la promesa que no
 * puede romperse por descuido: el servidor de canales no tiene voz sobre el VOD
 * que Katalog sirve (§6). Quien añada un caso nuevo a [AccesoAlConfig] va a ver
 * esta prueba antes que la pantalla.
 */
@Suppress("UNUSED_PARAMETER")
fun cierraElVod(acceso: AccesoAlConfig): Boolean = false
