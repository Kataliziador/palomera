package org.jellyfin.livetv.perfiles

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

/**
 * Los intentos que quedan tras un PIN equivocado (`PERFILES_SCHEMA.md` §6).
 *
 * Se prueba aparte porque **el daño de equivocarse va en los dos sentidos y los
 * dos son caros**: enseñar un número de más deja al abonado confiado y se
 * bloquea sin avisar, y enseñar uno de menos le hace llamar al proveedor cuando
 * todavía le quedaban intentos. El contrato dice que un valor que no sirve se
 * trata como si no hubiera venido, y esta es la tabla de qué no sirve.
 */
class IntentosDePinTest : StringSpec({

	"el panel dice tres y se dicen tres" {
		IntentosDePin.delCuerpo("""{"error":"pinIncorrecto","intentosRestantes":3}""") shouldBe 3
	}

	"uno es un valor legítimo: es el último intento antes del bloqueo" {
		IntentosDePin.delCuerpo("""{"error":"pinIncorrecto","intentosRestantes":1}""") shouldBe 1
	}

	// ---- lo que se trata como si no hubiera venido ------------------------

	"si el campo no viene, no se inventa un número" {
		// §3 del contrato: un campo ausente nunca abre una puerta. Aquí un
		// número inventado es **peor** que ninguno, porque el abonado se fía de
		// él y se queda bloqueado contándose intentos que no tenía.
		IntentosDePin.delCuerpo("""{"error":"pinIncorrecto"}""") shouldBe null
	}

	"un cero se trata como ausente, no como «te queda uno»" {
		// En un 422 el valor es 1 o más: el fallo que agota la cuenta **no es
		// un 422**, es el 423 con su `Retry-After`. Un 0 aquí es un panel que
		// cuenta distinto, y adivinar cuál de las dos cosas quiso decir sería
		// inventarse el número que §6 prohíbe inventar.
		IntentosDePin.delCuerpo("""{"intentosRestantes":0}""") shouldBe null
	}

	"un negativo se trata como ausente" {
		IntentosDePin.delCuerpo("""{"intentosRestantes":-2}""") shouldBe null
	}

	"un valor que no es un número se trata como ausente" {
		IntentosDePin.delCuerpo("""{"intentosRestantes":"tres"}""") shouldBe null
		IntentosDePin.delCuerpo("""{"intentosRestantes":null}""") shouldBe null
		IntentosDePin.delCuerpo("""{"intentosRestantes":2.5}""") shouldBe null
	}

	"un cuerpo que no se puede leer no tira nada: simplemente no hay número" {
		// La respuesta ya dijo lo que importaba con su **código**. Que el
		// cuerpo venga roto no puede convertir «PIN incorrecto» en un error.
		IntentosDePin.delCuerpo("no es json") shouldBe null
		IntentosDePin.delCuerpo("") shouldBe null
		IntentosDePin.delCuerpo(null) shouldBe null
		IntentosDePin.delCuerpo("[1,2,3]") shouldBe null
	}

	"un número absurdamente alto se descarta" {
		// El tope de §6 son cinco intentos. Un panel que dice 9000 está
		// contando otra cosa, y enseñarlo sería enseñar una cifra sin sentido
		// en la pantalla donde el abonado decide si sigue intentando.
		IntentosDePin.delCuerpo("""{"intentosRestantes":9000}""") shouldBe null
	}

	"cinco es el tope y se acepta" {
		IntentosDePin.delCuerpo("""{"intentosRestantes":5}""") shouldBe 5
	}
})
