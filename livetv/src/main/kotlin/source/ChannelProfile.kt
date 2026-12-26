package org.jellyfin.livetv.source

/**
 * Un canal, tal como lo describe el `config.json` del servidor de configuración.
 *
 * Nada de esto se codifica en la app (CLAUDE.md regla 12): ni nombre, ni URL,
 * ni logo. El módulo recibe el perfil y obedece.
 */
/**
 * Un par etiqueta/valor que la app pinta sin saber qué significa.
 *
 * Es la válvula de escape del contrato: lo que un ISP quiera añadir mañana
 * —«Calidad: HD», «Región: Norte»— **si es solo texto**, llega sin una versión
 * nueva de la APK. En cuanto algo necesita comportamiento deja de ser dato y
 * vuelve a ser código, que es una versión — una, para todos (`CLAUDE.md` §6).
 */
data class ChannelExtra(
	val label: String,
	val value: String,
)

data class ChannelProfile(
	val id: String,
	val name: String,
	val url: String,

	/**
	 * Número de canal para marcarlo con el mando.
	 *
	 * Con ~120 canales nadie navega con flechas: teclea el número. Sin esto la
	 * lista es inusable en un mando de verdad, por bien que se vea.
	 */
	val number: Int? = null,

	/** Posición dentro de su grupo. A igualdad, manda el número. */
	val order: Int? = null,

	val group: String? = null,
	val logoUrl: String? = null,

	/**
	 * Códecs declarados. La cascada los necesita **antes** de abrir el stream,
	 * cuando todavía no hay pistas que inspeccionar (LIVETV_ENGINE.md §4.6).
	 *
	 * Son una pista, no la verdad: si el stream real los desmiente, manda el
	 * stream y la discrepancia se registra.
	 */
	val videoCodec: String? = null,
	val audioCodec: String? = null,

	val targetOffsetMs: Long? = null,

	/**
	 * La misma señal servida por LL-HLS, con su propio objetivo de latencia.
	 *
	 * **Es una segunda dirección, no un reemplazo.** Un motor que sepa
	 * reproducir partes CMAF puede usar este par; el que no, usa `url` y
	 * `targetOffsetMs` y no se entera. Hace falta porque el mismo
	 * `config.json` lo leen varios clientes y no todos pueden: medido el
	 * 2026-11-22 sobre el mismo canal, Media3 lo reproduce y una Samsung
	 * Tizen da «sin señal», porque copiar H.264 en fMP4 falla en varios
	 * firmwares suyos.
	 *
	 * **Los dos van juntos.** El objetivo que el motor manda al reproductor
	 * pisa el `PART-HOLD-BACK` del playlist, así que la URL sin su offset
	 * pediría el transporte rápido con el objetivo del lento y no ganaría
	 * nada. El parser descarta el par incompleto.
	 *
	 * Nadie lo consume todavía: usarlo es Modo A y va detrás de un
	 * interruptor (CONFIG_SCHEMA, estado «interpretado»).
	 */
	val lowLatencyUrl: String? = null,
	val lowLatencyTargetOffsetMs: Long? = null,

	/**
	 * La misma señal empaquetada en CMAF/fMP4, cuando el site la sirve.
	 *
	 * **Es una segunda dirección, no un reemplazo**, igual que
	 * `lowLatencyUrl`: `url` sigue siendo el TS obligatorio y es a lo que se
	 * vuelve si esto falta o falla. Hace falta porque el mismo `config.json`
	 * lo leen varios clientes y no todos pueden con fMP4 —la nota de arriba
	 * sobre Samsung Tizen vale igual aquí—.
	 *
	 * **Por qué se quiere.** Medido el 19-dic-2026 en la Skyworth contra el
	 * canal de Kabecera 0.29.0, cuatro corridas de 194 s y una sola caja
	 * (`CLAUDE.md` §9): el fMP4 da el primer fotograma en **791 y 801 ms**
	 * contra **1 248 y 1 274** del TS, y expone **dos pistas de audio**
	 * (`spa`, `eng`) donde el TS expone una. Lo segundo pesa más que lo
	 * primero: §6 dice que en algunos satélites la etiqueta de idioma miente,
	 * y con una sola pista el abonado no tiene salida.
	 *
	 * Consumirlo es Modo A y va detrás de `cmafPreferidoEnabled`, apagado de
	 * fábrica. Quien decide es `UrlDeReproduccion`.
	 */
	val cmafUrl: String? = null,

	/**
	 * La misma señal como un MPEG-TS continuo por HTTP, sin playlist ni
	 * segmentos: el `/mpegts` de Flussonic.
	 *
	 * **Es una segunda dirección, no un reemplazo.** Está pensada para canales
	 * satelitales que pierden paquetes: en HLS el reproductor se para si el
	 * origen tarda en cerrar un segmento, y aquí muestra lo que va llegando,
	 * aunque venga dañado.
	 *
	 * Consumirla es Modo A y va detrás de `mpegtsPreferidoEnabled`, apagado de
	 * fábrica. Quien decide es `UrlDeReproduccion`.
	 */
	val mpegtsUrl: String? = null,

	val audioDefault: String? = null,
	val interlaced: Boolean = false,
	val hd: Boolean = false,

	/** Filtro duro: un motor ausente de esta lista no se elige nunca. */
	val enginesAllowed: Set<String>? = null,

	/**
	 * Nombres alternativos para la búsqueda.
	 *
	 * Con ~120 canales nadie navega con flechas: busca. Y busca por lo que
	 * llama al canal —«canal 2»— no por su nombre comercial.
	 */
	val aliases: List<String> = emptyList(),

	/**
	 * El canal está en la guía pero no se puede ver ahora.
	 *
	 * Distinto de no publicarlo. **Un canal que desaparece genera una llamada a
	 * soporte**; uno que dice por qué no está, no. El `id` además sostiene los
	 * favoritos del abonado, así que ocultar un canal borrándolo se los rompe.
	 */
	val unavailable: Boolean = false,
	val unavailableMessage: String? = null,

	/** Clasificación de contenido. Sin comportamiento todavía: futuro PIN. */
	val rating: String? = null,

	/** Segunda fuente del canal. Sin comportamiento todavía: exige motor (M-x). */
	val backupUrl: String? = null,

	/** Texto libre del ISP, acotado y sin significado para la app. */
	val extras: List<ChannelExtra> = emptyList(),
)

/**
 * Referencia a una pista de audio.
 *
 * **No es un PID.** Flussonic renumera los PIDs al remuxar y entrega todos los
 * canales con audio en `0xdd` (y `0xde` el segundo), así que el PID es un alias
 * de la posición y no identifica nada. La clave real es el idioma; el PID sólo
 * desempata dentro de una misma sesión. Ver CHANNELS.md §2.bis.
 */
data class AudioTrackRef(
	val language: String?,
	val pid: Int,
	val channels: Int,
	val label: String? = null,
)

/**
 * Normaliza códigos de idioma a uno canónico.
 *
 * Hace falta porque el lineup no usa ISO: `estrellashd-mp4` y `estrellassd-mp2v`
 * etiquetan su audio como `esl`, que no es un código válido, mientras que los
 * canales de 70W sí usan `spa`. Sin esto no hay forma de distinguir el español
 * del inglés en los canales con doble pista.
 */
object LanguageNormalizer {
	private val spanish = setOf("spa", "esp", "esl", "es", "spanish", "castellano")
	private val english = setOf("eng", "en", "english")

	fun normalize(raw: String?): String? {
		val key = raw?.trim()?.lowercase() ?: return null
		if (key.isEmpty() || key == "und") return null
		return when (key) {
			in spanish -> "spa"
			in english -> "eng"
			else -> key
		}
	}

	/**
	 * Rescata un código de idioma de un texto escrito para que lo lea una
	 * persona. Devuelve `null` si no hay nada que parezca uno.
	 *
	 * **Es un último recurso y existe porque libVLC no declara el idioma de las
	 * pistas de un HLS** (pendiente 58): el manifiesto lo trae en
	 * `EXT-X-MEDIA:LANGUAGE` —medido con `ffprobe` el 09-oct sobre
	 * `discoveryhd`: `spa`, `eng`, `spa`— pero el reproductor de respaldo solo
	 * nos da la descripción de la pista. En los masters de Flussonic esa
	 * descripción empieza por el código: `NAME="spa a1"`.
	 *
	 * La regla es deliberadamente estrecha: **una palabra suelta de dos o tres
	 * letras, sin dígitos**. Así `spa a1` da `spa` y `a1` no da nada, `Track 1`
	 * no da nada y `Disable` tampoco. Lo que no se puede hacer es pasar el
	 * texto entero por [normalize], que devuelve tal cual lo que no conoce y
	 * convertiría «audio» en un idioma.
	 */
	fun enTexto(texto: String?): String? {
		val palabras = texto?.split(' ', '-', '[', ']', '(', ')', ',', '/', '.') ?: return null
		for (palabra in palabras) {
			val limpia = palabra.trim()
			if (limpia.length !in 2..3) continue
			if (!limpia.all { it.isLetter() }) continue
			normalize(limpia)?.let { return it }
		}
		return null
	}
}
