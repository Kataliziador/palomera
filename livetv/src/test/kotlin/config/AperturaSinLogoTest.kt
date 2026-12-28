package org.jellyfin.livetv.config

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * El fallo del 28-dic: Edgar abrió la app y vio **sólo la firma**, «Con
 * tecnología de Palomera», sobre el fondo oscuro, durante casi tres segundos.
 */
class AperturaSinLogoTest : StringSpec({

	"sin nada guardado, mientras se resuelve se pinta Palomera, nunca la firma sola" {
		loQueSePinta(Apertura.RESOLVIENDO, hayLogo = false, hayMarcaGuardada = false) shouldBe
			LoQueSePinta.PALOMERA
	}

	"con la marca del ISP ya guardada, mientras se resuelve no se enseña Palomera" {
		// El fallo del 28-dic por la tarde: la caja ya tenía el logo de Ondaria
		// en disco y aun así parpadeaba Palomera 308 ms antes de enseñarlo.
		loQueSePinta(Apertura.RESOLVIENDO, hayLogo = false, hayMarcaGuardada = true) shouldBe
			LoQueSePinta.FONDO
	}

	"sin ISP reconocido, Palomera" {
		loQueSePinta(Apertura.SOLO_PALOMERA, hayLogo = false, hayMarcaGuardada = false) shouldBe
			LoQueSePinta.PALOMERA
		// Y aunque haya algo guardado de otro site: si el plan dice que no hay
		// ISP, la apertura es la de siempre.
		loQueSePinta(Apertura.SOLO_PALOMERA, hayLogo = false, hayMarcaGuardada = true) shouldBe
			LoQueSePinta.PALOMERA
	}

	"con marca del ISP pero sin logo decodificado, también Palomera" {
		// El plan puede decir «marca del ISP» y el PNG no haberse podido
		// decodificar. Aquí ya no se espera a nadie, así que dejar el fondo
		// vacío sería el defecto de la firma sola por otra puerta.
		loQueSePinta(Apertura.MARCA_DEL_ISP, hayLogo = false, hayMarcaGuardada = true) shouldBe
			LoQueSePinta.PALOMERA
	}

	"con marca del ISP y logo, su marca" {
		loQueSePinta(Apertura.MARCA_DEL_ISP, hayLogo = true, hayMarcaGuardada = true) shouldBe
			LoQueSePinta.MARCA_DEL_ISP
	}

	// --- el segundo fallo: el plazo no acotaba nada ---

	"el plazo se cumple aunque el trabajo tarde más" {
		runBlocking {
			val trabajo = CompletableDeferred<String>()
			val empezo = System.currentTimeMillis()
			val r = marcaSiLlegaATiempo(tope = 150, trabajo = trabajo)
			val tardo = System.currentTimeMillis() - empezo
			r shouldBe null
			(tardo < 1_000) shouldBe true
		}
	}

	"y el trabajo sigue vivo después, que es lo que deja la marca lista para la próxima" {
		runBlocking {
			val trabajo = CompletableDeferred<String>()
			CoroutineScope(Dispatchers.Default).launch {
				delay(300)
				trabajo.complete("logo.png")
			}
			marcaSiLlegaATiempo(tope = 100, trabajo = trabajo) shouldBe null
			// El plazo venció y **no canceló** la descarga: termina sola.
			trabajo.await() shouldBe "logo.png"
		}
	}

	"si llega a tiempo, se usa" {
		runBlocking {
			val trabajo = CompletableDeferred<String>()
			trabajo.complete("logo.png")
			marcaSiLlegaATiempo(tope = 500, trabajo = trabajo) shouldBe "logo.png"
		}
	}
})
