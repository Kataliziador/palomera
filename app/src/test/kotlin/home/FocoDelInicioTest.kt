package home

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.ui.home.FOCO_INICIO_TOPE_MS
import org.jellyfin.androidtv.ui.home.hayQuePedirElFoco

/**
 * Cuándo el inicio vuelve a pedir el foco para sus filas.
 *
 * La falla que esto cubre dejó el mando muerto 19,5 s en la Skyworth, con
 * `WindowManager` registrando 30 teclas seguidas sin atender. Ver
 * [org.jellyfin.androidtv.ui.home.hayQuePedirElFoco].
 */
class FocoDelInicioTest : FunSpec({

	// **El caso que tumbó el primer arreglo, y por eso va primero.** El
	// contenedor de filas se queda el foco estando vacío: la petición dice que
	// sí, `findFocus()` deja de ser nulo, y la versión anterior paraba aquí.
	// Medido en la tele virtual: una sola vuelta del bucle, `pedir=ok`,
	// `findFocus=VerticalGridView`, cero filas. Hay que seguir pidiendo.
	test("el contenedor vacío tiene el foco: se sigue pidiendo") {
		hayQuePedirElFoco(
			filasPintadas = false,
			laFilaTieneElFoco = true,
			algoFueraTieneElFoco = false,
			transcurridoMs = 0,
		) shouldBe true
	}

	test("nada tiene el foco y no hay filas: se pide") {
		hayQuePedirElFoco(
			filasPintadas = false,
			laFilaTieneElFoco = false,
			algoFueraTieneElFoco = false,
			transcurridoMs = 0,
		) shouldBe true
	}

	// **Aquí sí se para:** hay una fila pintada y la tiene. Una flecha ya
	// mueve la selección, que es lo único que se quería conseguir.
	test("una fila pintada con el foco: se para") {
		hayQuePedirElFoco(
			filasPintadas = true,
			laFilaTieneElFoco = true,
			algoFueraTieneElFoco = false,
			transcurridoMs = 0,
		) shouldBe false
	}

	// Hay filas pero el foco no está en ellas y tampoco fuera: nadie lo tiene,
	// así que se insiste. Es el hueco entre que la fila se pinta y alguien la
	// enfoca.
	test("con filas pintadas pero sin foco en ninguna, se pide") {
		hayQuePedirElFoco(
			filasPintadas = true,
			laFilaTieneElFoco = false,
			algoFueraTieneElFoco = false,
			transcurridoMs = 0,
		) shouldBe true
	}

	// **No se le quita el foco a nadie.** Si el abonado se movió a la barra a
	// propósito, devolvérselo a las filas sería peor que el fallo.
	test("si lo tiene la barra, no se toca") {
		hayQuePedirElFoco(
			filasPintadas = false,
			laFilaTieneElFoco = false,
			algoFueraTieneElFoco = true,
			transcurridoMs = 0,
		) shouldBe false
		hayQuePedirElFoco(
			filasPintadas = true,
			laFilaTieneElFoco = false,
			algoFueraTieneElFoco = true,
			transcurridoMs = 19_800,
		) shouldBe false
	}

	// **Y no se insiste para siempre.** Un inicio sin ninguna fila —un abonado
	// sin bibliotecas visibles— no tiene a qué darle el foco.
	test("pasado el tope se deja de pedir") {
		hayQuePedirElFoco(
			filasPintadas = false,
			laFilaTieneElFoco = true,
			algoFueraTieneElFoco = false,
			transcurridoMs = FOCO_INICIO_TOPE_MS,
		) shouldBe false
		hayQuePedirElFoco(
			filasPintadas = false,
			laFilaTieneElFoco = false,
			algoFueraTieneElFoco = false,
			transcurridoMs = FOCO_INICIO_TOPE_MS + 1,
		) shouldBe false
	}

	// El tope tiene que quedar por encima de lo peor medido en la Skyworth:
	// 19,8 s cargando filas el 29-dic, y 11,2 s de teclas muertas el 30.
	test("el tope cubre lo peor medido") {
		(FOCO_INICIO_TOPE_MS > 19_800) shouldBe true
	}
})
