package org.jellyfin.livetv.source

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.ints.shouldBeLessThan
import org.jellyfin.livetv.LiveTuning
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

/**
 * Qué URL de un canal se reproduce, y cuándo se deja de intentar la de CMAF.
 *
 * Es una función pura con pruebas por la misma razón que `LiberarTele` o
 * `SondeoDelCodigo`: **equivocarse cuesta caro en los dos sentidos**. Preferir
 * CMAF cuando no se puede deja al abonado sin canal; no preferirlo nunca tira
 * la mejora medida el 19-dic —0,8 s al primer fotograma contra 1,25, y dos
 * pistas de audio en vez de una— sin que nada avise.
 *
 * Y la regla que más fácil sería equivocar es la tercera: **un error de red no
 * descarta el CMAF**. En banda Ku la lluvia hace fallar transportes sanos
 * (`CLAUDE.md` §6), así que un corte de un aguacero no puede dejar a la caja
 * en TS hasta que alguien la reinicie.
 */
class UrlDeReproduccionTest : StringSpec({

	val canalConCmaf = ChannelProfile(
		id = "kab",
		name = "Kabecera",
		url = "http://10.0.0.5:8081/kab/index.m3u8",
		cmafUrl = "http://10.0.0.5:8081/kab/index.fmp4.m3u8",
	)
	val canalSinCmaf = canalConCmaf.copy(cmafUrl = null)

	"con el interruptor apagado se usa el TS aunque venga CMAF" {
		val elegida = UrlDeReproduccion.elegir(canalConCmaf, preferirCmaf = false, cmafDescartado = false)
		elegida.url shouldBe canalConCmaf.url
		elegida.origen shouldBe UrlDeReproduccion.Origen.TS
	}

	"con el interruptor encendido y CMAF disponible se prefiere el CMAF" {
		val elegida = UrlDeReproduccion.elegir(canalConCmaf, preferirCmaf = true, cmafDescartado = false)
		elegida.url shouldBe canalConCmaf.cmafUrl
		elegida.origen shouldBe UrlDeReproduccion.Origen.CMAF
	}

	"un canal sin cmafUrl usa el TS y no es un fallo" {
		val elegida = UrlDeReproduccion.elegir(canalSinCmaf, preferirCmaf = true, cmafDescartado = false)
		elegida.url shouldBe canalSinCmaf.url
		elegida.origen shouldBe UrlDeReproduccion.Origen.TS
	}

	"una vez descartado el CMAF en esta sesión se vuelve al TS" {
		val elegida = UrlDeReproduccion.elegir(canalConCmaf, preferirCmaf = true, cmafDescartado = true)
		elegida.url shouldBe canalConCmaf.url
		elegida.origen shouldBe UrlDeReproduccion.Origen.TS
	}

	// ---- cuándo se descarta el CMAF ----

	"un contenedor que no se puede interpretar descarta el CMAF" {
		UrlDeReproduccion.descartaElCmaf(
			UrlDeReproduccion.Origen.CMAF,
			PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
		) shouldBe true
	}

	"un contenedor que la caja no soporta descarta el CMAF" {
		UrlDeReproduccion.descartaElCmaf(
			UrlDeReproduccion.Origen.CMAF,
			PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
		) shouldBe true
	}

	"un formato que el decoder no soporta descarta el CMAF" {
		UrlDeReproduccion.descartaElCmaf(
			UrlDeReproduccion.Origen.CMAF,
			PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
		) shouldBe true
	}

	"un decoder que no arranca descarta el CMAF" {
		UrlDeReproduccion.descartaElCmaf(
			UrlDeReproduccion.Origen.CMAF,
			PlaybackException.ERROR_CODE_DECODER_INIT_FAILED
		) shouldBe true
	}

	// Las tres que **no** deben descartarlo, y son las que importan.

	// **Estas dos decían lo contrario hasta el 20-dic, y estaban mal.**
	// Fijaban «un error de red nunca descarta el CMAF», que suena a §6 y no lo
	// es: §6 prohíbe **cerrar el player** ante un error de red, y caer al TS no
	// lo cierra. Peor, la regla las hacía imposibles de cumplir con sentido,
	// porque un error de carga solo llega a `onPlayerError` **después de
	// agotar sus intentos**, y los únicos contados son los del playlist del
	// CMAF. Así que este código aquí no significa «hubo un bache»: significa
	// «el playlist del CMAF lleva quince segundos sin servir».
	//
	// Lo que protege de la lluvia no es esta lista: es que los **segmentos**
	// no tienen tope, y son los que fallan en un aguacero.

	"un playlist de CMAF que no conecta en quince segundos cae al TS" {
		UrlDeReproduccion.descartaElCmaf(
			UrlDeReproduccion.Origen.CMAF,
			PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
		) shouldBe true
	}

	"y lo mismo si agota el tiempo de espera, porque ya agotó los intentos" {
		UrlDeReproduccion.descartaElCmaf(
			UrlDeReproduccion.Origen.CMAF,
			PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
		) shouldBe true
	}

	"quedarse detrás de la ventana no descarta el CMAF" {
		UrlDeReproduccion.descartaElCmaf(
			UrlDeReproduccion.Origen.CMAF,
			PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW
		) shouldBe false
	}

	"un fallo de decodificación suelto no descarta el CMAF, porque es la firma de la lluvia" {
		UrlDeReproduccion.descartaElCmaf(
			UrlDeReproduccion.Origen.CMAF,
			PlaybackException.ERROR_CODE_DECODING_FAILED
		) shouldBe false
	}
	// ---------------------------------------------------------------
	// El respaldo tiene que ser alcanzable, y hasta el 20-dic no lo era
	// ---------------------------------------------------------------

	"reproduciendo el TS, nada descarta nada: no hay a dónde caer" {
		UrlDeReproduccion.descartaElCmaf(
			UrlDeReproduccion.Origen.TS,
			PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED
		) shouldBe false
	}

	"un playlist de CMAF que agotó sus intentos descarta, aunque el código sea de red" {
		UrlDeReproduccion.descartaElCmaf(
			UrlDeReproduccion.Origen.CMAF,
			PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
		) shouldBe true
	}

	"un 404 del playlist de CMAF descarta: esa dirección no existe en este site" {
		UrlDeReproduccion.descartaElCmaf(
			UrlDeReproduccion.Origen.CMAF,
			PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND
		) shouldBe true
	}

	"una conexión que no se pudo abrir al CMAF descarta tras agotar los intentos" {
		UrlDeReproduccion.descartaElCmaf(
			UrlDeReproduccion.Origen.CMAF,
			PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
		) shouldBe true
	}

	"pero en TS ese mismo error de red no descarta nada, que es el invariante de §6" {
		UrlDeReproduccion.descartaElCmaf(
			UrlDeReproduccion.Origen.TS,
			PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
		) shouldBe false
	}

	// ---------------------------------------------------------------
	// El tope de intentos, que es lo que hace alcanzable al respaldo
	// ---------------------------------------------------------------

	"el playlist del CMAF tiene los intentos contados" {
		UrlDeReproduccion.intentosDeCarga(
			origen = UrlDeReproduccion.Origen.CMAF,
			dataType = C.DATA_TYPE_MANIFEST,
			porDefecto = 1_000_000,
		) shouldBe LiveTuning.CMAF_INTENTOS_DE_PLAYLIST
	}

	"los segmentos del CMAF reintentan sin fin, porque ahí es donde vive la lluvia" {
		UrlDeReproduccion.intentosDeCarga(
			origen = UrlDeReproduccion.Origen.CMAF,
			dataType = C.DATA_TYPE_MEDIA,
			porDefecto = 1_000_000,
		) shouldBe 1_000_000
	}

	"el playlist del TS reintenta sin fin, igual que antes de todo esto" {
		UrlDeReproduccion.intentosDeCarga(
			origen = UrlDeReproduccion.Origen.TS,
			dataType = C.DATA_TYPE_MANIFEST,
			porDefecto = 1_000_000,
		) shouldBe 1_000_000
	}

	"el tope es pequeño pero no inmediato: un bache de un segundo no tira el CMAF" {
		LiveTuning.CMAF_INTENTOS_DE_PLAYLIST shouldBeGreaterThan 2
		LiveTuning.CMAF_INTENTOS_DE_PLAYLIST shouldBeLessThan 10
	}
})
