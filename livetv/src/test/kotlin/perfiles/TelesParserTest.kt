package perfiles

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.livetv.perfiles.TelesParser

/**
 * `GET /v1/teles` (§9.bis).
 *
 * **Existe porque §9 pedía algo imposible.** Decía que ante un 409 la app
 * «ofreciera quitar una tele», y no había forma de saber cuáles hay ni de
 * quitar ninguna. Lo encontraron las dos revisiones del 21-dic.
 *
 * Las reglas de descarte son las mismas que en la lista de perfiles: **una
 * entrada mal formada se descarta, no tira la lista**. Perder la pantalla
 * entera porque una caja llegó sin `caja` dejaría al abonado sin la única
 * salida que tiene para su cupo lleno.
 */
class TelesParserTest : StringSpec({

	val delContrato = """
		{
		  "maxTeles": 2,
		  "teles": [
		    { "caja": "b_7f2a", "nombre": "Sala", "ultimaConexion": "2026-12-21T09:40:00Z", "esta": true },
		    { "caja": "b_19c4", "nombre": "Recámara", "ultimaConexion": "2026-11-02T21:05:00Z", "esta": false }
		  ]
		}
	""".trimIndent()

	"lee el ejemplo del contrato" {
		val l = TelesParser.parse(delContrato)
		l.maxTeles shouldBe 2
		l.teles.size shouldBe 2
		l.teles[0].caja shouldBe "b_7f2a"
		l.teles[0].nombre shouldBe "Sala"
		l.teles[0].esta shouldBe true
		l.teles[1].esta shouldBe false
	}

	// **`caja` es lo único obligatorio**: es lo que se manda al quitarla, así
	// que sin ella la entrada no sirve para nada.
	"una tele sin caja se descarta, y las demás se quedan" {
		val l = TelesParser.parse(
			"""{"maxTeles":2,"teles":[{"nombre":"Rota"},{"caja":"b_1","nombre":"Buena"}]}"""
		)
		l.teles.size shouldBe 1
		l.teles[0].caja shouldBe "b_1"
	}

	"una caja repetida se descarta" {
		val l = TelesParser.parse(
			"""{"teles":[{"caja":"b_1"},{"caja":"b_1"}]}"""
		)
		l.teles.size shouldBe 1
	}

	// Sin `nombre` el contrato dice que vale el modelo; aquí se deja nulo y lo
	// resuelve la pantalla, que es quien sabe qué enseñar cuando no hay nada.
	"sin nombre no se inventa uno" {
		TelesParser.parse("""{"teles":[{"caja":"b_1"}]}""").teles[0].nombre shouldBe null
	}

	"sin maxTeles, nulo: medio contador no informa de nada" {
		TelesParser.parse("""{"teles":[{"caja":"b_1"}]}""").maxTeles shouldBe null
	}

	"una lista vacía es una lista vacía, no un error" {
		TelesParser.parse("""{"maxTeles":2,"teles":[]}""").teles.size shouldBe 0
	}

	"sin «teles» tampoco revienta" {
		TelesParser.parse("""{"maxTeles":2}""").teles.size shouldBe 0
	}

	// `esta` marca la caja desde la que se pregunta, y el contrato es tajante:
	// **no se ofrece para quitar**. Es un pie en el que el abonado se dispararía
	// solo, porque se quedaría fuera en el momento en que pulsa.
	"la caja desde la que se pregunta no se puede quitar" {
		val l = TelesParser.parse(delContrato)
		l.quitables.map { it.caja } shouldBe listOf("b_19c4")
	}

	"si el panel no dice cuál es ésta, se pueden quitar todas" {
		val l = TelesParser.parse("""{"teles":[{"caja":"b_1"},{"caja":"b_2"}]}""")
		l.quitables.size shouldBe 2
	}
})
