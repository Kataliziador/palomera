package org.jellyfin.androidtv.livetv

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.ui.livetv.ChannelSection
import org.jellyfin.androidtv.ui.livetv.agruparCanales
import org.jellyfin.androidtv.ui.livetv.elijeCanalInicial
import org.jellyfin.livetv.source.ChannelProfile

/**
 * Qué pasa cuando un canal **deja de estar en la lista** de este abonado.
 *
 * Hasta la lista por abonado eso quería decir «el ISP retiró el canal», que
 * pasa una vez al año. Desde que la lista se filtra por plan pasa **cada vez
 * que a alguien le cambian el paquete**, así que los dos casos que antes eran
 * rarezas —un favorito que ya no se lleva, y el último canal visto que ya no se
 * lleva— se vuelven la rutina.
 *
 * Las dos reglas ya eran correctas al revisarlas el 01-ene; lo que no tenían
 * era prueba, porque vivían dentro de clases que necesitan un `Context`.
 */
class CanalQueSaleDelPlanTest : FunSpec({

	fun canal(id: String, grupo: String? = null) = ChannelProfile(
		id = id,
		name = id,
		url = "http://192.168.1.10:8097/$id/index.m3u8",
		group = grupo,
	)

	context("el último canal visto ya no está en el plan") {
		test("no se queda apuntando a un hueco: cae al canal por defecto") {
			elijeCanalInicial(
				ultimo = "cine",
				porDefecto = "noticias",
				canales = listOf("noticias", "deportes"),
			) shouldBe "noticias"
		}

		test("y si el defecto tampoco está, al primero de los suyos") {
			elijeCanalInicial(
				ultimo = "cine",
				porDefecto = "premium",
				canales = listOf("noticias", "deportes"),
			) shouldBe "noticias"
		}

		test("sin ningún canal no inventa uno") {
			elijeCanalInicial(ultimo = "cine", porDefecto = "cine", canales = emptyList()) shouldBe null
		}

		test("mientras siga en el plan, manda lo que esta persona vio") {
			elijeCanalInicial(
				ultimo = "deportes",
				porDefecto = "noticias",
				canales = listOf("noticias", "deportes"),
			) shouldBe "deportes"
		}
	}

	context("un favorito que ya no está en el plan") {
		test("no deja una ficha rota: simplemente no aparece") {
			val secciones = agruparCanales(
				channels = listOf(canal("noticias"), canal("deportes")),
				groups = emptyList(),
				favorites = setOf("cine", "deportes"),
			)
			val favoritos = secciones.first { it.id == "__favoritos" }
			favoritos.channels.map { it.id } shouldBe listOf("deportes")
		}

		test("si ninguno de sus favoritos sigue en el plan, la fila no se dibuja") {
			val secciones = agruparCanales(
				channels = listOf(canal("noticias")),
				groups = emptyList(),
				favorites = setOf("cine", "premium"),
			)
			secciones.none { it.id == "__favoritos" } shouldBe true
		}

		test("y entonces la única fila vuelve a llamarse «Canales», no «Otros»") {
			val secciones: List<ChannelSection> = agruparCanales(
				channels = listOf(canal("noticias")),
				groups = emptyList(),
				favorites = setOf("cine"),
			)
			secciones.map { it.title } shouldBe listOf("Canales")
		}

		test("el favorito guardado no se borra: si el plan lo recupera, vuelve") {
			val favoritosGuardados = setOf("cine")
			agruparCanales(
				channels = listOf(canal("noticias"), canal("cine")),
				groups = emptyList(),
				favorites = favoritosGuardados,
			).first { it.id == "__favoritos" }.channels.map { it.id } shouldBe listOf("cine")
		}
	}
})
