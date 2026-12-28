package org.jellyfin.androidtv.livetv

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.ui.perfiles.AvisoDelTeclado
import org.jellyfin.androidtv.ui.perfiles.avisoDelTeclado

/**
 * Qué se lee en el hueco de aviso del teclado del PIN.
 *
 * **Por qué tiene prueba una cosa tan pequeña.** Ese hueco lo comparten dos
 * mensajes que se contradicen: el error del intento anterior y el «Entrando…»
 * del intento en curso. Si gana el error, el abonado que acaba de teclear
 * **bien** lee «PIN incorrecto» durante los 756 ms que tarda el cambio —medido
 * el 26-dic en la Skyworth—, que es peor que el silencio que esto viene a
 * quitar: le dice que falló algo que está saliendo bien.
 *
 * La precedencia es la regla, no el texto, así que vive aparte y se prueba.
 */
class AvisoDelTecladoTests : FunSpec({

	test("sin esperar y sin error no se lee nada") {
		avisoDelTeclado(esperando = false, hayError = false) shouldBe AvisoDelTeclado.NINGUNO
	}

	test("el error se lee cuando ya no se espera") {
		avisoDelTeclado(esperando = false, hayError = true) shouldBe AvisoDelTeclado.ERROR
	}

	test("mientras se espera se lee Entrando…") {
		avisoDelTeclado(esperando = true, hayError = false) shouldBe AvisoDelTeclado.ENTRANDO
	}

	test("esperando gana al error del intento anterior") {
		avisoDelTeclado(esperando = true, hayError = true) shouldBe AvisoDelTeclado.ENTRANDO
	}
})
