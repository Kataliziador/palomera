package org.jellyfin.livetv.config

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

/**
 * La apertura cuando **no hay ISP**, y la firma.
 *
 * Decisión de Edgar del 29-dic: una caja cuyo abonado entró con código —o cuya
 * IP no está registrada— veía el logo de Palomera **quieto**, para siempre, aunque
 * su ISP tuviera logo y efecto. Que la marca neutra no se mueva no es neutralidad:
 * es la apertura que más veces se ve en una instalación nueva.
 *
 * Y la firma «Con tecnología de Palomera» se va con ella, porque bajo el logo de
 * Palomera diría dos veces lo mismo.
 */
class AperturaDePalomeraTest : StringSpec({

	"sin ISP, Palomera se anima con destello" {
		efectoQueToca(LoQueSePinta.PALOMERA, EfectoDeApertura.NINGUNA) shouldBe
			EfectoDeApertura.DESTELLO
	}

	"sin ISP, el efecto que trajera el ISP no manda: no hay ISP" {
		efectoQueToca(LoQueSePinta.PALOMERA, EfectoDeApertura.MONEDA) shouldBe
			EfectoDeApertura.DESTELLO
	}

	"con ISP, manda el suyo" {
		efectoQueToca(LoQueSePinta.MARCA_DEL_ISP, EfectoDeApertura.ORBITA) shouldBe
			EfectoDeApertura.ORBITA
	}

	"con ISP y sin efecto declarado, se queda quieto como hasta hoy" {
		efectoQueToca(LoQueSePinta.MARCA_DEL_ISP, EfectoDeApertura.NINGUNA) shouldBe
			EfectoDeApertura.NINGUNA
	}

	"el fondo no anima nada" {
		efectoQueToca(LoQueSePinta.FONDO, EfectoDeApertura.DESTELLO) shouldBe
			EfectoDeApertura.NINGUNA
	}

	"la firma sólo tiene sentido bajo la marca del ISP" {
		hayFirma(LoQueSePinta.MARCA_DEL_ISP) shouldBe true
		hayFirma(LoQueSePinta.PALOMERA) shouldBe false
		hayFirma(LoQueSePinta.FONDO) shouldBe false
	}
})
