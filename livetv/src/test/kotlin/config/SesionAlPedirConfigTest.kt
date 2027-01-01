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

	// ## Apagar la lista por abonado: una sola regla para las cuatro apps
	//
	// Corregido el 01-ene. Esta regla vivía dentro de `SitiosConPanel`, que
	// necesita un `Context` y por eso no tenía ninguna prueba, y el documento
	// de contrato describía el **primer contacto** como si fuera el estado
	// estable: su tabla decía que un campo ausente deja la lista común, y lo
	// que hace —aquí y en Roku— es conservar lo aprendido.
	//
	// Se conserva, y no al revés, porque el campo lo emite el servicio en
	// tiempo de ejecución desde algo que ya tiene. Un `config.json` sin él es
	// casi siempre una versión vieja del servicio, no un site que se quedó sin
	// panel; y borrarlo por eso le quitaría la lista de su plan a todos los
	// abonados de ese site mientras alguien redespliega.
	//
	// Para apagarlo de verdad está el `false` explícito, que sí borra.

	"el campo ausente conserva lo que el site ya había declarado" {
		recordarDeclarado(previo = true, llegado = null) shouldBe true
		recordarDeclarado(previo = false, llegado = null) shouldBe false
	}

	"un site que nunca dijo nada sigue sin decir nada" {
		recordarDeclarado(previo = null, llegado = null) shouldBe null
	}

	"el false explícito es como se apaga, y borra lo aprendido" {
		recordarDeclarado(previo = true, llegado = false) shouldBe false
	}

	"el true explícito lo enciende" {
		recordarDeclarado(previo = null, llegado = true) shouldBe true
		recordarDeclarado(previo = false, llegado = true) shouldBe true
	}

	"apagado y nunca declarado acaban en lo mismo: sin cabecera" {
		val apagado = recordarDeclarado(previo = true, llegado = false)
		val nuevo = recordarDeclarado(previo = null, llegado = null)
		seMandaLaSesion(apagado, ModoDeSesion.AUTOMATICO) shouldBe false
		seMandaLaSesion(nuevo, ModoDeSesion.AUTOMATICO) shouldBe false
	}

	"y un site encendido sigue firmando aunque el campo deje de venir" {
		val recordado = recordarDeclarado(previo = true, llegado = null)
		seMandaLaSesion(recordado, ModoDeSesion.AUTOMATICO) shouldBe true
	}
})
