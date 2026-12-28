package perfiles

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.livetv.perfiles.ElectorDeCuentas

/**
 * La regla que decide si la pantalla de cuentas de Jellyfin sobra.
 *
 * Importa en los dos sentidos: **saltar de menos** deja al abonado con dos
 * pantallas seguidas tituladas «¿Quién está viendo?», que es el defecto que
 * esto arregla; **saltar de más** le quita la única forma de elegir otra
 * cuenta en un site donde hay varias de verdad.
 */
class ElectorDeCuentasTest : StringSpec({

	"con perfiles y una sola cuenta, la pantalla sobra" {
		ElectorDeCuentas.seSalta(cuentas = 1, sitioConPerfiles = true, yaSalto = false) shouldBe true
	}

	"con perfiles pero varias cuentas, se queda" {
		// Hay una elección de verdad que hacer, y es anterior a la de perfil.
		ElectorDeCuentas.seSalta(cuentas = 2, sitioConPerfiles = true, yaSalto = false) shouldBe false
		ElectorDeCuentas.seSalta(cuentas = 7, sitioConPerfiles = true, yaSalto = false) shouldBe false
	}

	"sin perfiles, se queda aunque haya una sola cuenta" {
		// «Sin perfiles sigue como hoy»: es la mitad de la regla que protege
		// a los sites que no tienen panel, que son la mayoría durante meses.
		ElectorDeCuentas.seSalta(cuentas = 1, sitioConPerfiles = false, yaSalto = false) shouldBe false
	}

	"sin cuentas no se salta: no hay a dónde entrar" {
		// Ese caso ya lo lleva la regla de la lista vacía, que manda al
		// código de activación. Aquí saltar no significaría nada.
		ElectorDeCuentas.seSalta(cuentas = 0, sitioConPerfiles = true, yaSalto = false) shouldBe false
		ElectorDeCuentas.seSalta(cuentas = 0, sitioConPerfiles = false, yaSalto = false) shouldBe false
	}

	"no se salta dos veces" {
		// El flujo de cuentas vuelve a emitir, así que sin esta guarda el
		// salto se dispararía otra vez sobre sí mismo.
		ElectorDeCuentas.seSalta(cuentas = 1, sitioConPerfiles = true, yaSalto = true) shouldBe false
	}

	"un número de cuentas imposible no salta" {
		// Defensa, no caso real: si algo contara mal, el daño de no saltar
		// es una pantalla de más; el de saltar, entrar en una cuenta que no
		// se eligió.
		ElectorDeCuentas.seSalta(cuentas = -1, sitioConPerfiles = true, yaSalto = false) shouldBe false
	}
})
