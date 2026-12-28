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

	test("con el contrato vivo se espera la cadencia normal entera") {
		proximaComprobacionMs(Decision.ABRIR, ahora) shouldBe
			ahora + LiveTuning.VIGILAR_SUSPENSION_CADA_MS
	}

	test("si el servidor no contestó se reintenta al minuto, no a los cinco") {
		// Una caja que arranca antes que su router no puede quedarse cinco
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

	test("con el aviso puesto se pregunta cada minuto, no cada cinco") {
		// **Es lo que paga la cadencia de cinco minutos.** Si al cerrarse
		// siguiera el ritmo normal, reactivar a un abonado podría tardar cinco
		// minutos con él delante de la pantalla, y ese es justo el momento en
		// que está mirando. Mientras el aviso está puesto se pregunta al
		// minuto, que es la misma escalera que ya usaba el servidor mudo.
		proximaComprobacionMs(Decision.CERRAR, ahora) shouldBe
			ahora + LiveTuning.VIGILAR_SUSPENSION_SUSPENDIDO_MS
	}

	test("preguntar con el aviso puesto es más rápido que con el contrato vivo") {
		// La relación importa más que los números: si alguien sube el minuto
		// por encima de la cadencia normal, reactivar tardaría más que
		// suspender, que es absurdo.
		val cerrada = proximaComprobacionMs(Decision.CERRAR, ahora)
		val viva = proximaComprobacionMs(Decision.ABRIR, ahora)
		(cerrada < viva) shouldBe true
	}

	test("la cadencia normal son cinco minutos, no quince") {
		// Decisión de Edgar del 25-dic. Estaba en quince, y con una película
		// de dos horas eso era un cuarto de hora de servicio regalado.
		LiveTuning.VIGILAR_SUSPENSION_CADA_MS shouldBe 5 * 60 * 1000L
	}

	test("el latido es más fino que el plazo más corto, o los plazos mentirían") {
		// El bucle de `MainActivity` sólo despierta cada latido, así que un
		// plazo de un minuto con un latido de un minuto tardaría hasta dos.
		// Esta prueba existe porque ese error no se ve leyendo el código: los
		// dos números están en archivos distintos.
		val plazoMasCorto = minOf(
			LiveTuning.VIGILAR_SUSPENSION_REINTENTO_MS,
			LiveTuning.VIGILAR_SUSPENSION_SUSPENDIDO_MS,
		)
		(LiveTuning.VIGILAR_SUSPENSION_LATIDO_MS < plazoMasCorto) shouldBe true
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
