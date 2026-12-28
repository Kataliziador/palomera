package org.jellyfin.livetv.perfiles

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe

class ClaveDePerfilesTest : FunSpec({
	test("dos cuentas del mismo site no comparten clave") {
		val titular = ClaveDePerfiles.de("site-1", "cuenta-A")
		val otra = ClaveDePerfiles.de("site-1", "cuenta-B")
		titular shouldNotBe otra
	}

	test("la misma pareja da siempre la misma clave") {
		ClaveDePerfiles.de("site-1", "cuenta-A") shouldBe ClaveDePerfiles.de("site-1", "cuenta-A")
	}

	test("la misma cuenta en dos sites no comparte clave") {
		ClaveDePerfiles.de("site-1", "cuenta-A") shouldNotBe ClaveDePerfiles.de("site-2", "cuenta-A")
	}

	// Sin separador, («site-1», «0-cuenta») y («site-10», «cuenta») caerían en
	// la misma celda: un abonado leería lo que contestó el panel de otro.
	test("no se confunden dos parejas que concatenadas coincidirían") {
		ClaveDePerfiles.de("site-1", "0cuenta") shouldNotBe ClaveDePerfiles.de("site-10", "cuenta")
	}

	test("sin servidor no hay clave") {
		ClaveDePerfiles.de(null, "cuenta-A").shouldBeNull()
		ClaveDePerfiles.de("  ", "cuenta-A").shouldBeNull()
	}

	// **Sin cuenta tampoco**, y es la mitad que importa: una respuesta que
	// no se sabe de quién es no puede guardarse como si fuera del site.
	test("sin cuenta no hay clave") {
		ClaveDePerfiles.de("site-1", null).shouldBeNull()
		ClaveDePerfiles.de("site-1", "").shouldBeNull()
	}
})
