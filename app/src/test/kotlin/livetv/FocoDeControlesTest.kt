package livetv

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.ui.livetv.FocoDeControles

/**
 * La fila real del 01-ene en un canal con un solo audio y sin subtítulos:
 * Audio, Subtítulos, Imagen, Favorito, Volver a sintonizar, Apagar en.
 */
private val CANAL_DE_UNA_PISTA = listOf(false, false, true, true, true, true)

class FocoDeControlesTest : FunSpec({
	test("se entra por el primero que se puede usar, no por el cero") {
		FocoDeControles.primero(CANAL_DE_UNA_PISTA) shouldBe 2
	}

	test("con todos disponibles se entra por el cero") {
		FocoDeControles.primero(List(6) { true }) shouldBe 0
	}

	test("sin ninguno disponible no se entra") {
		FocoDeControles.primero(List(3) { false }) shouldBe null
	}

	test("salta los dos apagados seguidos, no sólo uno") {
		FocoDeControles.siguiente(CANAL_DE_UNA_PISTA, desde = 2, paso = -1) shouldBe null
	}

	test("a la derecha avanza al siguiente disponible") {
		FocoDeControles.siguiente(CANAL_DE_UNA_PISTA, desde = 2, paso = 1) shouldBe 3
	}

	test("en el último de la fila no hay siguiente a la derecha") {
		FocoDeControles.siguiente(CANAL_DE_UNA_PISTA, desde = 5, paso = 1) shouldBe null
	}

	test("con un hueco en medio lo salta y sigue") {
		FocoDeControles.siguiente(listOf(true, false, true), desde = 0, paso = 1) shouldBe 2
	}

	test("no da la vuelta: desde el primero a la izquierda no hay nada") {
		FocoDeControles.siguiente(List(4) { true }, desde = 0, paso = -1) shouldBe null
	}
})
