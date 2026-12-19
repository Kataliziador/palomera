package livetv

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.livetv.config.AccesoAlConfig
import org.jellyfin.livetv.config.PantallaDeAcceso
import org.jellyfin.livetv.config.cierraElVod
import org.jellyfin.livetv.config.pantallaPara

/**
 * Qué pantalla sale con cada respuesta del servidor de canales.
 *
 * **Está aquí y no en el módulo por lo mismo que `SuspensionTests`:** lo que se
 * fija es la **tabla de decisiones** —qué cierra la televisión y qué no—, y eso
 * se decide en `app/`, que es quien conoce la sesión y las pantallas.
 *
 * Lo que no puede cambiar por descuido es que **un 401 no cierre las
 * películas**. Es lo único de todo esto que no se nota al probarlo: la TV en
 * vivo se ve cerrada igual en los dos casos, y la diferencia sólo aparece
 * cuando alguien va a Inicio.
 */
class AccesoAlConfigDecideTest : FunSpec({

	test("un 401 cierra la televisión y deja el VOD") {
		pantallaPara(AccesoAlConfig.SESION_NO_VALE) shouldBe PantallaDeAcceso.REACTIVAR
		cierraElVod(AccesoAlConfig.SESION_NO_VALE) shouldBe false
	}

	test("un 403 enseña servicio suspendido, y tampoco toca el VOD") {
		pantallaPara(AccesoAlConfig.SUSPENDIDO) shouldBe PantallaDeAcceso.SUSPENDIDO
		cierraElVod(AccesoAlConfig.SUSPENDIDO) shouldBe false
	}

	test("un 503 no enseña nada: se sigue con lo que había") {
		pantallaPara(AccesoAlConfig.NO_SE_SUPO) shouldBe PantallaDeAcceso.CANALES
		cierraElVod(AccesoAlConfig.NO_SE_SUPO) shouldBe false
	}

	test("un 200 enseña los canales") {
		pantallaPara(AccesoAlConfig.OK) shouldBe PantallaDeAcceso.CANALES
		cierraElVod(AccesoAlConfig.OK) shouldBe false
	}

	test("ninguna respuesta del servidor de canales cierra el VOD") {
		// La regla entera en una línea, por si alguien añade un caso nuevo:
		// el servidor de canales no tiene voz sobre las películas.
		AccesoAlConfig.entries.forEach { cierraElVod(it) shouldBe false }
	}
})
