package livetv

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.auth.model.SessionFailure
import org.jellyfin.androidtv.ui.livetv.Decision
import org.jellyfin.androidtv.ui.livetv.decidir
import org.jellyfin.androidtv.ui.livetv.proximaComprobacionMs
import org.jellyfin.livetv.LiveTuning

/**
 * Cada cuánto se le pregunta al Jellyfin del ISP si el contrato sigue vivo.
 *
 * **Estaba dentro de `preguntar()` y no se podía ejercitar sin un servidor**,
 * que es justo la forma en que un número así se desvía sin que nadie lo note.
 * Lo que decide no es cosmético: es cuánto tarda en cerrarse la app de un
 * abonado suspendido, y cuántas peticiones hace una caja que lleva días
 * encendida.
 */
class CadenciaDeVigilanciaTest : FunSpec({
	val ahora = 1_000_000L

	test("con el contrato vivo se espera el cuarto de hora entero") {
		proximaComprobacionMs(Decision.ABRIR, ahora) shouldBe
			ahora + LiveTuning.VIGILAR_SUSPENSION_CADA_MS
	}

	test("si el servidor no contestó se reintenta al minuto, no al cuarto de hora") {
		// Una caja que arranca antes que su router no puede quedarse quince
		// minutos sin saber si el contrato vive.
		proximaComprobacionMs(Decision.REINTENTAR_PRONTO, ahora) shouldBe
			ahora + LiveTuning.VIGILAR_SUSPENSION_REINTENTO_MS
	}

	test("el reintento rápido es de verdad más rápido") {
		proximaComprobacionMs(Decision.REINTENTAR_PRONTO, ahora) shouldBe
			(proximaComprobacionMs(Decision.ABRIR, ahora) -
				LiveTuning.VIGILAR_SUSPENSION_CADA_MS +
				LiveTuning.VIGILAR_SUSPENSION_REINTENTO_MS)
	}

	test("estando ya cerrada se sigue preguntando, que es como se reabre sola") {
		// Si al cerrarse dejara de preguntar, reactivar a un abonado exigiría
		// que reiniciara la caja. Medido el 25-dic: entra sola a los 9 s.
		proximaComprobacionMs(Decision.CERRAR, ahora) shouldBe
			ahora + LiveTuning.VIGILAR_SUSPENSION_CADA_MS
	}

	test("una tanda de «no contesta», por larga que sea, nunca cierra la app") {
		// El caso que importa: un corte de red de horas no puede comportarse
		// como una suspensión. Se recorre la máquina de verdad, no una copia.
		val cerradas = (1..500).count {
			decidir(SessionFailure.UNREACHABLE) == Decision.CERRAR
		}
		cerradas shouldBe 0
	}

	test("una credencial inválida repetida tampoco cierra") {
		val cerradas = (1..500).count {
			decidir(SessionFailure.INVALID) == Decision.CERRAR
		}
		cerradas shouldBe 0
	}
})
