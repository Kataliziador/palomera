package livetv

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.ui.livetv.FlechaG1
import org.jellyfin.androidtv.ui.livetv.FocoG1
import org.jellyfin.androidtv.ui.livetv.MovimientoEnG1
import org.jellyfin.androidtv.ui.livetv.ZonaG1

/**
 * Por dónde va el foco en la pantalla G1.
 *
 * **Por qué esto es una función pura con pruebas y no unos `onKeyEvent`
 * repartidos por el árbol de Compose.** La pantalla tiene cuatro zonas —los
 * grupos, las dos columnas de canales y la guía del canal— y las flechas no
 * hacen lo mismo en cada una: la derecha cambia de columna en una y entra a la
 * guía en la siguiente; la arriba cambia de canal en medio de la lista y salta
 * a los grupos en el primero. Son reglas que se contradicen con facilidad, y un
 * foco que se va a donde no debe en una tele se nota a la primera y no se
 * depura: lo que se ve es un mando que no responde.
 *
 * Es la lección del foco del inicio del 29-dic, donde preguntar por el foco
 * desde fuera de Compose daba un resultado indistinguible entre dos casos
 * distintos. Aquí la decisión se toma antes de tocar Compose y se puede
 * ejercitar sin tele.
 */
class MovimientoEnG1Test : FunSpec({

	// Un grupo de 17, que es el tamaño que Edgar pidió probar: la columna
	// izquierda lleva 9 y la derecha 8.
	val n = 17

	test("la columna izquierda lleva la mitad de arriba, redondeando hacia ella") {
		MovimientoEnG1.columnaDe(0, n) shouldBe 0
		MovimientoEnG1.columnaDe(8, n) shouldBe 0
		MovimientoEnG1.columnaDe(9, n) shouldBe 1
		MovimientoEnG1.columnaDe(16, n) shouldBe 1
	}

	test("la fila se cuenta dentro de su columna") {
		MovimientoEnG1.filaDe(0, n) shouldBe 0
		MovimientoEnG1.filaDe(8, n) shouldBe 8
		MovimientoEnG1.filaDe(9, n) shouldBe 0
		MovimientoEnG1.filaDe(16, n) shouldBe 7
	}

	test("un grupo de un solo canal cabe entero en la columna izquierda") {
		MovimientoEnG1.columnaDe(0, 1) shouldBe 0
	}

	// --- dentro de la lista --------------------------------------------------

	fun enLista(canal: Int) = FocoG1(ZonaG1.LISTA, canal = canal)

	test("abajo pasa al canal siguiente") {
		MovimientoEnG1.mover(enLista(3), FlechaG1.ABAJO, n, 9) shouldBe enLista(4)
	}

	test("abajo en el último de la columna izquierda no salta a la derecha") {
		// Se queda, y es una decisión: con 9 y 8, bajar desde el 9º mandaría el
		// foco de un salto al otro lado de la pantalla. La columna derecha se
		// alcanza con la flecha derecha, que es lo que el dibujo dice.
		MovimientoEnG1.mover(enLista(8), FlechaG1.ABAJO, n, 9) shouldBe null
	}

	test("abajo en el último de todo no se sale de la lista") {
		MovimientoEnG1.mover(enLista(16), FlechaG1.ABAJO, n, 9) shouldBe null
	}

	test("arriba pasa al canal anterior") {
		MovimientoEnG1.mover(enLista(4), FlechaG1.ARRIBA, n, 9) shouldBe enLista(3)
	}

	test("arriba desde el primer canal de cualquier columna sube a los grupos") {
		MovimientoEnG1.mover(enLista(0), FlechaG1.ARRIBA, n, 9)?.zona shouldBe ZonaG1.GRUPOS
		MovimientoEnG1.mover(enLista(9), FlechaG1.ARRIBA, n, 9)?.zona shouldBe ZonaG1.GRUPOS
	}

	test("al subir a los grupos se recuerda desde qué canal se subió") {
		// Para que bajar vuelva donde estaba y no al primero del grupo.
		MovimientoEnG1.mover(enLista(9), FlechaG1.ARRIBA, n, 9)?.canal shouldBe 9
	}

	test("derecha pasa a la columna de al lado, a la misma altura") {
		MovimientoEnG1.mover(enLista(2), FlechaG1.DERECHA, n, 9) shouldBe enLista(11)
	}

	test("derecha hacia una columna más corta aterriza en su último canal") {
		// Fila 8 de la izquierda (el canal 9º) no tiene pareja: la derecha solo
		// tiene 8 filas. Sin esto, el foco se iría a un canal que no existe.
		MovimientoEnG1.mover(enLista(8), FlechaG1.DERECHA, n, 9) shouldBe enLista(16)
	}

	test("derecha desde la columna derecha entra a la guía") {
		MovimientoEnG1.mover(enLista(11), FlechaG1.DERECHA, n, 9) shouldBe
			FocoG1(ZonaG1.GUIA, canal = 11, programa = 0)
	}

	test("a un canal sin programación no se le puede entrar a la guía") {
		MovimientoEnG1.mover(enLista(11), FlechaG1.DERECHA, n, nProgramas = 0) shouldBe null
	}

	test("izquierda desde la columna derecha vuelve a la izquierda") {
		MovimientoEnG1.mover(enLista(11), FlechaG1.IZQUIERDA, n, 9) shouldBe enLista(2)
	}

	test("izquierda desde la columna izquierda no la atiende esta pantalla") {
		// Devuelve null para que la atienda quien sepa: el sistema, que la usa
		// para salir de la sección.
		MovimientoEnG1.mover(enLista(2), FlechaG1.IZQUIERDA, n, 9) shouldBe null
	}

	// --- en los grupos -------------------------------------------------------

	test("abajo desde los grupos vuelve al canal del que se subió") {
		val enGrupos = FocoG1(ZonaG1.GRUPOS, canal = 9)

		MovimientoEnG1.mover(enGrupos, FlechaG1.ABAJO, n, 9) shouldBe enLista(9)
	}

	test("si el grupo cambió mientras se estaba arriba, se baja al primero") {
		// El canal recordado era el 9 y el grupo nuevo solo tiene 4: bajar ahí
		// sería bajar a un canal que no existe.
		val enGrupos = FocoG1(ZonaG1.GRUPOS, canal = 9)

		MovimientoEnG1.mover(enGrupos, FlechaG1.ABAJO, nCanales = 4, nProgramas = 9) shouldBe
			FocoG1(ZonaG1.LISTA, canal = 0)
	}

	test("las flechas de lado dentro de los grupos las atiende el carril") {
		// El carril es una fila de Compose y sabe moverse sola; esta función no
		// tiene por qué saber cuántos grupos hay.
		MovimientoEnG1.mover(FocoG1(ZonaG1.GRUPOS), FlechaG1.IZQUIERDA, n, 9) shouldBe null
		MovimientoEnG1.mover(FocoG1(ZonaG1.GRUPOS), FlechaG1.DERECHA, n, 9) shouldBe null
	}

	test("arriba desde los grupos sale hacia la barra de la app") {
		MovimientoEnG1.mover(FocoG1(ZonaG1.GRUPOS), FlechaG1.ARRIBA, n, 9) shouldBe null
	}

	// --- en la guía ----------------------------------------------------------

	fun enGuia(canal: Int, programa: Int) = FocoG1(ZonaG1.GUIA, canal, programa)

	test("abajo y arriba recorren los programas") {
		MovimientoEnG1.mover(enGuia(11, 0), FlechaG1.ABAJO, n, 9) shouldBe enGuia(11, 1)
		MovimientoEnG1.mover(enGuia(11, 5), FlechaG1.ARRIBA, n, 9) shouldBe enGuia(11, 4)
	}

	test("la guía no se desborda por ningún extremo") {
		MovimientoEnG1.mover(enGuia(11, 8), FlechaG1.ABAJO, n, nProgramas = 9) shouldBe null
		MovimientoEnG1.mover(enGuia(11, 0), FlechaG1.ARRIBA, n, 9) shouldBe null
	}

	test("izquierda sale de la guía al canal del que se entró") {
		MovimientoEnG1.mover(enGuia(11, 4), FlechaG1.IZQUIERDA, n, 9) shouldBe enLista(11)
	}

	test("derecha dentro de la guía no lleva a ninguna parte") {
		MovimientoEnG1.mover(enGuia(11, 4), FlechaG1.DERECHA, n, 9) shouldBe null
	}

	// --- el canal que se le pone al reproductor -------------------------------

	test("el reproductor sigue al canal enfocado estando en la lista o en la guía") {
		MovimientoEnG1.canalQueSeVe(enLista(7)) shouldBe 7
		MovimientoEnG1.canalQueSeVe(enGuia(7, 3)) shouldBe 7
	}

	test("en los grupos el reproductor se queda con el canal de antes") {
		// Subir a cambiar de grupo no debe apagar la imagen de lo que se estaba
		// viendo: el abonado está mirando esa esquina.
		MovimientoEnG1.canalQueSeVe(FocoG1(ZonaG1.GRUPOS, canal = 7)) shouldBe 7
	}
})
