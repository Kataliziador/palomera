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

	// **El caso de la falla.** El inicio acaba de componerse, las filas todavía
	// no han llegado y no hay nada con el foco: hay que insistir.
	test("sin foco y recién llegado, se pide") {
		hayQuePedirElFoco(algoTieneElFoco = false, transcurridoMs = 0) shouldBe true
	}

	test("sin foco y con las filas tardando, se sigue pidiendo") {
		hayQuePedirElFoco(algoTieneElFoco = false, transcurridoMs = 19_800) shouldBe true
	}

	// **No se le quita el foco a nadie.** Si el abonado se movió a la barra a
	// propósito, devolverle el foco a las filas sería peor que el fallo.
	test("con algo enfocado, no se toca") {
		hayQuePedirElFoco(algoTieneElFoco = true, transcurridoMs = 0) shouldBe false
		hayQuePedirElFoco(algoTieneElFoco = true, transcurridoMs = 19_800) shouldBe false
	}

	// **Y no se insiste para siempre.** Un inicio sin ninguna fila —un abonado
	// sin bibliotecas visibles— no tiene a qué darle el foco, y preguntarlo
	// cada 150 ms hasta que apague la tele no arregla nada.
	test("pasado el tope se deja de pedir") {
		hayQuePedirElFoco(algoTieneElFoco = false, transcurridoMs = FOCO_INICIO_TOPE_MS) shouldBe false
		hayQuePedirElFoco(algoTieneElFoco = false, transcurridoMs = FOCO_INICIO_TOPE_MS + 1) shouldBe false
	}

	// El tope tiene que quedar por encima de lo peor que se ha medido: 19,8 s
	// en la Skyworth. Si alguien lo baja a 15 s, el caso que originó esto
	// volvería y nadie se enteraría hasta verlo en una tele.
	test("el tope cubre la peor carga medida") {
		(FOCO_INICIO_TOPE_MS > 19_800) shouldBe true
	}
})
