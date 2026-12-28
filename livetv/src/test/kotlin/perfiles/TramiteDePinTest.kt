package org.jellyfin.livetv.perfiles

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

/**
 * Cambiar un PIN es **un solo trámite**, no dos pantallas sueltas
 * (`PERFILES_SCHEMA.md` §7.bis).
 *
 * **Lo encontró Edgar el 22-dic probando en Samsung**: metió a propósito un PIN
 * actual equivocado, la app pasó igual a la pantalla del PIN nuevo, y allí se
 * quedó atascado sin poder hacer nada.
 *
 * El contrato **no deja comprobar el actual antes**: `actual` y `nuevo` viajan en
 * la misma petición, así que el error llega cuando ya se tecleó todo. Por eso la
 * regla que de verdad se prueba aquí es **a dónde vuelve un 422**: a la pantalla
 * del PIN actual, con los intentos que quedan, y nunca a un callejón.
 *
 * Vive en una función pura porque equivocarse cuesta en los dos sentidos: dejar
 * al abonado parado es lo que ya pasó, y reenviar solo le gasta uno de los cinco
 * intentos que §6 le da.
 */
class TramiteDePinTest : StringSpec({

	"sin PIN puesto se empieza directamente por el nuevo" {
		TramiteDePin.empieza(yaTienePin = false).paso shouldBe TramiteDePin.Paso.NUEVO
	}

	"con PIN puesto se empieza pidiendo el actual" {
		TramiteDePin.empieza(yaTienePin = true).paso shouldBe TramiteDePin.Paso.ACTUAL
	}

	"el actual tecleado lleva al nuevo y se guarda" {
		val t = TramiteDePin.tecleado(TramiteDePin.empieza(true), "1234")
		t.paso shouldBe TramiteDePin.Paso.NUEVO
		t.actual shouldBe "1234"
	}

	"el nuevo tecleado manda, no antes" {
		val t = TramiteDePin.tecleado(TramiteDePin.tecleado(TramiteDePin.empieza(true), "1234"), "5678")
		t.paso shouldBe TramiteDePin.Paso.ENVIANDO
		t.actual shouldBe "1234"
		t.nuevo shouldBe "5678"
	}

	"poner el primero manda sin pedir ningún actual" {
		val t = TramiteDePin.tecleado(TramiteDePin.empieza(false), "5678")
		t.paso shouldBe TramiteDePin.Paso.ENVIANDO
		t.actual shouldBe null
		t.nuevo shouldBe "5678"
	}

	"un 200 lo da por hecho" {
		val t = enviando()
		TramiteDePin.respuesta(t, codigo = 200, intentosRestantes = null).paso shouldBe
			TramiteDePin.Paso.HECHO
	}

	"un 204 también, que es lo que contesta un cambio sin cuerpo" {
		TramiteDePin.respuesta(enviando(), 204, null).paso shouldBe TramiteDePin.Paso.HECHO
	}

	// El hallazgo de Edgar, convertido en prueba.
	"un 422 vuelve al PIN actual, no deja parado en el nuevo" {
		val t = TramiteDePin.respuesta(enviando(), codigo = 422, intentosRestantes = 3)
		t.paso shouldBe TramiteDePin.Paso.ACTUAL
		t.fallo shouldBe TramiteDePin.Fallo.ACTUAL_INCORRECTO
		t.intentosRestantes shouldBe 3
	}

	"y al volver se olvida lo tecleado, para que no se reenvíe solo" {
		val t = TramiteDePin.respuesta(enviando(), 422, 3)
		t.actual shouldBe null
		t.nuevo shouldBe null
	}

	"un 423 cierra el trámite y no se vuelve a ofrecer teclado" {
		val t = TramiteDePin.respuesta(enviando(), codigo = 423, intentosRestantes = null)
		t.paso shouldBe TramiteDePin.Paso.CERRADO
		t.fallo shouldBe TramiteDePin.Fallo.BLOQUEADO
	}

	"un 409 cierra: el panel no permite ese cambio" {
		val t = TramiteDePin.respuesta(enviando(), 409, null)
		t.paso shouldBe TramiteDePin.Paso.CERRADO
		t.fallo shouldBe TramiteDePin.Fallo.NO_PERMITIDO
	}

	"un código que no conocemos cierra, no reabre el teclado" {
		val t = TramiteDePin.respuesta(enviando(), 500, null)
		t.paso shouldBe TramiteDePin.Paso.CERRADO
		t.fallo shouldBe TramiteDePin.Fallo.NO_SE_SUPO
	}

	"«no contestó» también cierra, porque no se sabe si cambió" {
		val t = TramiteDePin.respuesta(enviando(), codigo = null, intentosRestantes = null)
		t.paso shouldBe TramiteDePin.Paso.CERRADO
		t.fallo shouldBe TramiteDePin.Fallo.NO_SE_SUPO
	}

	"un 422 sin intentos en el cuerpo no inventa un número" {
		TramiteDePin.respuesta(enviando(), 422, null).intentosRestantes shouldBe null
	}

	"quitar el PIN es cambiarlo a nada, y pide el actual igual" {
		val t = TramiteDePin.quita(TramiteDePin.empieza(true), "1234")
		t.paso shouldBe TramiteDePin.Paso.ENVIANDO
		t.actual shouldBe "1234"
		t.nuevo shouldBe null
		t.quitando shouldBe true
	}
})

private fun enviando(): TramiteDePin.Tramite =
	TramiteDePin.tecleado(TramiteDePin.tecleado(TramiteDePin.empieza(true), "1234"), "5678")
