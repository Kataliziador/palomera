package org.jellyfin.livetv.config

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

class SesionAlPedirConfigTest : StringSpec({

	"un site que no dice nada se comporta como siempre: sin cabecera" {
		seMandaLaSesion(declaradoPorElSite = null, modo = ModoDeSesion.AUTOMATICO) shouldBe false
	}

	"un site que dice que no tiene panel tampoco" {
		seMandaLaSesion(declaradoPorElSite = false, modo = ModoDeSesion.AUTOMATICO) shouldBe false
	}

	"un site que declara panel la recibe, sin que nadie toque la caja" {
		seMandaLaSesion(declaradoPorElSite = true, modo = ModoDeSesion.AUTOMATICO) shouldBe true
	}

	"forzar que sí manda aunque el site no lo haya declarado todavía" {
		seMandaLaSesion(declaradoPorElSite = null, modo = ModoDeSesion.SIEMPRE) shouldBe true
		seMandaLaSesion(declaradoPorElSite = false, modo = ModoDeSesion.SIEMPRE) shouldBe true
	}

	"forzar que no gana al site, que es para lo que existe" {
		seMandaLaSesion(declaradoPorElSite = true, modo = ModoDeSesion.NUNCA) shouldBe false
	}

	// --- lo que se lee del config.json ---

	"el campo ausente se lee como «no se sabe», no como «no»" {
		listaPorAbonadoDe(null) shouldBe null
	}

	"true y false se leen tal cual" {
		listaPorAbonadoDe(true) shouldBe true
		listaPorAbonadoDe(false) shouldBe false
	}

	// --- el modo, leído de lo guardado ---

	"lo guardado antes de que esto existiera se sigue entendiendo" {
		// Hasta el 28-dic el interruptor era un booleano: encendido significaba
		// «manda siempre». Una caja que ya lo tenía puesto no puede cambiar de
		// comportamiento sola.
		modoDeSesionGuardado(texto = null, booleanoViejo = true) shouldBe ModoDeSesion.SIEMPRE
		modoDeSesionGuardado(texto = null, booleanoViejo = false) shouldBe ModoDeSesion.AUTOMATICO
	}

	"el modo nuevo manda sobre el booleano viejo" {
		modoDeSesionGuardado(texto = "nunca", booleanoViejo = true) shouldBe ModoDeSesion.NUNCA
	}

	"un modo que no se entiende cae en automático" {
		modoDeSesionGuardado(texto = "loquesea", booleanoViejo = false) shouldBe ModoDeSesion.AUTOMATICO
	}
})
