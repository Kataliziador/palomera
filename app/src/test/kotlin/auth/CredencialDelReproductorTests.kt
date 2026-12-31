package org.jellyfin.androidtv.auth

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.auth.model.esElMismoSitio

/**
 * A qué peticiones del reproductor se les pone la credencial de la sesión.
 *
 * ## Por qué esto es una función y no un `if` dentro del interceptor
 *
 * Equivocarse cuesta en los dos sentidos, y no igual. **De menos**, una
 * película no abre desde internet: la puerta de la v21 hace `forward_auth`
 * contra `/Users/Me` para todo `/Videos*`, así que una petición sin sesión se
 * queda en 401 aunque el abonado esté al día. **De más**, la credencial de la
 * sesión del abonado viaja a un servidor que no es el suyo: `PlaybackManager`
 * reproduce `source.path` tal cual cuando la fuente es remota, y ese host
 * puede ser cualquiera.
 *
 * Medido el 31-dic en el Android TV virtual, capturando lo que pide el
 * reproductor: la reproducción directa va a
 * `/Videos/<id>/stream?container=…&static=true&…` **sin ninguna credencial**, y
 * el servidor la sirve igual (HTTP 206 pedida sin token). La transcodificada y
 * los subtítulos sí llevan `ApiKey` en la dirección, así que ésos ya pasaban.
 */
class CredencialDelReproductorTests : FunSpec({
	test("el mismo servidor del site: le toca") {
		esElMismoSitio("http://192.168.1.10:8096/Videos/x/stream", "http://192.168.1.10:8096/") shouldBe true
	}

	test("otro host, aunque sea el mismo esquema: no le toca") {
		esElMismoSitio("http://ajeno.example/Videos/x/stream", "http://192.168.1.10:8096/") shouldBe false
	}

	test("un host que se le parece por delante: no le toca") {
		esElMismoSitio("https://tv.miproveedor.mx.ajeno.example/x", "https://tv.miproveedor.mx/") shouldBe false
	}

	test("sin servidor no hay credencial que poner") {
		esElMismoSitio("http://192.168.1.10:8096/Videos/x/stream", null) shouldBe false
	}

	test("el mismo host pero en claro cuando el site es https: no le toca") {
		esElMismoSitio("http://tv.miproveedor.mx/Videos/x", "https://tv.miproveedor.mx/") shouldBe false
	}

	test("el puerto por defecto escrito o no es el mismo puerto") {
		esElMismoSitio("https://tv.miproveedor.mx:443/Videos/x", "https://tv.miproveedor.mx/") shouldBe true
		esElMismoSitio("http://tv.miproveedor.mx/Videos/x", "http://tv.miproveedor.mx:80/") shouldBe true
	}

	test("otro puerto del mismo host es otro servicio") {
		esElMismoSitio("http://192.168.1.10:8097/config.json", "http://192.168.1.10:8096/") shouldBe false
	}

	test("las mayúsculas del host no distinguen") {
		esElMismoSitio("https://TV.MiProveedor.MX/Videos/x", "https://tv.miproveedor.mx/") shouldBe true
	}

	test("una dirección que no se puede leer no recibe credencial") {
		esElMismoSitio("esto no es una url", "https://tv.miproveedor.mx/") shouldBe false
		esElMismoSitio("https://tv.miproveedor.mx/Videos/x", "tampoco") shouldBe false
	}
})
