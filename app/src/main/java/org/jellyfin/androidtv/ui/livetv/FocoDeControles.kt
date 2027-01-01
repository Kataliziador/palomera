package org.jellyfin.androidtv.ui.livetv

/**
 * A qué control de la barra salta el foco, saltándose los que no ofrecen nada.
 *
 * **El problema que resuelve, medido el 01-ene en la tele virtual:** en un
 * canal con un solo audio y sin subtítulos, «Audio» y «Subtítulos» se pintan
 * apagados —eso es deliberado, y se queda: que un botón desaparezca en unos
 * canales y aparezca en otros se lee como un fallo— pero **aceptaban el
 * foco**. El abonado los elegía, pulsaba ACEPTAR y no pasaba nada: ni menú, ni
 * aviso, ni un parpadeo. Un botón que se puede elegir y no hace nada es peor
 * que uno que no se puede elegir, porque el primero parece roto y el segundo
 * parece apagado.
 *
 * **Vive aparte y con pruebas por lo mismo que `LiberarTele`:** equivocarse
 * cuesta en los dos sentidos. Saltarse **de más** deja un control sin forma de
 * alcanzarse —«Favorito» es el único modo de marcar desde la imagen—, y
 * saltarse **de menos** deja el agujero que esto viene a tapar. Y la regla no
 * es «salta el siguiente»: es «sigue buscando», porque los dos apagados son
 * contiguos y un solo salto caía en el otro.
 */
object FocoDeControles {
	/**
	 * Índice del primer control disponible a partir de [desde] en la
	 * dirección [paso], o `null` si no queda ninguno por ese lado.
	 *
	 * No da la vuelta: la fila de controles tiene dos extremos con
	 * significado —por la izquierda se sale al canal— y envolverla haría que
	 * salir dependiera de cuántos controles estén apagados.
	 */
	fun siguiente(disponibles: List<Boolean>, desde: Int, paso: Int): Int? {
		var i = desde + paso
		while (i in disponibles.indices) {
			if (disponibles[i]) return i
			i += paso
		}
		return null
	}

	/**
	 * Por dónde se entra a la fila: el primero que se puede usar.
	 *
	 * `null` cuando no hay ninguno, y entonces la fila no se abre. Hoy no
	 * ocurre —«Imagen», «Favorito» y «Volver a sintonizar» están siempre
	 * disponibles— pero entrar a una fila en la que nada puede recibir el foco
	 * dejaría el mando muerto, que es el fallo que más caro sale.
	 */
	fun primero(disponibles: List<Boolean>): Int? =
		disponibles.indexOfFirst { it }.takeIf { it >= 0 }
}
