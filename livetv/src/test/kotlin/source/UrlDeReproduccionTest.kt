package org.jellyfin.livetv.source

import androidx.media3.common.PlaybackException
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
			PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
		) shouldBe true
	}

	"un contenedor que la caja no soporta descarta el CMAF" {
		UrlDeReproduccion.descartaElCmaf(
			PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
		) shouldBe true
	}

	"un formato que el decoder no soporta descarta el CMAF" {
		UrlDeReproduccion.descartaElCmaf(
			PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
		) shouldBe true
	}

	"un decoder que no arranca descarta el CMAF" {
		UrlDeReproduccion.descartaElCmaf(
			PlaybackException.ERROR_CODE_DECODER_INIT_FAILED
		) shouldBe true
	}

	// Las tres que **no** deben descartarlo, y son las que importan.

	"un error de red no descarta el CMAF" {
		UrlDeReproduccion.descartaElCmaf(
			PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
		) shouldBe false
	}

	"un tiempo de espera agotado no descarta el CMAF" {
		UrlDeReproduccion.descartaElCmaf(
			PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
		) shouldBe false
	}

	"quedarse detrás de la ventana no descarta el CMAF" {
		UrlDeReproduccion.descartaElCmaf(
			PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW
		) shouldBe false
	}

	"un fallo de decodificación suelto no descarta el CMAF, porque es la firma de la lluvia" {
		UrlDeReproduccion.descartaElCmaf(
			PlaybackException.ERROR_CODE_DECODING_FAILED
		) shouldBe false
	}
})
