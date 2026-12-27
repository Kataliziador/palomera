package org.jellyfin.livetv.perfiles

/**
 * Las cifras que el abonado lleva marcadas, y cuándo se mandan.
 *
 * ## Por qué al cuarto dígito se envía solo
 *
 * **Lo dice el contrato** (`PERFILES_SCHEMA.md` §6): con longitud fija de cuatro,
 * «el teclado de cada plataforma puede **entrar solo** al cuarto dígito y
 * manejarse con las flechas». Roku y Samsung ya lo hacen así.
 *
 * **Lo pidió Edgar el 22-dic** después de probarlo en la Skyworth: con una tecla
 * de aceptar hay que bajar hasta ella con la cruceta después de marcar las
 * cuatro cifras, que son tres o cuatro pulsaciones más para algo que ya no tiene
 * ninguna decisión dentro — con cuatro dígitos puestos, no hay nada que
 * confirmar.
 *
 * ## Por qué es una función pura y no dos líneas dentro del Composable
 *
 * Porque **el error que puede cometer se paga con los intentos del abonado**, y
 * §6 sólo le da cinco antes de quince minutos de bloqueo. Mientras el panel
 * contesta, el abonado puede seguir pulsando; si la quinta pulsación reenviara,
 * dos de sus cinco intentos se irían en una sola tecleada suya. Eso no se ve
 * mirando la pantalla una vez, así que tiene prueba.
 */
object MarcadoDePin {

	/**
	 * @param texto lo que queda marcado.
	 * @param envia si con esto hay que mandarlo al panel. **Sólo es cierto en la
	 *   transición al cuarto dígito**, nunca estando ya completo.
	 */
	data class Paso(val texto: String, val envia: Boolean)

	/** Marca una cifra. Lo que no sea una cifra no hace nada. */
	fun marca(actual: String, cifra: Char): Paso {
		if (cifra !in '0'..'9') return Paso(actual, envia = false)
		if (actual.length >= LARGO) return Paso(actual, envia = false)

		val nuevo = actual + cifra
		return Paso(nuevo, envia = nuevo.length == LARGO)
	}

	/**
	 * Borra la última cifra. Nunca envía, y con nada marcado no es un error.
	 *
	 * Lo segundo importa para el foco: una tecla apagada deja de ser enfocable en
	 * Compose, así que si «borrar» se apagara al quedarse vacío, el foco saltaría
	 * fuera de la rejilla justo cuando el abonado acaba de borrarlo todo.
	 */
	fun borra(actual: String): Paso = Paso(actual.dropLast(1), envia = false)

	/** Lo fija el contrato: cuatro cifras, sólo números (§6). */
	const val LARGO = 4
}
