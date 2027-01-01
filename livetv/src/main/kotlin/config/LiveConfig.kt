package org.jellyfin.livetv.config

import android.os.Build
import org.jellyfin.livetv.diagnostics.LiveLog
import org.jellyfin.livetv.LiveTuning
import org.jellyfin.livetv.source.ChannelExtra
import org.jellyfin.livetv.source.ChannelProfile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

/** Un grupo de la guía: «Nacionales», «Películas», «Deportes». */
data class ChannelGroup(
	val id: String,
	val name: String,
	val order: Int = 0,
)

/**
 * A qué cajas aplica un ajuste. Los campos ausentes no filtran.
 *
 * La comparación es **insensible a mayúsculas** y por igualdad exacta: nada de
 * comodines. Un patrón que casa de más es peor que uno que no casa, porque
 * rompe cajas que nadie estaba mirando.
 */
data class DeviceMatch(
	val manufacturer: String? = null,
	val model: String? = null,
	val device: String? = null,
	val sdkInt: Int? = null,
) {
	/** Cuántos criterios impone. Gana el más específico (CLAUDE.md §6). */
	val specificity: Int =
		listOfNotNull(manufacturer, model, device, sdkInt?.toString()).size

	fun matches(): Boolean {
		if (specificity == 0) return false
		manufacturer?.let { if (!it.equals(Build.MANUFACTURER, true)) return false }
		model?.let { if (!it.equals(Build.MODEL, true)) return false }
		device?.let { if (!it.equals(Build.DEVICE, true)) return false }
		sdkInt?.let { if (it != Build.VERSION.SDK_INT) return false }
		return true
	}
}

/**
 * Ajuste por modelo de caja.
 *
 * **El servidor sugiere, la caja verifica** (CLAUDE.md §6). Nada de esto se
 * obedece a ciegas: `engine` solo puede nombrar un motor que ya viene en el
 * APK, y la cascada sigue pudiendo descartarlo si el hardware no cumple.
 * El servidor **nunca entrega código** (regla 13).
 */
data class DeviceOverride(
	val match: DeviceMatch,
	val engine: String? = null,
	val tunneling: Boolean? = null,
	val tsAllowNonIdrKeyframes: Boolean? = null,
	val tsDetectAccessUnits: Boolean? = null,
	val forceSoftwareVideo: Boolean? = null,
	val targetOffsetMs: Long? = null,
	/** Si el VPU de este modelo desentrelaza. Se valida en pantalla, no por API. */
	val vpuDeinterlaces: Boolean? = null,
	/**
	 * Decoders que este modelo **no debe usar**, por nombre exacto.
	 *
	 * Para un decoder que existe y entrega mal, que no es lo mismo que uno que
	 * falta: `MediaCodecList` lo declara igual y nada en la API lo delata.
	 * Quitado de las capacidades, la cascada sigue su curso —otro de
	 * plataforma, o el respaldo—, así que esto dice **qué no sirve**, nunca qué
	 * usar.
	 */
	val blockedDecoders: Set<String> = emptySet(),
)

/**
 * La configuración completa que sirve el servidor propio.
 *
 * Ni un nombre de canal, ni una URL, ni un logo viven en el APK (regla 12):
 * todo sale de aquí o de `BuildConfig`.
 */
/**
 * Aviso del operador para sus abonados.
 *
 * `until` existe porque el fallo previsible de esto es **el aviso que nadie
 * quitó**: un mantenimiento de hace tres meses sigue en pantalla porque quien
 * lo puso se olvidó. Con fecha, se retira solo.
 */
data class OperatorMessage(
	val text: String,
	val untilEpochMs: Long? = null,
) {
	fun vigente(ahoraMs: Long): Boolean = untilEpochMs == null || ahoraMs < untilEpochMs
}

/**
 * Dónde está la guía de este site y cada cuánto vale la pena volver a por ella.
 *
 * **Puntero, no contenido** (`CLAUDE.md` §6). La lista de canales cambia cuando
 * alguien la cambia; la guía cambia cada día y pesa megas. Metidas en el mismo
 * archivo, cada caja se bajaría la guía entera para comprobar si cambió un
 * canal — y además ningún site podría servir canales mientras su tubería de
 * guía no estuviera lista.
 */
data class EpgPointer(
	val url: String,
	val refreshMinutes: Int,
)

data class LiveConfig(
	val version: Int,
	val generatedAt: String?,
	val groups: List<ChannelGroup>,
	val channels: List<ChannelProfile>,
	val deviceOverrides: List<DeviceOverride>,
	val message: OperatorMessage? = null,
	/** `id` del canal que abre una caja recién instalada. */
	val defaultChannel: String? = null,
	/** La marca del ISP, ya validada. Nunca nula: cae a la neutra. */
	val brand: Brand = Brand.NEUTRA,
	/** Texto libre del ISP para la sección entera. Acotado, sin significado. */
	val extras: List<ChannelExtra> = emptyList(),
	/** Dónde está el XMLTV. `null` en un site que aún no sirve guía. */
	val epg: EpgPointer? = null,
) {
	/**
	 * Los ajustes que aplican a **esta** caja, del menos al más específico.
	 *
	 * Se devuelven en ese orden para que quien los aplique pueda hacerlo en
	 * secuencia y quedarse con el último: así «lo más específico gana» sin que
	 * nadie tenga que razonar sobre precedencias.
	 */
	fun overridesForThisDevice(): List<DeviceOverride> =
		deviceOverrides
			.filter { it.match.matches() }
			.sortedBy { it.match.specificity }

	/**
	 * Funde todos los ajustes que casan con esta caja en uno solo.
	 *
	 * Campo a campo gana el más específico, no el ajuste entero: así se puede
	 * decir «todas las cajas de este fabricante sin tunneled» y además «y este
	 * modelo concreto tampoco con el flag nonIDR», sin tener que repetir en el
	 * segundo todo lo que ya decía el primero.
	 */
	fun settingsForThisDevice(): DeviceOverride? {
		val aplicables = overridesForThisDevice()
		if (aplicables.isEmpty()) return null
		return aplicables.reduce { menos, mas ->
			DeviceOverride(
				match = mas.match,
				engine = mas.engine ?: menos.engine,
				tunneling = mas.tunneling ?: menos.tunneling,
				tsAllowNonIdrKeyframes = mas.tsAllowNonIdrKeyframes ?: menos.tsAllowNonIdrKeyframes,
				tsDetectAccessUnits = mas.tsDetectAccessUnits ?: menos.tsDetectAccessUnits,
				forceSoftwareVideo = mas.forceSoftwareVideo ?: menos.forceSoftwareVideo,
				targetOffsetMs = mas.targetOffsetMs ?: menos.targetOffsetMs,
				vpuDeinterlaces = mas.vpuDeinterlaces ?: menos.vpuDeinterlaces,
				// Se **suman**, no se pisan: dos ajustes que casan con la misma
				// caja hablan de dos defectos distintos, y el más específico no
				// es un desmentido del general. Vetar es siempre restar.
				blockedDecoders = menos.blockedDecoders + mas.blockedDecoders,
			)
		}
	}

	companion object {
		/** Versión de esquema que esta app entiende. */
		const val SUPPORTED_VERSION = 1
	}
}

/**
 * Convierte el `config.json` en un [LiveConfig], o explica por qué no puede.
 *
 * **Tolerante hacia adelante, estricto hacia atrás.** Los campos desconocidos
 * se ignoran —un servidor más nuevo no puede romper una app vieja instalada en
 * casa de un suscriptor— pero un canal sin `id`, `name` o `url` usable se
 * descarta con su motivo en el log, y una configuración sin ningún canal se
 * rechaza entera.
 */
object LiveConfigParser {

	class InvalidConfig(message: String) : Exception(message)

	private val lector = Json { ignoreUnknownKeys = true; isLenient = false }

	fun parse(json: String): LiveConfig {
		val raiz = runCatching { lector.parseToJsonElement(json).jsonObject }
			.getOrElse { throw InvalidConfig("no es un objeto JSON válido: ${it.message}") }

		val version = raiz.int("version") ?: throw InvalidConfig("falta «version»")
		if (version > LiveConfig.SUPPORTED_VERSION) {
			// No se rechaza: el suscriptor no puede quedarse sin televisión
			// porque el servidor vaya por delante de su app.
			LiveLog.warn(
				"config.versionMasNueva",
				"delServidor" to version,
				"queEntiendo" to LiveConfig.SUPPORTED_VERSION,
			)
		}

		val grupos = parseGroups(raiz.array("groups"))
		val canales = parseChannels(raiz.array("channels"), grupos.map { it.id }.toSet())
		if (canales.isEmpty()) throw InvalidConfig("no hay ni un canal utilizable")

		// Un `defaultChannel` que no existe se ignora: puede ser un canal que
		// se dejó de publicar y nadie actualizó el campo, y eso no justifica
		// dejar la sección sin canal por defecto.
		val porDefecto = raiz.str("defaultChannel")?.takeIf { id ->
			(canales.any { it.id == id }).also {
				if (!it) LiveLog.warn("config.canalPorDefectoDesconocido", "id" to id)
			}
		}

		val ajustes = parseOverrides(raiz.array("deviceOverrides"))

		LiveLog.info(
			"config.interpretada",
			"version" to version,
			"canales" to canales.size,
			"grupos" to grupos.size,
			"ajustesPorCaja" to ajustes.size,
		)

		return LiveConfig(
			version = version,
			generatedAt = raiz.str("generatedAt"),
			groups = grupos,
			channels = canales,
			deviceOverrides = ajustes,
			message = parseMessage(raiz["message"] as? JsonObject),
			brand = (raiz["brand"] as? JsonObject).let { b ->
				BrandParser.parse(
					b?.str("displayName"),
					b?.str("accent"),
					b?.str("logoUrl"),
					b?.str("logoAperturaUrl"),
					b?.str("animacion"),
					b?.str("simboloAperturaUrl"),
					b?.str("nombreAperturaUrl"),
				)
			},
			defaultChannel = porDefecto,
			extras = parseExtras(raiz.array("extras"), "raíz"),
			epg = parseEpg(raiz["epg"] as? JsonObject),
		)
	}

	/**
	 * El puntero a la guía, o `null`.
	 *
	 * **Un site sin `epg` es normal, no un error** (`CONFIG_SCHEMA.md` §5): es
	 * el estado esperado mientras su tubería de guía no esté lista, y la barra
	 * se degrada a enseñar el canal sin programación. Por eso un objeto `epg`
	 * mal formado tampoco tira la configuración: se queda sin guía, que es un
	 * estado que ya sabe manejar.
	 */
	private fun parseEpg(objeto: JsonObject?): EpgPointer? {
		if (objeto == null) return null
		val url = objeto.str("url")?.trim()?.takeIf { it.isNotEmpty() }
		if (url == null) {
			LiveLog.warn("config.epgSinUrl", "detalle" to "hay objeto «epg» pero no dice dónde")
			return null
		}
		val minutos = objeto.int("refreshMinutes")
			?.takeIf { it > 0 }
			?: LiveTuning.EPG_REFRESH_DEFAULT_MINUTES
		LiveLog.info("config.epg", "url" to url, "refrescoMin" to minutos)
		return EpgPointer(url = url, refreshMinutes = minutos)
	}

	/**
	 * Los pares etiqueta/valor, recortados a los topes de [LiveTuning].
	 *
	 * **Nada de esto tira nada.** Una entrada sin etiqueta o sin valor se
	 * descarta sola; lo que pase de los topes se recorta. Perder un canal
	 * —o la lista— por un texto largo sería desproporcionado, y la app no
	 * sabe qué significan estos campos como para juzgarlos.
	 */
	private fun parseExtras(array: JsonArray?, deQuien: String): List<ChannelExtra> {
		if (array == null) return emptyList()

		val utiles = array.mapNotNull { elemento ->
			val o = elemento as? JsonObject ?: return@mapNotNull null
			val label = o.str("label")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
			val value = o.str("value")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
			ChannelExtra(
				label = label.take(LiveTuning.EXTRAS_MAX_LABEL_CHARS),
				value = value.take(LiveTuning.EXTRAS_MAX_VALUE_CHARS),
			)
		}

		if (utiles.size < array.size || utiles.size > LiveTuning.EXTRAS_MAX_ENTRIES) {
			LiveLog.warn(
				"config.extrasRecortados",
				"de" to deQuien,
				"recibidos" to array.size,
				"publicados" to minOf(utiles.size, LiveTuning.EXTRAS_MAX_ENTRIES),
			)
		}

		return utiles.take(LiveTuning.EXTRAS_MAX_ENTRIES)
	}

	private fun parseGroups(array: JsonArray?): List<ChannelGroup> {
		if (array == null) return emptyList()
		return array.mapNotNull { elemento ->
			val o = elemento as? JsonObject ?: return@mapNotNull null
			val id = o.str("id") ?: return@mapNotNull null
			ChannelGroup(id = id, name = o.str("name") ?: id, order = o.int("order") ?: 0)
		}.sortedBy { it.order }
	}

	private fun parseChannels(array: JsonArray?, gruposConocidos: Set<String>): List<ChannelProfile> {
		if (array == null) return emptyList()
		val vistos = mutableSetOf<String>()

		return array.mapIndexedNotNull { i, elemento ->
			val o = elemento as? JsonObject ?: return@mapIndexedNotNull descartar(i, "no es un objeto")
			val id = o.str("id") ?: return@mapIndexedNotNull descartar(i, "sin «id»")
			val name = o.str("name") ?: return@mapIndexedNotNull descartar(i, "sin «name»", id)
			// **Un canal marcado como no disponible no necesita URL.**
			//
			// Nunca se va a abrir: al sintonizarlo se enseña el motivo y no se
			// toca la red. Exigírsela obligaba al servidor a inventarse una
			// dirección que no lleva a ninguna parte —el caso real es un stream
			// que ya no existe en Flussonic— y, si no se la inventaba, el canal
			// se perdía en silencio. Eso dejaba un hueco en la numeración justo
			// cuando el servidor estaba intentando evitarlo.
			val disponible = o.bool("unavailable") != true
			val url = o.str("url")
				?: if (disponible) {
					return@mapIndexedNotNull descartar(i, "sin «url»", id)
				} else {
					""
				}

			if (url.isNotEmpty() && !url.startsWith("http://") && !url.startsWith("https://")) {
				return@mapIndexedNotNull descartar(i, "la URL no es http ni https", id)
			}
			if (!vistos.add(id)) return@mapIndexedNotNull descartar(i, "«id» repetido", id)

			// Un grupo desconocido no tira el canal: se queda suelto y se avisa.
			// Perder un canal por una errata en la guía sería desproporcionado.
			val grupo = o.str("group")?.takeIf { g ->
				(g in gruposConocidos).also {
					if (!it) LiveLog.warn("config.grupoDesconocido", "canal" to id, "grupo" to g)
				}
			}

			// **El par de baja latencia, o nada.** Una URL sin su offset pediría
			// el transporte rápido con el objetivo del lento —el del
			// `MediaItem` pisa el `PART-HOLD-BACK` del playlist— y la mejora no
			// aparecería, sin ningún otro síntoma. Y una URL mal escrita
			// **no tira el canal**: su fuente normal sigue sirviendo, así que
			// se descarta solo la mejora y se avisa. Misma regla que para un
			// grupo desconocido.
			val urlBaja = o.str("lowLatencyUrl")?.trim()?.takeIf { it.isNotEmpty() }
			val offsetBaja = o.long("lowLatencyTargetOffsetMs")
			val bajaLatencia = when {
				urlBaja == null -> null
				!urlBaja.startsWith("http://") && !urlBaja.startsWith("https://") ->
					null.also { descartarMejora(id, "«lowLatencyUrl» no es http ni https") }
				offsetBaja == null ->
					null.also { descartarMejora(id, "«lowLatencyUrl» sin «lowLatencyTargetOffsetMs»") }
				else -> urlBaja to offsetBaja
			}

			// **La dirección CMAF, con la misma regla que la de baja latencia:
			// mal escrita descarta la mejora, nunca el canal.** Va sola y no
			// en pareja, porque a diferencia del LL-HLS no trae un objetivo de
			// latencia propio: es el mismo directo en otro contenedor.
			val urlCmaf = o.str("cmafUrl")?.trim()?.takeIf { it.isNotEmpty() }
			val cmaf = when {
				urlCmaf == null -> null
				!urlCmaf.startsWith("http://") && !urlCmaf.startsWith("https://") ->
					null.also { descartarMejora(id, "«cmafUrl» no es http ni https") }
				else -> urlCmaf
			}

			// El MPEG-TS continuo, con la misma regla. El `udp://` del headend
			// es la errata probable y cae aquí: el motor solo abre HTTP.
			val urlMpegts = o.str("mpegtsUrl")?.trim()?.takeIf { it.isNotEmpty() }
			val mpegts = when {
				urlMpegts == null -> null
				!urlMpegts.startsWith("http://") && !urlMpegts.startsWith("https://") ->
					null.also { descartarMejora(id, "«mpegtsUrl» no es http ni https") }
				else -> urlMpegts
			}

			ChannelProfile(
				id = id,
				name = name,
				url = url,
				cmafUrl = cmaf,
				mpegtsUrl = mpegts,
				lowLatencyUrl = bajaLatencia?.first,
				lowLatencyTargetOffsetMs = bajaLatencia?.second,
				number = o.int("number"),
				order = o.int("order"),
				group = grupo,
				logoUrl = o.str("logoUrl"),
				videoCodec = o.str("videoCodec"),
				audioCodec = o.str("audioCodec"),
				targetOffsetMs = o.long("targetOffsetMs"),
				audioDefault = o.str("audioDefault"),
				interlaced = o.bool("interlaced") ?: false,
				hd = o.bool("hd") ?: false,
				enginesAllowed = o.array("enginesAllowed")
					?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) }
					?.toSet(),
				aliases = o.array("aliases")
					?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) }
					.orEmpty(),
				unavailable = o.bool("unavailable") ?: false,
				unavailableMessage = o.str("unavailableMessage"),
				rating = o.str("rating"),
				backupUrl = o.str("backupUrl"),
				extras = parseExtras(o.array("extras"), id),
			)
		}
	}

	/**
	 * El aviso del operador. Sin `text` no hay aviso, por mucho que haya objeto.
	 *
	 * La fecha se acepta en milisegundos epoch o en ISO-8601 con zona. Un valor
	 * ilegible **no tira el aviso**: se trata como sin caducidad y se registra,
	 * porque perder el aviso es peor que enseñarlo de más.
	 */
	private fun parseMessage(o: JsonObject?): OperatorMessage? {
		if (o == null) return null
		val texto = o.str("text")?.takeIf { it.isNotBlank() } ?: run {
			LiveLog.warn("config.avisoSinTexto")
			return null
		}
		val hasta = o.long("until") ?: o.str("until")?.let { crudo ->
			runCatching { java.time.Instant.parse(crudo).toEpochMilli() }
				.getOrElse {
					LiveLog.warn("config.avisoFechaIlegible", "until" to crudo)
					null
				}
		}
		return OperatorMessage(texto, hasta)
	}

	private fun descartar(indice: Int, motivo: String, id: String? = null): ChannelProfile? {
		LiveLog.warn("config.canalDescartado", "indice" to indice, "id" to id, "motivo" to motivo)
		return null
	}

	/**
	 * Una mejora opcional mal declarada: **se pierde ella, no el canal**.
	 *
	 * Se registra aparte de `config.canalDescartado` porque no es lo mismo y
	 * no se arregla igual: el canal sigue viéndose, y lo que hay que corregir
	 * es el generador del `config.json` del site. Sin esta línea el fallo no
	 * tendría ningún síntoma — la baja latencia simplemente no aparecería.
	 */
	private fun descartarMejora(id: String, motivo: String) {
		LiveLog.warn("config.mejoraDescartada", "id" to id, "motivo" to motivo)
	}

	private fun parseOverrides(array: JsonArray?): List<DeviceOverride> {
		if (array == null) return emptyList()
		return array.mapIndexedNotNull { i, elemento ->
			val o = elemento as? JsonObject ?: return@mapIndexedNotNull null
			val m = o["match"] as? JsonObject
				?: return@mapIndexedNotNull null.also {
					LiveLog.warn("config.ajusteSinMatch", "indice" to i)
				}

			val match = DeviceMatch(
				manufacturer = m.str("manufacturer"),
				model = m.str("model"),
				device = m.str("device"),
				sdkInt = m.int("sdkInt"),
			)
			if (match.specificity == 0) {
				// Un `match` vacío casaría con todas las cajas del mundo. Eso no
				// es un ajuste por modelo, es un cambio global disfrazado.
				LiveLog.warn("config.ajusteSinCriterios", "indice" to i)
				return@mapIndexedNotNull null
			}

			DeviceOverride(
				match = match,
				engine = o.str("engine"),
				tunneling = o.bool("tunneling"),
				tsAllowNonIdrKeyframes = o.bool("tsAllowNonIdrKeyframes"),
				tsDetectAccessUnits = o.bool("tsDetectAccessUnits"),
				forceSoftwareVideo = o.bool("forceSoftwareVideo"),
				targetOffsetMs = o.long("targetOffsetMs"),
				vpuDeinterlaces = o.bool("vpuDeinterlaces"),
				blockedDecoders = o.array("blockedDecoders")
					?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) }
					?.map { it.trim() }
					?.toSet()
					.orEmpty(),
			)
		}
	}
}

// Un campo ausente tiene que distinguirse de uno puesto a cero o a cadena
// vacía: `targetOffsetMs: 0` es una orden, y su ausencia es «usa el del canal».
// Internas y no privadas del archivo: el parser del registro necesita
// exactamente las mismas reglas —recortar, descartar vacíos, no lanzar— y
// duplicarlas sería invitar a que diverjan.
internal fun JsonObject.prim(key: String): JsonPrimitive? = this[key] as? JsonPrimitive

internal fun JsonObject.str(key: String): String? =
	prim(key)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

internal fun JsonObject.int(key: String): Int? = prim(key)?.intOrNull

internal fun JsonObject.long(key: String): Long? = prim(key)?.longOrNull

internal fun JsonObject.bool(key: String): Boolean? = prim(key)?.booleanOrNull

internal fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray
