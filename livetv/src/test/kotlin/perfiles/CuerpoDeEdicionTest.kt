package org.jellyfin.livetv.perfiles

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

/**
 * Qué viaja en un `PATCH /v1/perfiles/{id}` (`PERFILES_SCHEMA.md` §7.bis).
 *
 * «**Sólo viajan los campos que cambian**» no es una optimización: con `PATCH`,
 * un campo que viaja es un campo que se escribe. Mandar el `avatar` actual
 * porque estaba en pantalla pisa en el panel lo que otra tele haya cambiado
 * mientras tanto, y nadie se entera — que es justo la razón por la que el
 * contrato eligió `PATCH` y no `PUT`.
 *
 * Y el caso que más duele es `pin`, porque **`null` significa dos cosas**: «no
 * lo toques» y «quítalo». Confundirlas deja a un perfil sin PIN sin que nadie lo
 * pidiera, y eso no se ve hasta que un peque entra donde no debía.
 */
class CuerpoDeEdicionTest : StringSpec({

	"sin cambios no hay nada que mandar" {
		CuerpoDeEdicion.de() shouldBe null
	}

	"sólo el nombre" {
		CuerpoDeEdicion.de(nombre = "Oficina") shouldBe """{"nombre":"Oficina"}"""
	}

	"el nombre se recorta, que un espacio al final no es un nombre distinto" {
		CuerpoDeEdicion.de(nombre = "  Oficina  ") shouldBe """{"nombre":"Oficina"}"""
	}

	"un nombre que queda vacío no se manda" {
		CuerpoDeEdicion.de(nombre = "   ") shouldBe null
	}

	"las comillas del nombre se escapan, no rompen el JSON" {
		CuerpoDeEdicion.de(nombre = """La "casa"""") shouldBe """{"nombre":"La \"casa\""}"""
	}

	"sólo el avatar" {
		CuerpoDeEdicion.de(avatar = "zorro") shouldBe """{"avatar":"zorro"}"""
	}

	"marcar infantil" {
		CuerpoDeEdicion.de(infantil = true) shouldBe """{"infantil":true}"""
	}

	"desmarcar infantil también viaja, que false no es «sin cambio»" {
		CuerpoDeEdicion.de(infantil = false) shouldBe """{"infantil":false}"""
	}

	"varios campos a la vez, en orden estable" {
		CuerpoDeEdicion.de(nombre = "Peques", avatar = "oso", infantil = true) shouldBe
			"""{"nombre":"Peques","avatar":"oso","infantil":true}"""
	}

	"poner el primer PIN no lleva actual" {
		CuerpoDeEdicion.de(pin = CambioDePin.Pone("1234")) shouldBe """{"pin":"1234"}"""
	}

	"cambiar un PIN lleva los dos" {
		CuerpoDeEdicion.de(pin = CambioDePin.Cambia(nuevo = "5678", actual = "1234")) shouldBe
			"""{"pin":"5678","pinActual":"1234"}"""
	}

	"quitar el PIN es null con su actual" {
		CuerpoDeEdicion.de(pin = CambioDePin.Quita(actual = "1234")) shouldBe
			"""{"pin":null,"pinActual":"1234"}"""
	}

	"no tocar el PIN no manda ni pin ni pinActual" {
		CuerpoDeEdicion.de(nombre = "Oficina", pin = null) shouldBe """{"nombre":"Oficina"}"""
	}

	"el PIN viaja junto a lo demás sin pisarlo" {
		CuerpoDeEdicion.de(nombre = "Oficina", pin = CambioDePin.Pone("1234")) shouldBe
			"""{"nombre":"Oficina","pin":"1234"}"""
	}
})
