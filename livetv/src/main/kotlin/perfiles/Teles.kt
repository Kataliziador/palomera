package org.jellyfin.livetv.perfiles

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.jellyfin.livetv.config.array
import org.jellyfin.livetv.config.bool
import org.jellyfin.livetv.config.int
import org.jellyfin.livetv.config.str
import org.jellyfin.livetv.diagnostics.LiveLog

/**
 * Una tele del contrato: una caja, no una sesión (§5, §9.bis).
 *
 * `ultimaConexion` llega como el texto del panel y **no se interpreta aquí**.
 * Convertirla a fecha pide el reloj de la caja, y una tele adelantada haría
 * decir «hace dos días» de algo de esta mañana. Quien la enseñe decide qué
 * hacer con ella; lo que no puede es que el módulo invente una fecha.
 */
data class Tele(
	val caja: String,
	val nombre: String? = null,
	val ultimaConexion: String? = null,
	/** Si es la caja desde la que se pregunta. **No se ofrece para quitar.** */
	val esta: Boolean = false,
)

data class ListaDeTeles(
	val maxTeles: Int? = null,
	val teles: List<Tele> = emptyList(),
) {
	/**
	 * Las que se le pueden ofrecer al abonado para liberar.
	 *
	 * **Nunca la suya.** El contrato lo dice sin rodeos y la razón es que es un
	 * pie en el que se dispararía solo: quitar la caja desde la que está
	 * mirando lo deja fuera en el instante en que pulsa, y con el cupo lleno no
	 * podría volver a entrar para deshacerlo.
	 */
	val quitables: List<Tele> get() = teles.filterNot { it.esta }
}

/**
 * El lector de `GET /v1/teles`.
 *
 * Misma regla de descarte que la lista de perfiles: **una entrada mal formada
 * se descarta y la lista sigue**. Tirarla entera porque una caja llegó sin
 * `caja` dejaría al abonado sin la única salida que tiene para su cupo lleno,
 * que es justo el momento en que abre esta pantalla.
 */
object TelesParser {

	private val lector = Json { ignoreUnknownKeys = true; isLenient = false }

	fun parse(json: String): ListaDeTeles {
		val raiz = runCatching { lector.parseToJsonElement(json).jsonObject }
			.getOrElse {
				LiveLog.warn("teles.respuestaInvalida", "porque" to it.message)
				return ListaDeTeles()
			}

		return ListaDeTeles(
			maxTeles = raiz.int("maxTeles"),
			teles = parseTeles(raiz.array("teles")),
		)
	}

	private fun parseTeles(array: JsonArray?): List<Tele> {
		if (array == null) return emptyList()
		val vistas = mutableSetOf<String>()

		return array.mapIndexedNotNull { i, elemento ->
			val o = elemento as? JsonObject ?: return@mapIndexedNotNull descartar(i, "no es un objeto")
			val caja = o.str("caja") ?: return@mapIndexedNotNull descartar(i, "sin «caja»")
			if (!vistas.add(caja)) return@mapIndexedNotNull descartar(i, "«caja» repetida")

			Tele(
				caja = caja,
				nombre = o.str("nombre"),
				ultimaConexion = o.str("ultimaConexion"),
				esta = o.bool("esta") ?: false,
			)
		}
	}

	private fun descartar(indice: Int, porque: String): Tele? {
		LiveLog.warn("teles.descartada", "indice" to indice, "porque" to porque)
		return null
	}
}
