package org.jellyfin.livetv.config

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

/**
 * Qué apertura se guarda, y bajo qué clave.
 *
 * **Existe porque la decisión estaba escrita dos veces y sólo se ejecutaba una.**
 * Hasta el 29-dic, las piezas de apertura sólo se guardaban por el camino de la
 * consulta por IP, dentro de `StartupActivity`. El abonado que entra con el
 * código de su proveedor —el caso de un site cuya IP pública no está registrada—
 * no guardaba nunca nada, así que veía Palomera en cada arranque aunque su ISP
 * tuviera logo. La decisión vive aquí para que los dos caminos la compartan y
 * **den la misma clave**: si no coinciden, lo guardado por uno no lo encuentra
 * el otro y el defecto vuelve sin que nada avise.
 */
class AperturaQueSeGuardaTest : StringSpec({

	fun marca(
		logo: String? = "https://r.mx/l.png",
		simbolo: String? = null,
		nombre: String? = null,
		efecto: EfectoDeApertura = EfectoDeApertura.DESTELLO,
	) = Brand(
		displayName = "FIBRA-MAX",
		accent = 0xFF336699.toInt(),
		logoAperturaUrl = logo,
		simboloAperturaUrl = simbolo,
		nombreAperturaUrl = nombre,
		animacion = efecto,
	)

	"la clave es el host del servidor, igual que la busca el arranque" {
		aperturaQueSeGuarda("http://192.168.1.10:8096", marca())?.clave shouldBe "192.168.1.10"
		aperturaQueSeGuarda("https://tv.miproveedor.mx/jellyfin", marca())?.clave shouldBe
			"tv.miproveedor.mx"
	}

	"sin logo de apertura no hay nada que guardar" {
		aperturaQueSeGuarda("http://192.168.1.10:8096", marca(logo = null)) shouldBe null
	}

	"sin marca tampoco" {
		aperturaQueSeGuarda("http://192.168.1.10:8096", null) shouldBe null
	}

	"una dirección que no se puede leer no inventa clave" {
		aperturaQueSeGuarda("no es una url", marca()) shouldBe null
		aperturaQueSeGuarda(null, marca()) shouldBe null
	}

	"el símbolo y el nombre viajan si vienen, y su ausencia no estorba" {
		val con = aperturaQueSeGuarda(
			"http://192.168.1.10:8096",
			marca(simbolo = "https://r.mx/s.png", nombre = "https://r.mx/n.png"),
		)
		con?.simboloUrl shouldBe "https://r.mx/s.png"
		con?.nombreUrl shouldBe "https://r.mx/n.png"

		val sin = aperturaQueSeGuarda("http://192.168.1.10:8096", marca())
		sin?.simboloUrl shouldBe null
		sin?.nombreUrl shouldBe null
	}

	"se guarda el efecto y el acento, que es la otra mitad" {
		val r = aperturaQueSeGuarda("http://192.168.1.10:8096", marca(efecto = EfectoDeApertura.MONEDA))
		r?.marca shouldBe MarcaEnDisco(EfectoDeApertura.MONEDA, 0xFF336699.toInt())
	}
})
