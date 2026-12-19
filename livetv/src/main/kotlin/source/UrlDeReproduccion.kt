package org.jellyfin.livetv.source

import androidx.media3.common.PlaybackException

/**
 * Qué dirección de un canal se reproduce, y cuándo se deja de intentar la de
 * CMAF.
 *
 * **Por qué una función pura y no cuatro `if` dentro del motor.** Es la misma
 * razón de `LiberarTele` y `SondeoDelCodigo`: la regla se puede equivocar en
 * los dos sentidos y los dos cuestan. Preferir CMAF donde la caja no puede
 * deja al abonado sin canal; no preferirlo nunca tira una mejora medida sin
 * que nada avise. Dentro del motor no hay forma de ejercitar eso sin una tele
 * delante, que es exactamente cómo los defectos duran semanas en este
 * proyecto.
 *
 * El contrato lo describe `CONFIG_SCHEMA.md` («`cmafUrl`»).
 */
object UrlDeReproduccion {

	enum class Origen { TS, CMAF }

	data class Elegida(val url: String, val origen: Origen)

	/**
	 * La dirección con la que preparar esta sesión.
	 *
	 * `url` es el respaldo de todo: un canal sin `cmafUrl`, con el interruptor
	 * apagado o con el CMAF ya descartado se reproduce como siempre. Por eso
	 * el campo del contrato es aditivo y una APK vieja no se entera.
	 */
	fun elegir(canal: ChannelProfile, preferirCmaf: Boolean, cmafDescartado: Boolean): Elegida {
		val cmaf = canal.cmafUrl?.trim()?.takeIf { it.isNotEmpty() }
		return if (preferirCmaf && !cmafDescartado && cmaf != null) {
			Elegida(cmaf, Origen.CMAF)
		} else {
			Elegida(canal.url, Origen.TS)
		}
	}

	/**
	 * ¿Este error dice que el CMAF no sirve en esta caja, o solo que hoy llueve?
	 *
	 * **La distinción es la regla entera.** `CLAUDE.md` §6 prohíbe vetar un
	 * decoder por errores ocurridos durante corrupción de señal, y prohíbe
	 * cerrar el player ante un error de red: un canal caído por lluvia es un
	 * estado temporal. Si un aguacero descartara el CMAF, la caja se quedaría
	 * en TS hasta que alguien la reiniciase, y nadie relacionaría una cosa con
	 * la otra.
	 *
	 * Así que solo descartan los errores que hablan del **formato**: un
	 * contenedor que no se interpreta o que no se soporta, y un decoder que no
	 * arranca o que no admite el formato. Es justo el modo en que falla el
	 * caso conocido —H.264 copiado en fMP4 en varios firmwares de Samsung
	 * Tizen, ver `ChannelProfile.lowLatencyUrl`—.
	 *
	 * `ERROR_CODE_DECODING_FAILED` queda **fuera** a propósito: es el que
	 * aparece con señal corrupta, y es el que convertiría una tormenta en una
	 * decisión permanente.
	 */
	fun descartaElCmaf(errorCode: Int): Boolean = when (errorCode) {
		PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
		PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
		PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
		PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
		PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
		PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
		PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
		-> true

		else -> false
	}
}
