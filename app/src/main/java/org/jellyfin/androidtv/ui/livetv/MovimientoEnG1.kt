package org.jellyfin.androidtv.ui.livetv

/** Las cuatro zonas de la pantalla G1 por las que puede andar el foco. */
enum class ZonaG1 {
	/** El carril de grupos, arriba del todo. */
	GRUPOS,

	/** Las dos columnas de canales. La columna se deduce del índice. */
	LISTA,

	/** El horario del canal elegido, a la derecha. */
	GUIA,
}

/**
 * Dónde está el foco.
 *
 * `canal` se conserva **en las tres zonas**, no sólo en la lista: es lo que
 * permite que subir a los grupos y volver a bajar aterrice donde estabas, y que
 * el reproductor de la esquina no se apague mientras cambias de grupo.
 */
data class FocoG1(
	val zona: ZonaG1,
	val canal: Int = 0,
	val programa: Int = 0,
)

enum class FlechaG1 { ARRIBA, ABAJO, IZQUIERDA, DERECHA }

/**
 * A dónde va el foco con cada flecha, en la pantalla G1.
 *
 * **`null` quiere decir «esta pantalla no atiende esa tecla»**, no «no pasa
 * nada»: el que llama la deja pasar al sistema, que es quien sabe salir de la
 * sección por la izquierda o llegar a la barra por arriba. Distinguir las dos
 * cosas importa — tragarse una tecla que nadie más va a atender es exactamente
 * el mando muerto del 29-dic.
 *
 * Las reglas salen del diseño G1 tal como lo aprobó Edgar: arriba desde el
 * primer canal sube a los grupos, derecha desde la segunda columna entra a la
 * guía, izquierda vuelve.
 */
object MovimientoEnG1 {

	/**
	 * Cuántos canales lleva la columna izquierda.
	 *
	 * Redondea **hacia la izquierda** —9 y 8 en un grupo de 17— porque se lee
	 * de arriba abajo y de izquierda a derecha: la columna que se mira primero
	 * es la que carga con el impar.
	 */
	fun enLaIzquierda(nCanales: Int): Int = (nCanales + 1) / 2

	fun columnaDe(canal: Int, nCanales: Int): Int =
		if (canal < enLaIzquierda(nCanales)) 0 else 1

	fun filaDe(canal: Int, nCanales: Int): Int =
		if (columnaDe(canal, nCanales) == 0) canal else canal - enLaIzquierda(nCanales)

	/**
	 * Qué canal enseña el reproductor de la esquina.
	 *
	 * Es el enfocado en las tres zonas, y eso es lo que hace que cambiar de
	 * grupo no corte la imagen: el abonado está mirando justo esa esquina
	 * mientras se mueve por el carril.
	 *
	 * **Cuándo cambia no se decide aquí**: la pantalla espera a que el foco se
	 * quede quieto un momento (`LiveTuning.G1_REPOSO_MS`), porque sintonizar en
	 * cada pulsación abriría un decodificador por canal recorrido.
	 */
	fun canalQueSeVe(foco: FocoG1): Int = foco.canal

	fun mover(foco: FocoG1, flecha: FlechaG1, nCanales: Int, nProgramas: Int): FocoG1? =
		when (foco.zona) {
			ZonaG1.GRUPOS -> enGrupos(foco, flecha, nCanales)
			ZonaG1.LISTA -> enLista(foco, flecha, nCanales, nProgramas)
			ZonaG1.GUIA -> enGuia(foco, flecha, nProgramas)
		}

	private fun enGrupos(foco: FocoG1, flecha: FlechaG1, nCanales: Int): FocoG1? = when (flecha) {
		// Bajar vuelve al canal del que se subió. Si el grupo cambió mientras
		// estabas arriba, ese canal puede no existir ya: se baja al primero.
		FlechaG1.ABAJO -> FocoG1(ZonaG1.LISTA, canal = if (foco.canal < nCanales) foco.canal else 0)

		// De lado lo resuelve el propio carril, que es una fila de Compose y
		// sabe moverse sola; arriba sale hacia la barra de la app.
		else -> null
	}

	private fun enLista(foco: FocoG1, flecha: FlechaG1, nCanales: Int, nProgramas: Int): FocoG1? {
		val columna = columnaDe(foco.canal, nCanales)
		val izquierda = enLaIzquierda(nCanales)

		return when (flecha) {
			FlechaG1.ARRIBA ->
				// El primero de cada columna sube a los grupos; el resto sube
				// un canal dentro de su columna.
				if (filaDe(foco.canal, nCanales) == 0) foco.copy(zona = ZonaG1.GRUPOS)
				else foco.copy(canal = foco.canal - 1)

			FlechaG1.ABAJO -> {
				// El último de la columna izquierda **no** salta a la derecha:
				// sería mandar el foco de un salto al otro lado de la pantalla.
				val ultimoDeLaColumna = if (columna == 0) izquierda - 1 else nCanales - 1
				if (foco.canal >= ultimoDeLaColumna) null else foco.copy(canal = foco.canal + 1)
			}

			FlechaG1.DERECHA ->
				if (columna == 0) {
					// A la misma altura, y si la columna derecha es más corta
					// —siempre lo es cuando el grupo es impar—, a su último.
					val pareja = (izquierda + filaDe(foco.canal, nCanales)).coerceAtMost(nCanales - 1)
					// Un grupo de un solo canal no tiene columna derecha.
					if (pareja <= foco.canal) null else foco.copy(canal = pareja)
				} else {
					// Entrar a la guía sólo tiene sentido si hay guía que ver.
					if (nProgramas <= 0) null
					else FocoG1(ZonaG1.GUIA, canal = foco.canal, programa = 0)
				}

			FlechaG1.IZQUIERDA ->
				if (columna == 1) foco.copy(canal = filaDe(foco.canal, nCanales))
				// Desde la primera columna no la atiende esta pantalla: es como
				// se sale de la sección.
				else null
		}
	}

	private fun enGuia(foco: FocoG1, flecha: FlechaG1, nProgramas: Int): FocoG1? = when (flecha) {
		FlechaG1.ABAJO ->
			if (foco.programa >= nProgramas - 1) null else foco.copy(programa = foco.programa + 1)

		FlechaG1.ARRIBA ->
			if (foco.programa <= 0) null else foco.copy(programa = foco.programa - 1)

		// Vuelve al canal del que se entró, no al primero de la lista.
		FlechaG1.IZQUIERDA -> FocoG1(ZonaG1.LISTA, canal = foco.canal)

		FlechaG1.DERECHA -> null
	}
}
