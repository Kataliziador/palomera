package org.jellyfin.livetv.epg

import java.util.concurrent.TimeUnit

/**
 * Qué se está emitiendo y qué viene después.
 *
 * El modelo es deliberadamente pobre: título, inicio y fin. Es lo único que la
 * barra necesita, y atarse a más haría que cualquier fuente —XMLTV hoy, la API
 * de Flussonic o lo que venga— tuviera que encajar en un molde inventado antes
 * de conocerla.
 */
data class Programa(
	val titulo: String,
	val inicioMs: Long,
	val finMs: Long,
) {
	val duracionMs: Long get() = (finMs - inicioMs).coerceAtLeast(1)

	fun progreso(ahoraMs: Long): Float =
		((ahoraMs - inicioMs).toFloat() / duracionMs).coerceIn(0f, 1f)

	/**
	 * Redondeado **hacia arriba**: decir «quedan 0 min» de algo que se sigue
	 * viendo es información falsa, y en el último minuto es justo cuando
	 * alguien mira para decidir si se queda.
	 */
	fun restanteMin(ahoraMs: Long): Int {
		val restante = (finMs - ahoraMs).coerceAtLeast(0)
		if (restante == 0L) return 0
		return TimeUnit.MILLISECONDS.toMinutes(restante + 59_999).toInt()
	}
}

data class FranjaEpg(val ahora: Programa?, val luego: Programa?)

/**
 * La programación que esta caja tiene en memoria, por canal.
 *
 * ## Por qué es inmutable y se reemplaza entera
 *
 * Una guía a medias es peor que ninguna: la barra enseñaría el programa de
 * antes de ayer con la convicción de siempre. Al refrescar se construye una
 * [Guia] nueva y se sustituye la anterior de golpe, así que nunca hay un
 * instante en el que una mitad sea de hoy y la otra de la semana pasada.
 *
 * ## Qué no es
 *
 * No es el XMLTV entero. Es la ventana que [XmltvParser] decidió conservar:
 * unas horas hacia delante y un margen hacia atrás, acotada por canal. El
 * fichero completo sigue en la caché, y volver a leerlo es lo que mueve la
 * ventana cuando pasa el tiempo.
 */
class Guia(
	private val porCanal: Map<String, List<Programa>>,
	/** Cuándo se leyó el fichero del que salió. Para saber si hay que releerlo. */
	val interpretadaMs: Long,
) {

	val canales: Int get() = porCanal.size

	val programas: Int get() = porCanal.values.sumOf { it.size }

	/**
	 * Qué dan ahora y qué dan después en un canal, o `null` si de ese canal no
	 * se sabe nada.
	 *
	 * **`null` y «no hay nada ahora» son cosas distintas**, y la barra las
	 * trata distinto: de lo primero no se dice nada, de lo segundo se puede
	 * decir que el hueco existe. Por eso [FranjaEpg] admite `ahora` nulo con
	 * `luego` lleno — un canal que empieza a emitir dentro de media hora.
	 */
	fun franja(canalId: String, ahoraMs: Long): FranjaEpg? {
		val lista = porCanal[canalId] ?: return null

		// La lista viene ordenada por hora de inicio, así que basta recorrerla:
		// con 64 entradas como mucho, buscar en binario sería más código para
		// un ahorro que nadie puede medir.
		val ahora = lista.firstOrNull { ahoraMs >= it.inicioMs && ahoraMs < it.finMs }
		// Lo siguiente empieza cuando acaba lo de ahora; si no hay nada ahora
		// —un hueco en la parrilla—, lo siguiente es lo primero que empiece.
		val desde = ahora?.finMs ?: ahoraMs
		val luego = lista.firstOrNull { it.inicioMs >= desde }

		if (ahora == null && luego == null) return null
		return FranjaEpg(ahora = ahora, luego = luego)
	}

	/**
	 * Todo lo que le queda al canal a partir de ahora, sin el que se está
	 * dando.
	 *
	 * **Por qué no basta [franja].** La barra del canal enseña dos programas y
	 * le sobra; el panel de la pantalla G1 enseña nueve o diez seguidos. Y
	 * pedirlos llamando a `franja()` en bucle no funciona: `franja()` contesta
	 * siempre desde el presente, así que devolvería el mismo par una y otra vez.
	 *
	 * **El de ahora queda fuera a propósito.** En G1 se pinta aparte, grande y
	 * con su barra de avance; repetirlo como primer renglón de la lista de
	 * abajo diría dos veces lo mismo en una pantalla donde el sitio escasea.
	 *
	 * Si no hay nada dándose —un hueco en la parrilla—, empieza por lo primero
	 * que vuelva a empezar, que es justo lo que el abonado querría saber.
	 */
	fun loQueSigue(canalId: String, ahoraMs: Long, cuantos: Int): List<Programa> {
		if (cuantos <= 0) return emptyList()
		val lista = porCanal[canalId] ?: return emptyList()

		// El corte es el fin de lo que se está dando; si no se está dando nada,
		// el presente. Así el que empieza exactamente ahora cuenta como actual
		// —igual que en [franja]— y no sale aquí.
		val actual = lista.firstOrNull { ahoraMs >= it.inicioMs && ahoraMs < it.finMs }
		val desde = actual?.finMs ?: ahoraMs

		return lista.asSequence()
			.filter { it.inicioMs >= desde }
			.take(cuantos)
			.toList()
	}

	/**
	 * Si lo que hay en memoria sigue cubriendo el presente.
	 *
	 * Se pregunta antes de pintar, no por reloj: lo que importa no es cuánto
	 * hace que se leyó el fichero, sino si la ventana que se guardó todavía
	 * contiene la hora actual. Una caja que se queda encendida toda la noche
	 * sale de la ventana aunque la guía del servidor no haya cambiado.
	 */
	fun cubre(ahoraMs: Long): Boolean =
		porCanal.values.any { lista -> lista.any { it.finMs > ahoraMs } }

	companion object {
		val VACIA = Guia(emptyMap(), 0L)
	}
}

/**
 * Si dos instantes caen en días distintos del calendario del abonado.
 *
 * Es lo que decide el renglón «Mañana» del panel de G1, y vive aquí —en el
 * módulo, con pruebas— y no en la pantalla porque la misma regla la necesitan
 * Roku y las smart TV, y porque es donde cabe equivocarse: el atajo de
 * comparar «han pasado más de 24 h» da un resultado distinto, y distinto justo
 * en el caso que importa. A las 23:30, lo que empieza a las 00:30 es mañana y
 * sólo ha pasado una hora.
 *
 * Toma la zona como parámetro, sin leer la del sistema, para que se pueda
 * probar sin depender de cómo esté puesta la máquina que corre la prueba.
 */
fun hayCambioDeDia(
	anteriorMs: Long,
	actualMs: Long,
	zona: java.time.ZoneId,
): Boolean =
	java.time.Instant.ofEpochMilli(anteriorMs).atZone(zona).toLocalDate() !=
		java.time.Instant.ofEpochMilli(actualMs).atZone(zona).toLocalDate()
