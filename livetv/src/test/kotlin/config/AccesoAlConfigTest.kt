package org.jellyfin.livetv.config

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

/**
 * Qué significa cada respuesta del servidor de canales al pedir el
 * `config.json` con la cabecera `Authorization`.
 *
 * **Esta tabla es el contrato, no una conveniencia.** `CONFIG_SCHEMA.md` la fija
 * desde el 19-dic, y la leen tres apps: equivocarse aquí no da un fallo visible,
 * da el fallo *equivocado* — y los dos que más cuestan son confundir el 401 con
 * el 403, que manda a pedir un código a quien tiene que pagar, y tratar un 503
 * como un corte, que le apaga la televisión a un abonado que está al día porque
 * un servicio nuestro no contestó.
 */
class AccesoAlConfigTest : StringSpec({

	"200 es la lista del abonado" {
		clasificarAccesoAlConfig(200) shouldBe AccesoAlConfig.OK
	}

	"cualquier 2xx vale igual" {
		clasificarAccesoAlConfig(204) shouldBe AccesoAlConfig.OK
		clasificarAccesoAlConfig(299) shouldBe AccesoAlConfig.OK
	}

	"401 es volver a la pantalla del código" {
		clasificarAccesoAlConfig(401) shouldBe AccesoAlConfig.SESION_NO_VALE
	}

	"403 es servicio suspendido, y no es lo mismo" {
		// Con un 401 la salida del abonado es pedir un código; con un 403 es
		// llamar a pagar. Mandarlo a pedir código cuando debe pagar lo deja
		// dando vueltas.
		clasificarAccesoAlConfig(403) shouldBe AccesoAlConfig.SUSPENDIDO
	}

	"503 es seguir con lo que había" {
		clasificarAccesoAlConfig(503) shouldBe AccesoAlConfig.NO_SE_SUPO
	}

	"un 500 cualquiera tampoco echa a nadie" {
		// Que el servidor se rompa no es que el abonado no tenga derecho.
		clasificarAccesoAlConfig(500) shouldBe AccesoAlConfig.NO_SE_SUPO
		clasificarAccesoAlConfig(502) shouldBe AccesoAlConfig.NO_SE_SUPO
	}

	"un 404 no es una sesión inválida" {
		// La URL mal derivada es un problema de despliegue, no del abonado:
		// no puede mandarlo a activar la caja.
		clasificarAccesoAlConfig(404) shouldBe AccesoAlConfig.NO_SE_SUPO
	}

	"y un 400 tampoco" {
		clasificarAccesoAlConfig(400) shouldBe AccesoAlConfig.NO_SE_SUPO
	}

	// --- la cabecera ---

	"la cabecera lleva el formato de Jellyfin, tal cual" {
		cabeceraDeSesion(token = "abc123", deviceId = "caja-7", cliente = "Palomera",
			aparato = "YDA", version = "1.0.1") shouldBe
			"""MediaBrowser Token="abc123", DeviceId="caja-7", Client="Palomera", """ +
			"""Device="YDA", Version="1.0.1""""
	}

	"sin token no se manda cabecera, porque el contrato la rechazaría" {
		// El panel contesta 401 a una cabecera sin `Token=`. Mandarla a medias
		// convertiría «todavía no hay sesión» en «tu sesión no vale», que echa
		// al abonado de la televisión por un estado transitorio.
		cabeceraDeSesion(token = null, deviceId = "caja-7", cliente = "Palomera",
			aparato = "YDA", version = "1.0.1") shouldBe null
	}

	"un token en blanco cuenta como no tener token" {
		cabeceraDeSesion(token = "   ", deviceId = "caja-7", cliente = "Palomera",
			aparato = "YDA", version = "1.0.1") shouldBe null
	}

	"las comillas del modelo no rompen la cabecera" {
		// El panel lee los campos con `\bCampo="([^"]*)"`, así que una comilla
		// dentro de un valor le cortaría el campo antes de tiempo. Los modelos
		// de caja los escribe el fabricante y no se pueden dar por limpios.
		val h = cabeceraDeSesion(token = "abc", deviceId = "d", cliente = "Palomera",
			aparato = """Caja "Pro" 4K""", version = "1.0.1")
		h!!.contains(""""Pro"""") shouldBe false
		h.contains("""Device="Caja Pro 4K"""") shouldBe true
	}

	"y tampoco las del token, que viene del servidor" {
		val h = cabeceraDeSesion(token = """ab"cd""", deviceId = "d", cliente = "Palomera",
			aparato = "YDA", version = "1.0.1")
		h!!.contains("""Token="abcd"""") shouldBe true
	}

	// --- qué se salta la caché ---
	//
	// **Lo tuve mal y lo encontré probando en la caja**, no leyendo: la
	// condición era «cualquier cosa que no sea 200», que incluye el 503, así
	// que un servidor caído dejaba la sección sin lista en vez de servir la
	// guardada. Es una regresión **incluso con el interruptor apagado**, porque
	// un 500 del servidor de canales ya existía antes de todo esto.

	"un 401 no sirve la caché: sería dar la lista a quien perdió el derecho" {
		saltaLaCache(AccesoAlConfig.SESION_NO_VALE) shouldBe true
	}

	"un 403 tampoco: le escondería al abonado que tiene que pagar" {
		saltaLaCache(AccesoAlConfig.SUSPENDIDO) shouldBe true
	}

	"un 503 SÍ sirve la caché, que es seguir con lo que había" {
		saltaLaCache(AccesoAlConfig.NO_SE_SUPO) shouldBe false
	}

	"y un 200 ni se pregunta" {
		saltaLaCache(AccesoAlConfig.OK) shouldBe false
	}
})
