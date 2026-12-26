package org.jellyfin.livetv.source

import androidx.media3.common.PlaybackException
import org.jellyfin.livetv.LiveTuning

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

	/** `TS` es el HLS de siempre, con segmentos TS; `MPEGTS`, el flujo continuo. */
	enum class Origen { TS, CMAF, MPEGTS }

	data class Elegida(val url: String, val origen: Origen)

	/**
	 * La dirección con la que preparar esta sesión.
	 *
	 * `url` es el respaldo de todo: un canal sin `cmafUrl`, con el interruptor
	 * apagado o con el CMAF ya descartado se reproduce como siempre. Por eso
	 * el campo del contrato es aditivo y una APK vieja no se entera.
	 *
	 * El MPEG-TS gana al CMAF si los dos están encendidos: el site lo emite
	 * solo en los canales cuya señal lo necesita, y ahí seguir viendo importa
	 * más que arrancar medio segundo antes.
	 */
	fun elegir(
		canal: ChannelProfile,
		preferirCmaf: Boolean,
		cmafDescartado: Boolean,
		preferirMpegts: Boolean = false,
		mpegtsDescartado: Boolean = false,
	): Elegida {
		val cmaf = canal.cmafUrl?.trim()?.takeIf { it.isNotEmpty() }
		val mpegts = canal.mpegtsUrl?.trim()?.takeIf { it.isNotEmpty() }
		return when {
			preferirMpegts && !mpegtsDescartado && mpegts != null -> Elegida(mpegts, Origen.MPEGTS)
			preferirCmaf && !cmafDescartado && cmaf != null -> Elegida(cmaf, Origen.CMAF)
			else -> Elegida(canal.url, Origen.TS)
		}
	}

	/**
	 * ¿Hay que abandonar el MPEG-TS y volver al HLS?
	 *
	 * **Lo decide si este canal ya dio imagen por ahí, no el código del
	 * error.** Si nunca la dio, la dirección está mal, el site no la sirve o la
	 * caja no puede, y el HLS es estrictamente mejor. Si ya la dio, lo que
	 * falla después es la señal: abandonarlo por un aguacero le quitaría al
	 * canal la tolerancia justo cuando la necesita.
	 */
	fun descartaElMpegts(origen: Origen, yaDioImagen: Boolean): Boolean =
		origen == Origen.MPEGTS && !yaDioImagen

	/**
	 * Cuántas veces reintentar esta carga antes de rendirse.
	 *
	 * **Esta función existe porque sin ella el respaldo era inalcanzable, y
	 * eso se midió el 20-dic en la caja de pruebas.** Un canal con un
	 * `cmafUrl` que devolvía algo que no es un playlist dio once
	 * `load.retry cause=ParserException` seguidos y **cero** `player.error`:
	 * `LiveErrorPolicy` devuelve `LiveTuning.MAX_RETRIES` —un millón— para
	 * todos los tipos de dato, así que el error nunca llegaba a
	 * `onPlayerError`, que es donde vive `descartaElCmaf`. Con el tope de
	 * espera en 8 s, el respaldo habría entrado unos **92 días** después.
	 *
	 * El daño no era perder la mejora: era **dejar muerto un canal que sin
	 * `cmafUrl` funcionaba**. Un site con la dirección mal generada habría
	 * apagado canales que hoy se ven.
	 *
	 * Se topa **solo el playlist y solo en CMAF**, y las dos mitades
	 * importan:
	 *
	 * - **solo el playlist**, porque los segmentos son donde vive la lluvia
	 *   (`CLAUDE.md` §6) y ahí los reintentos siguen siendo infinitos. Un
	 *   playlist que falla quince segundos seguidos no es un aguacero: es una
	 *   dirección equivocada o un origen que no está;
	 * - **solo en CMAF**, porque en TS no hay a dónde caer. Rendirse ahí sería
	 *   cerrar el player ante un error de red, que es justo lo que §6 prohíbe.
	 *
	 * El peor caso de todo esto es que la caja acabe en TS, que es exactamente
	 * lo que tenía antes de que existiera `cmafUrl`.
	 *
	 * `esPlaylist` entra como booleano y no como el `dataType` de Media3 a
	 * propósito: `C.DATA_TYPE_MANIFEST` es API inestable, y arrastrarla hasta
	 * aquí obligaría a marcar también las pruebas. Quien traduce el entero es
	 * el motor, que ya está marcado. Aquí vive la **regla**, no la constante.
	 *
	 * El MPEG-TS también los cuenta, pero **solo hasta la primera imagen**
	 * (ver [descartaElMpegts]); después reintenta sin fin.
	 */
	fun intentosDeCarga(
		origen: Origen,
		esPlaylist: Boolean,
		porDefecto: Int,
		yaDioImagen: Boolean = false,
	): Int = when {
		origen == Origen.CMAF && esPlaylist -> LiveTuning.CMAF_INTENTOS_DE_PLAYLIST
		descartaElMpegts(origen, yaDioImagen) -> LiveTuning.MPEGTS_INTENTOS_DE_ARRANQUE
		else -> porDefecto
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
	 * Descartan dos familias, y la segunda se añadió el 20-dic:
	 *
	 * 1. **los errores que hablan del formato** —un contenedor que no se
	 *    interpreta o que no se soporta, y un decoder que no arranca o que no
	 *    admite el formato—. Es el modo en que falla el caso conocido: H.264
	 *    copiado en fMP4 en varios firmwares de Samsung Tizen (ver
	 *    `ChannelProfile.lowLatencyUrl`);
	 * 2. **los errores de entrada/salida**, que parecen contradecir lo de
	 *    arriba y no lo hacen: un error de carga **solo llega hasta aquí si
	 *    agotó sus intentos**, y los únicos intentos contados son los del
	 *    playlist del CMAF (ver `intentosDeCarga`). O sea que un
	 *    `ERROR_CODE_IO_*` en este punto no significa «hubo un bache», sino
	 *    «el playlist del CMAF lleva quince segundos sin servir». Caer a TS es
	 *    entonces estrictamente mejor que seguir.
	 *
	 * `ERROR_CODE_DECODING_FAILED` y `ERROR_CODE_BEHIND_LIVE_WINDOW` quedan
	 * **fuera** a propósito: son los que aparecen con señal corrupta, llegan
	 * desde los segmentos —que no tienen tope— y convertirían una tormenta en
	 * una decisión permanente.
	 *
	 * Y con `Origen.TS` nunca descarta nada, porque no hay a dónde caer.
	 */
	fun descartaElCmaf(origen: Origen, errorCode: Int): Boolean {
		if (origen != Origen.CMAF) return false
		return when (errorCode) {
			PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
			PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
			PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
			PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
			PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
			PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
			PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
			PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
			PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
			PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
			PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
			PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
			PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
			PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED,
			PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
			-> true

			else -> false
		}
	}
}
