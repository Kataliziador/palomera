package org.jellyfin.livetv.config

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

/**
 * El fallo del 29-dic: la apertura de Ondaria salía **sin animación**.
 *
 * Se guardaba el PNG y no se guardaba cómo animarlo, así que el arranque
 * siguiente —que es justo el que usa lo guardado— dibujaba el logo plano.
 */
class MarcaEnDiscoTest : StringSpec({

	"lo que se guarda se vuelve a leer igual" {
		val m = MarcaEnDisco(EfectoDeApertura.DESTELLO, acento = 0x3399FF)
		marcaEnDiscoDe(m.aTexto()) shouldBe m
	}

	"sin acento se guarda y se lee el neutro" {
		val m = MarcaEnDisco(EfectoDeApertura.ORBITA, acento = null)
		marcaEnDiscoDe(m.aTexto()) shouldBe m
	}

	"un archivo que no existe no da marca" {
		marcaEnDiscoDe(null) shouldBe null
	}

	"un archivo con basura no tira nada: se lee lo que se entienda" {
		// Misma regla que para el resto del esquema: lo desconocido se ignora.
		marcaEnDiscoDe("esto no es nada") shouldBe null
	}

	"un efecto que esta versión no conoce cae en aparecer, como el del registro" {
		marcaEnDiscoDe("efecto=tirabuzon\nacento=0") shouldBe
			MarcaEnDisco(EfectoDeApertura.APARECER, acento = 0)
	}
})
