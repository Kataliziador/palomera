package org.jellyfin.livetv.perfiles

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

/**
 * «Si hay un perfil infantil, el principal tiene que tener PIN»
 * (`PERFILES_SCHEMA.md` §7.bis, decisión de Edgar del 22-dic).
 *
 * **De dónde sale**, y no de una revisión de escritorio: ese día Samsung y
 * Android TV enseñaron lo mismo con el contrato de la oficina — desde «Peques»
 * se entraba a «Oficina» sin que nadie pidiera nada. Las dos apps respetaban
 * `tienePin`; lo que fallaba es que el principal no tenía ninguno.
 *
 * Mientras eso pase, **todo lo que §7 promete de un perfil infantil deja de ser
 * exigible**: el peque sale del suyo en dos pulsaciones. La puerta del cuarto
 * cerrada y la de la calle abierta.
 *
 * Está en una función pura y no dentro de la pantalla porque es la regla que
 * tienen que aplicar igual las cuatro apps, y porque se equivoca en silencio:
 * nadie ve que falta un PIN, se ve que un niño vio algo.
 */
class ControlParentalTest : StringSpec({

	fun perfil(
		id: String,
		principal: Boolean = false,
		infantil: Boolean = false,
		tienePin: Boolean = false,
	) = Perfil(id = id, nombre = id, principal = principal, infantil = infantil, tienePin = tienePin)

	"sin perfiles infantiles no hay nada que cerrar" {
		val lista = listOf(perfil("p1", principal = true), perfil("p2"))
		ControlParental.faltaElPinDelPrincipal(lista) shouldBe false
	}

	"con un infantil y el principal sin PIN, falta" {
		val lista = listOf(perfil("p1", principal = true), perfil("p2", infantil = true))
		ControlParental.faltaElPinDelPrincipal(lista) shouldBe true
	}

	"con un infantil y el principal con PIN, está cerrado" {
		val lista = listOf(
			perfil("p1", principal = true, tienePin = true),
			perfil("p2", infantil = true),
		)
		ControlParental.faltaElPinDelPrincipal(lista) shouldBe false
	}

	// El PIN que cierra la puerta es el del principal, no el de cualquiera.
	"el PIN de otro perfil no cierra nada" {
		val lista = listOf(
			perfil("p1", principal = true),
			perfil("p2", infantil = true),
			perfil("p3", tienePin = true),
		)
		ControlParental.faltaElPinDelPrincipal(lista) shouldBe true
	}

	"y el PIN del propio infantil tampoco, que es la puerta de dentro" {
		val lista = listOf(
			perfil("p1", principal = true),
			perfil("p2", infantil = true, tienePin = true),
		)
		ControlParental.faltaElPinDelPrincipal(lista) shouldBe true
	}

	"una lista sin principal no afirma que falte nada" {
		val lista = listOf(perfil("p2", infantil = true))
		ControlParental.faltaElPinDelPrincipal(lista) shouldBe false
	}

	"una lista vacía tampoco" {
		ControlParental.faltaElPinDelPrincipal(emptyList()) shouldBe false
	}

	"crear un infantil pide antes el PIN si el principal no lo tiene" {
		val lista = listOf(perfil("p1", principal = true))
		ControlParental.crearInfantilPideElPin(lista) shouldBe true
	}

	"y no lo pide si ya lo tiene" {
		val lista = listOf(perfil("p1", principal = true, tienePin = true))
		ControlParental.crearInfantilPideElPin(lista) shouldBe false
	}

	// Que ya haya un infantil no cambia nada: lo que decide es el principal.
	"con otro infantil ya creado, sigue pidiéndolo" {
		val lista = listOf(perfil("p1", principal = true), perfil("p2", infantil = true))
		ControlParental.crearInfantilPideElPin(lista) shouldBe true
	}

	"quitar el PIN del principal no se ofrece mientras haya un infantil" {
		val lista = listOf(
			perfil("p1", principal = true, tienePin = true),
			perfil("p2", infantil = true),
		)
		ControlParental.sePuedeQuitarElPinDelPrincipal(lista) shouldBe false
	}

	"sin infantiles, quitarlo es cosa suya" {
		val lista = listOf(perfil("p1", principal = true, tienePin = true), perfil("p2"))
		ControlParental.sePuedeQuitarElPinDelPrincipal(lista) shouldBe true
	}
})
