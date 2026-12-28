package org.jellyfin.livetv.perfiles

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

/**
 * Qué pasa al marcar una cifra del PIN (`PERFILES_SCHEMA.md` §6).
 *
 * La regla que de verdad se prueba aquí es **que al cuarto dígito se envía
 * solo**, sin tecla de aceptar. No es una comodidad: §6 dice que con longitud
 * fija de cuatro «el teclado de cada plataforma puede **entrar solo** al cuarto
 * dígito y manejarse con las flechas», y es lo que hacen ya Roku y Samsung.
 * **Lo pidió Edgar el 22-dic** tras probarlo en la Skyworth, donde había que
 * bajar hasta la palomita con la cruceta después de marcar cuatro cifras.
 *
 * Vive en una función pura porque es la parte que se puede equivocar en
 * silencio: un envío de más gasta un intento del abonado, y §6 sólo le da cinco.
 */
class MarcadoDePinTest : StringSpec({

	"la primera cifra se marca y no envía nada" {
		MarcadoDePin.marca("", '1') shouldBe MarcadoDePin.Paso("1", envia = false)
	}

	"la segunda y la tercera tampoco envían" {
		MarcadoDePin.marca("1", '2') shouldBe MarcadoDePin.Paso("12", envia = false)
		MarcadoDePin.marca("12", '3') shouldBe MarcadoDePin.Paso("123", envia = false)
	}

	"la cuarta completa y **envía sola**" {
		MarcadoDePin.marca("123", '4') shouldBe MarcadoDePin.Paso("1234", envia = true)
	}

	"un PIN de ceros también envía: 0000 es un PIN válido" {
		MarcadoDePin.marca("000", '0') shouldBe MarcadoDePin.Paso("0000", envia = true)
	}

	// ---- lo que no puede pasar nunca --------------------------------------

	"con cuatro ya marcadas, una quinta no añade ni vuelve a enviar" {
		// **Esto es lo que gasta un intento de más.** Mientras el panel
		// contesta, el abonado puede seguir pulsando: si la quinta pulsación
		// reenviara, dos de los cinco intentos de §6 se irían en una sola
		// tecleada suya.
		MarcadoDePin.marca("1234", '5') shouldBe MarcadoDePin.Paso("1234", envia = false)
	}

	"lo que no es una cifra no marca nada" {
		MarcadoDePin.marca("12", 'a') shouldBe MarcadoDePin.Paso("12", envia = false)
		MarcadoDePin.marca("12", ' ') shouldBe MarcadoDePin.Paso("12", envia = false)
	}

	// ---- borrar ------------------------------------------------------------

	"borrar quita la última y nunca envía" {
		MarcadoDePin.borra("1234") shouldBe MarcadoDePin.Paso("123", envia = false)
		MarcadoDePin.borra("1") shouldBe MarcadoDePin.Paso("", envia = false)
	}

	"borrar con nada marcado no es un error" {
		// La tecla se queda **siempre pulsable** para que el foco no se escape
		// de la rejilla cuando no hay nada que borrar: una tecla apagada en
		// Compose deja de ser enfocable, y el foco salta a otro sitio.
		MarcadoDePin.borra("") shouldBe MarcadoDePin.Paso("", envia = false)
	}
})
