package org.jellyfin.livetv.epg

import io.kotest.matchers.shouldBe
import io.kotest.core.spec.style.StringSpec
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Lo que la pantalla G1 le pide a la guía: no «ahora y luego», sino **todo lo
 * que le queda al canal**.
 *
 * Es una consulta nueva y no un retoque de [Guia.franja], y conviene decir por
 * qué: la barra del canal enseña dos programas y el panel de G1 enseña nueve o
 * diez con un corte de día en medio. Sacarlos llamando a `franja()` en bucle
 * daría siempre el de ahora, porque `franja()` contesta desde el presente.
 */
class GuiaTest : StringSpec({

	val h = 3_600_000L
	val ahora = 1_700_000_000_000L

	/** Una parrilla de una hora por programa, empezando media hora antes. */
	fun guiaDeUnCanal(cuantos: Int = 6): Guia {
		val inicio = ahora - h / 2
		val lista = (0 until cuantos).map {
			Programa("Programa $it", inicio + it * h, inicio + (it + 1) * h)
		}
		return Guia(mapOf("c1" to lista), interpretadaMs = ahora)
	}

	"devuelve lo que viene después de lo que se está dando" {
		guiaDeUnCanal().loQueSigue("c1", ahora, cuantos = 3).map { it.titulo } shouldBe
			listOf("Programa 1", "Programa 2", "Programa 3")
	}

	"nunca incluye el que se está dando" {
		guiaDeUnCanal().loQueSigue("c1", ahora, cuantos = 9)
			.none { it.titulo == "Programa 0" } shouldBe true
	}

	"respeta cuántos se le piden" {
		guiaDeUnCanal(cuantos = 9).loQueSigue("c1", ahora, cuantos = 2).size shouldBe 2
	}

	"de un canal que no conoce no inventa nada" {
		guiaDeUnCanal().loQueSigue("otro", ahora, cuantos = 9) shouldBe emptyList()
	}

	"pedir cero o menos devuelve vacío" {
		guiaDeUnCanal().loQueSigue("c1", ahora, cuantos = 0) shouldBe emptyList()
		guiaDeUnCanal().loQueSigue("c1", ahora, cuantos = -1) shouldBe emptyList()
	}

	"con un hueco en la parrilla empieza por lo primero que vuelve a empezar" {
		// Nada se está dando: el canal calla hasta dentro de dos horas.
		val lista = listOf(
			Programa("Ya terminó", ahora - 2 * h, ahora - h),
			Programa("Vuelve", ahora + 2 * h, ahora + 3 * h),
			Programa("Y sigue", ahora + 3 * h, ahora + 4 * h),
		)

		Guia(mapOf("c1" to lista), ahora).loQueSigue("c1", ahora, cuantos = 9)
			.map { it.titulo } shouldBe listOf("Vuelve", "Y sigue")
	}

	"no devuelve nada de un canal cuya parrilla ya se acabó" {
		val lista = listOf(Programa("El último", ahora - 2 * h, ahora - h))

		Guia(mapOf("c1" to lista), ahora).loQueSigue("c1", ahora, 9) shouldBe emptyList()
	}

	"el que empieza justo ahora cuenta como actual y no como siguiente" {
		// El borde, y se fija para que las dos consultas no se contradigan:
		// `franja()` considera actual el que cumple inicio <= ahora, así que lo
		// que empieza exactamente ahora es el de ahora.
		val lista = listOf(
			Programa("Empieza ahora", ahora, ahora + h),
			Programa("Después", ahora + h, ahora + 2 * h),
		)
		val g = Guia(mapOf("c1" to lista), ahora)

		g.franja("c1", ahora)?.ahora?.titulo shouldBe "Empieza ahora"
		g.loQueSigue("c1", ahora, 9).map { it.titulo } shouldBe listOf("Después")
	}

	// --- el corte de día -----------------------------------------------------

	val mx = ZoneId.of("America/Mexico_City")
	fun local(a: Int, m: Int, d: Int, hh: Int, mm: Int): Long =
		ZonedDateTime.of(a, m, d, hh, mm, 0, 0, mx).toInstant().toEpochMilli()

	"dos programas de la misma noche no llevan corte de día" {
		hayCambioDeDia(local(2027, 1, 1, 20, 0), local(2027, 1, 1, 21, 0), mx) shouldBe false
	}

	"pasada la medianoche sí lo lleva" {
		hayCambioDeDia(local(2027, 1, 1, 23, 0), local(2027, 1, 2, 1, 0), mx) shouldBe true
	}

	"el corte es por día local y no por veinticuatro horas" {
		// Una hora que cruza la medianoche sí corta; veintitrés que no la
		// cruzan, no. Lo primero es lo que un reloj de «+24 h» erraría.
		hayCambioDeDia(local(2027, 1, 1, 23, 30), local(2027, 1, 2, 0, 30), mx) shouldBe true
		hayCambioDeDia(local(2027, 1, 1, 1, 0), local(2027, 1, 1, 23, 59), mx) shouldBe false
	}
})
