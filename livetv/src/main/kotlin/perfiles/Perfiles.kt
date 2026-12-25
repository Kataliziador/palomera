package org.jellyfin.livetv.perfiles

import org.jellyfin.livetv.config.array
import org.jellyfin.livetv.config.bool
import org.jellyfin.livetv.config.int
import org.jellyfin.livetv.config.str
import org.jellyfin.livetv.diagnostics.LiveLog
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Qué ve un perfil de la biblioteca de adultos.
 *
 * **Quien la aplica es Jellyfin, no esta pantalla** (`PERFILES_SCHEMA.md` §7):
 * esto solo dice qué ofrecer, y un valor que no conocemos cae a `OCULTO`.
 * Ese defecto no es cosmético — es el que impide que un panel más nuevo, o uno
 * con una errata, abra una biblioteca que nadie pidió abrir.
 */
enum class Adultos {
	OCULTO,
	CON_PIN,
	VISIBLE,
	;

	companion object {
		fun desde(texto: String?): Adultos = when (texto) {
			"oculto", null -> OCULTO
			"conPin" -> CON_PIN
			"visible" -> VISIBLE
			else -> {
				LiveLog.warn("perfiles.adultosDesconocido", "valor" to texto)
				OCULTO
			}
		}
	}
}

/**
 * Un perfil del contrato, tal y como lo sirve el panel.
 *
 * **No lleva ningún dato de Jellyfin** (`PERFILES_SCHEMA.md` §2): ni nombre de
 * usuario, ni contraseña, ni el `userId`. El `nombre` es el visible, el que
 * escribió el abonado, y el `id` es opaco.
 */
data class Perfil(
	val id: String,
	val nombre: String,
	/** Identificador del catálogo de 24 (§13), **no** una URL. */
	val avatar: String? = null,
	/** La imagen ya subida a Jellyfin, si el panel la da. */
	val avatarUrl: String? = null,
	val orden: Int = 0,
	val principal: Boolean = false,
	val infantil: Boolean = false,
	val tienePin: Boolean = false,
	val adultos: Adultos = Adultos.OCULTO,
) {
	/**
	 * El respaldo cuando no hay avatar ni imagen: una o dos letras.
	 *
	 * Se queda con la primera letra de las dos primeras palabras, respetando los
	 * acentos —`Ángel` da `Á`, no `A`—, porque en el único mercado donde se
	 * publica la mitad de los nombres los llevan.
	 */
	val iniciales: String =
		nombre.split(' ')
			.filter { it.isNotBlank() }
			.take(2)
			.map { it.first().uppercaseChar() }
			.joinToString("")
}

/**
 * La respuesta de `GET /v1/perfiles`.
 *
 * `maxPerfiles` nace en **1** a propósito: sin tope declarado no se ofrece
 * crear nada. Todos los valores por defecto de aquí son los restrictivos, que
 * es la regla de `PERFILES_SCHEMA.md` §3 — **un campo ausente nunca abre una
 * puerta**.
 */
data class ListaDePerfiles(
	val version: Int,
	val contrato: String,
	val maxPerfiles: Int = 1,
	val maxTeles: Int? = null,
	val telesEnUso: Int? = null,
	val adultosIncluidos: Boolean = false,
	val perfiles: List<Perfil>,
) {
	companion object {
		const val SUPPORTED_VERSION = 1
	}

	/** Si la pantalla puede ofrecer «Agregar perfil». */
	val puedeCrear: Boolean get() = perfiles.size < maxPerfiles

	/**
	 * Si se puede enseñar «1 de 2 teles».
	 *
	 * Hacen falta **los dos** números. Medio contador no informa de nada y
	 * ocupa sitio en una pantalla que se lee a tres metros.
	 */
	val enseñaContadorDeTeles: Boolean get() = maxTeles != null && telesEnUso != null
}

/**
 * Lee la respuesta del panel.
 *
 * Mismas dos reglas que el lector del `config.json`, y por el mismo motivo:
 * **un perfil mal formado se descarta solo con su motivo en el registro, y una
 * respuesta sin ningún perfil válido se rechaza entera.** Perder un perfil por
 * una errata del panel sería malo; pintar un «¿Quién está viendo?» sin nadie a
 * quien elegir es peor que decir que el servicio no contestó, porque de lo
 * primero no se sale con el mando.
 */
object PerfilesParser {

	class RespuestaInvalida(message: String) : Exception(message)

	private val lector = Json { ignoreUnknownKeys = true; isLenient = false }

	fun parse(json: String): ListaDePerfiles {
		val raiz = runCatching { lector.parseToJsonElement(json).jsonObject }
			.getOrElse { throw RespuestaInvalida("no es un objeto JSON válido: ${it.message}") }

		val version = raiz.int("version") ?: throw RespuestaInvalida("falta «version»")
		val contrato = raiz.str("contrato") ?: throw RespuestaInvalida("falta «contrato»")

		// Una versión más nueva se usa igual, ignorando lo que no entendamos.
		// La APK llega a todos a la vez y los sites se actualizan uno a uno, así
		// que esta rama es la normal, no la rara (CLAUDE.md §6).
		if (version > ListaDePerfiles.SUPPORTED_VERSION) {
			LiveLog.warn(
				"perfiles.versionMasNueva",
				"delPanel" to version,
				"laQueEntiendo" to ListaDePerfiles.SUPPORTED_VERSION,
			)
		}

		val perfiles = parsePerfiles(raiz.array("perfiles"))
		if (perfiles.isEmpty()) throw RespuestaInvalida("ningún perfil válido")

		val lista = ListaDePerfiles(
			version = version,
			contrato = contrato,
			maxPerfiles = raiz.int("maxPerfiles") ?: 1,
			maxTeles = raiz.int("maxTeles"),
			telesEnUso = raiz.int("telesEnUso"),
			adultosIncluidos = raiz.bool("adultosIncluidos") ?: false,
			perfiles = perfiles,
		)

		LiveLog.info(
			"perfiles.cargados",
			"version" to version,
			"contrato" to contrato,
			"cuantos" to perfiles.size,
			"maxPerfiles" to lista.maxPerfiles,
			"adultos" to lista.adultosIncluidos,
		)
		return lista
	}

	private fun parsePerfiles(array: JsonArray?): List<Perfil> {
		if (array == null) return emptyList()
		val vistos = mutableSetOf<String>()

		return array.mapIndexedNotNull { i, elemento ->
			val o = elemento as? JsonObject ?: return@mapIndexedNotNull descartar(i, "no es un objeto")
			val id = o.str("id") ?: return@mapIndexedNotNull descartar(i, "sin «id»")
			val nombre = o.str("nombre") ?: return@mapIndexedNotNull descartar(i, "sin «nombre»", id)
			if (!vistos.add(id)) return@mapIndexedNotNull descartar(i, "«id» repetido", id)

			// Una URL que no es http se tira sola y el perfil se queda con sus
			// iniciales. Misma regla que para el logo de un canal: perder la
			// foto es un detalle, perder el perfil deja a alguien fuera.
			val avatarUrl = o.str("avatarUrl")?.takeIf { url ->
				val vale = url.startsWith("http://") || url.startsWith("https://")
				if (!vale) LiveLog.warn("perfiles.avatarUrlNoHttp", "perfil" to id)
				vale
			}

			Perfil(
				id = id,
				nombre = nombre,
				avatar = o.str("avatar"),
				avatarUrl = avatarUrl,
				orden = o.int("orden") ?: 0,
				principal = o.bool("principal") ?: false,
				infantil = o.bool("infantil") ?: false,
				tienePin = o.bool("tienePin") ?: false,
				adultos = Adultos.desde(o.str("adultos")),
			)
			// El orden: manda «orden» y el nombre desempata. Con ninguno
			// declarado todos valen 0 y la lista queda alfabética, que es lo
			// que pide el contrato cuando el campo falta.
		}.sortedWith(compareBy({ it.orden }, { it.nombre }))
	}

	private fun descartar(indice: Int, motivo: String, id: String? = null): Perfil? {
		LiveLog.warn("perfiles.perfilDescartado", "indice" to indice, "id" to id, "motivo" to motivo)
		return null
	}
}
