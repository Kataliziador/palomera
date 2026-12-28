package livetv

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.ui.livetv.MovimientoPorSuspension
import org.jellyfin.androidtv.ui.livetv.movimientoPorSuspension

/**
 * Qué hace la pantalla cuando el contrato cambia de estado.
 *
 * La regla que de verdad se puede romper por descuido es la tercera: el flujo
 * del vigilante entrega su valor actual nada más suscribirse —`false` al abrir
 * la app—, así que tratar ese primer `false` como «acaba de reactivarse»
 * mandaría al inicio a cualquiera que abriese la app en otra pantalla.
 */
class MovimientoPorSuspensionTest : FunSpec({
	test("con el contrato suspendido se descarga lo que suene y se pone el aviso") {
		movimientoPorSuspension(suspendido = true, estuvoSuspendido = false) shouldBe
			MovimientoPorSuspension.AL_AVISO
	}

	test("seguir suspendido no cambia nada: se queda en el aviso") {
		movimientoPorSuspension(suspendido = true, estuvoSuspendido = true) shouldBe
			MovimientoPorSuspension.AL_AVISO
	}

	test("al reactivarse se vuelve al inicio, porque debajo del aviso no queda nada") {
		movimientoPorSuspension(suspendido = false, estuvoSuspendido = true) shouldBe
			MovimientoPorSuspension.DE_VUELTA
	}

	test("abrir la app sin haber estado suspendido no mueve a nadie") {
		movimientoPorSuspension(suspendido = false, estuvoSuspendido = false) shouldBe
			MovimientoPorSuspension.QUIETO
	}

	test("el primer valor del flujo, que siempre es false, no cuenta como reactivación") {
		// Es el caso de arriba dicho con el nombre del fallo que evita: un
		// `StateFlow` entrega su valor actual al suscribirse, y ese primer
		// `false` no es una reactivación de nada.
		val primerValorAlAbrirLaApp = false
		movimientoPorSuspension(primerValorAlAbrirLaApp, estuvoSuspendido = false) shouldBe
			MovimientoPorSuspension.QUIETO
	}
})
