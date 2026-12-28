package org.jellyfin.livetv.config

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.livetv.LiveTuning

/**
 * La apertura: el logo de Palomera y, detrás, el del ISP animado.
 *
 * Estas reglas son puras porque el fallo aquí **se paga en el peor sitio**: es
 * la primera pantalla de cada encendido, la ve el abonado todos los días y
 * trabarla deja una caja que parece rota. Equivocarse cuesta en los dos
 * sentidos — no enseñar la marca que el ISP pagó, o retrasar el arranque de
 * ~120 cajas por un PNG que no llegó.
 *
 * El contrato que fijan está en `REGISTRY_SCHEMA.md` §3.
 */
class AperturaTest : StringSpec({

	// ---- el catálogo de efectos es cerrado ----

	"los cinco efectos del catálogo se reconocen" {
		efectoDeApertura("ninguna") shouldBe EfectoDeApertura.NINGUNA
		efectoDeApertura("aparecer") shouldBe EfectoDeApertura.APARECER
		efectoDeApertura("acercar") shouldBe EfectoDeApertura.ACERCAR
		efectoDeApertura("deslizar") shouldBe EfectoDeApertura.DESLIZAR
		efectoDeApertura("pulso") shouldBe EfectoDeApertura.PULSO
	}

	"un efecto que la app no conoce cae al neutro, no rompe la apertura" {
		efectoDeApertura("explotar") shouldBe EfectoDeApertura.NINGUNA
		efectoDeApertura("") shouldBe EfectoDeApertura.NINGUNA
		efectoDeApertura(null) shouldBe EfectoDeApertura.NINGUNA
	}

	"se acepta con espacios y en mayúsculas, que es como lo escribe un humano" {
		efectoDeApertura("  Pulso  ") shouldBe EfectoDeApertura.PULSO
	}

	// ---- los límites del PNG son duros ----

	"un logo dentro de los límites vale" {
		logoDeAperturaValido(bytes = 300_000, ancho = 1280, alto = 720) shouldBe true
	}

	"un logo que pesa de más se descarta" {
		logoDeAperturaValido(bytes = LiveTuning.APERTURA_MAX_BYTES + 1, ancho = 800, alto = 400) shouldBe false
	}

	"un logo más grande que 1280x720 se descarta" {
		logoDeAperturaValido(bytes = 10_000, ancho = 1281, alto = 720) shouldBe false
		logoDeAperturaValido(bytes = 10_000, ancho = 1280, alto = 721) shouldBe false
	}

	"un archivo vacío o sin dimensiones no es un logo" {
		logoDeAperturaValido(bytes = 0, ancho = 1280, alto = 720) shouldBe false
		logoDeAperturaValido(bytes = 10_000, ancho = 0, alto = 0) shouldBe false
	}

	// ---- qué apertura toca ----

	"sin logo del ISP se ve solo Palomera" {
		aperturaQueToca(hayLogoDelIsp = false, suspendido = false) shouldBe Apertura.SOLO_PALOMERA
	}

	"con logo del ISP se ve Palomera y luego el suyo" {
		aperturaQueToca(hayLogoDelIsp = true, suspendido = false) shouldBe Apertura.PALOMERA_Y_ISP
	}

	"un abonado suspendido no espera a la marca: se le avisa cuanto antes" {
		aperturaQueToca(hayLogoDelIsp = true, suspendido = true) shouldBe Apertura.SOLO_PALOMERA
	}

	// ---- cuándo termina ----

	"antes del tope y sin tocar nada, la apertura sigue" {
		aperturaTerminada(transcurridoMs = 1_000, teclaPulsada = false, suspendido = false) shouldBe false
	}

	"al llegar al tope termina sola" {
		aperturaTerminada(
			transcurridoMs = LiveTuning.APERTURA_MAX_MS,
			teclaPulsada = false,
			suspendido = false,
		) shouldBe true
	}

	"cualquier tecla la salta, por pronto que sea" {
		aperturaTerminada(transcurridoMs = 10, teclaPulsada = true, suspendido = false) shouldBe true
	}

	"un 403 la corta aunque nadie toque el mando" {
		aperturaTerminada(transcurridoMs = 10, teclaPulsada = false, suspendido = true) shouldBe true
	}
})
