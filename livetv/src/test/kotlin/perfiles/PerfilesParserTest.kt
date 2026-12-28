package org.jellyfin.livetv.perfiles

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe

/**
 * Lo que `GET /v1/perfiles` puede devolver, y qué hace la app con cada cosa.
 *
 * Las reglas que se fijan aquí son las de `PERFILES_SCHEMA.md` §3, y se prueban
 * por la misma razón que las de `LiberarTele`: equivocarse cuesta en los dos
 * sentidos. **Descartar de más** deja a un abonado sin su perfil; **descartar
 * de menos** mete en «¿Quién está viendo?» una ficha sin nombre o sin id que no
 * lleva a ninguna parte.
 *
 * Y hay un tercer motivo, que es el que decide que esto viva en el módulo y no
 * en la pantalla: sin panel levantado, en la app no hay forma de ejercitar
 * ninguno de estos casos. Aquí se ejercitan los veintiuno en milisegundos, que
 * es exactamente el argumento que cerró el defecto del sondeo del 19-dic.
 */
class PerfilesParserTest : StringSpec({

	val minimo = """{"version":1,"contrato":"c_8f21","perfiles":[{"id":"p_1","nombre":"Edgar"}]}"""

	// ---- lo que se descarta entero -------------------------------------

	"sin «version» se descarta la respuesta entera" {
		rechaza { PerfilesParser.parse("""{"contrato":"c_1","perfiles":[{"id":"p","nombre":"A"}]}""") }
	}

	"sin «contrato» se descarta la respuesta entera" {
		rechaza { PerfilesParser.parse("""{"version":1,"perfiles":[{"id":"p","nombre":"A"}]}""") }
	}

	"sin lista de perfiles se descarta" {
		rechaza { PerfilesParser.parse("""{"version":1,"contrato":"c_1"}""") }
	}

	"con la lista vacía se descarta" {
		rechaza { PerfilesParser.parse("""{"version":1,"contrato":"c_1","perfiles":[]}""") }
	}

	"si no queda ni un perfil válido se descarta" {
		// Dos fichas rotas no son una lista: dejarlas pasar pintaría un
		// «¿Quién está viendo?» sin nadie a quien elegir, que es peor que
		// decir que el servicio no contestó.
		rechaza {
			PerfilesParser.parse(
				"""{"version":1,"contrato":"c_1","perfiles":[{"nombre":"sin id"},{"id":"p_2"}]}"""
			)
		}
	}

	"lo que no es un objeto JSON se descarta" {
		rechaza { PerfilesParser.parse("no soy json") }
	}

	// ---- lo que se descarta solo ---------------------------------------

	"un perfil sin «id» se descarta sin tirar los demás" {
		val lista = PerfilesParser.parse(
			"""
			{"version":1,"contrato":"c_1","perfiles":[
				{"nombre":"fantasma"},
				{"id":"p_2","nombre":"Sofía"}
			]}
			""".trimIndent()
		)
		lista.perfiles.map { it.id } shouldBe listOf("p_2")
	}

	"un perfil sin «nombre» se descarta sin tirar los demás" {
		val lista = PerfilesParser.parse(
			"""
			{"version":1,"contrato":"c_1","perfiles":[
				{"id":"p_1"},
				{"id":"p_2","nombre":"Sofía"}
			]}
			""".trimIndent()
		)
		lista.perfiles.map { it.id } shouldBe listOf("p_2")
	}

	"un «id» repetido se descarta la segunda vez" {
		val lista = PerfilesParser.parse(
			"""
			{"version":1,"contrato":"c_1","perfiles":[
				{"id":"p_1","nombre":"Edgar"},
				{"id":"p_1","nombre":"Edgar otra vez"}
			]}
			""".trimIndent()
		)
		lista.perfiles.size shouldBe 1
		lista.perfiles.single().nombre shouldBe "Edgar"
	}

	"una «avatarUrl» que no es http se tira sola, no el perfil" {
		val lista = PerfilesParser.parse(
			"""
			{"version":1,"contrato":"c_1","perfiles":[
				{"id":"p_1","nombre":"Edgar","avatarUrl":"javascript:alert(1)"}
			]}
			""".trimIndent()
		)
		lista.perfiles.single().nombre shouldBe "Edgar"
		lista.perfiles.single().avatarUrl.shouldBeNull()
	}

	"una «avatarUrl» http se conserva" {
		val lista = PerfilesParser.parse(
			"""
			{"version":1,"contrato":"c_1","perfiles":[
				{"id":"p_1","nombre":"Edgar","avatarUrl":"http://192.0.2.10:8096/Users/4a1/Images/Primary"}
			]}
			""".trimIndent()
		)
		lista.perfiles.single().avatarUrl shouldBe "http://192.0.2.10:8096/Users/4a1/Images/Primary"
	}

	// ---- los valores por defecto, todos restrictivos --------------------

	"sin «maxPerfiles» no se ofrece crear" {
		val lista = PerfilesParser.parse(minimo)
		lista.maxPerfiles shouldBe 1
		lista.puedeCrear shouldBe false
	}

	"con «maxPerfiles» mayor que los que hay sí se ofrece crear" {
		val lista = PerfilesParser.parse(
			"""{"version":1,"contrato":"c_1","maxPerfiles":5,"perfiles":[{"id":"p","nombre":"A"}]}"""
		)
		lista.puedeCrear shouldBe true
	}

	"sin «adultosIncluidos» no hay adultos" {
		PerfilesParser.parse(minimo).adultosIncluidos shouldBe false
	}

	"sin «maxTeles» no se enseña el contador" {
		PerfilesParser.parse(minimo).enseñaContadorDeTeles shouldBe false
	}

	"con «maxTeles» pero sin «telesEnUso» tampoco se enseña el contador" {
		// Medio contador es peor que ninguno: «2 teles» sin decir de cuántas no
		// informa de nada y ocupa sitio en una pantalla que se ve a tres metros.
		val lista = PerfilesParser.parse(
			"""{"version":1,"contrato":"c_1","maxTeles":2,"perfiles":[{"id":"p","nombre":"A"}]}"""
		)
		lista.enseñaContadorDeTeles shouldBe false
	}

	"con los dos sí se enseña el contador" {
		val lista = PerfilesParser.parse(
			"""
			{"version":1,"contrato":"c_1","maxTeles":2,"telesEnUso":1,
			 "perfiles":[{"id":"p","nombre":"A"}]}
			""".trimIndent()
		)
		lista.enseñaContadorDeTeles shouldBe true
	}

	"los booleanos de un perfil caen a falso" {
		val p = PerfilesParser.parse(minimo).perfiles.single()
		p.principal shouldBe false
		p.infantil shouldBe false
		p.tienePin shouldBe false
		p.adultos shouldBe Adultos.OCULTO
	}

	"un valor desconocido de «adultos» cae a oculto" {
		val lista = PerfilesParser.parse(
			"""{"version":1,"contrato":"c_1","perfiles":[{"id":"p","nombre":"A","adultos":"loQueSea"}]}"""
		)
		lista.perfiles.single().adultos shouldBe Adultos.OCULTO
	}

	"los tres valores de «adultos» se leen" {
		val lista = PerfilesParser.parse(
			"""
			{"version":1,"contrato":"c_1","perfiles":[
				{"id":"a","nombre":"A","adultos":"oculto","orden":0},
				{"id":"b","nombre":"B","adultos":"conPin","orden":1},
				{"id":"c","nombre":"C","adultos":"visible","orden":2}
			]}
			""".trimIndent()
		)
		lista.perfiles.map { it.adultos } shouldBe
			listOf(Adultos.OCULTO, Adultos.CON_PIN, Adultos.VISIBLE)
	}

	// ---- el orden -------------------------------------------------------

	"con «orden» manda el orden" {
		val lista = PerfilesParser.parse(
			"""
			{"version":1,"contrato":"c_1","perfiles":[
				{"id":"p_1","nombre":"Zoe","orden":0},
				{"id":"p_2","nombre":"Ana","orden":1}
			]}
			""".trimIndent()
		)
		lista.perfiles.map { it.nombre } shouldBe listOf("Zoe", "Ana")
	}

	"sin «orden» se ordena por nombre" {
		val lista = PerfilesParser.parse(
			"""
			{"version":1,"contrato":"c_1","perfiles":[
				{"id":"p_1","nombre":"Zoe"},
				{"id":"p_2","nombre":"Ana"}
			]}
			""".trimIndent()
		)
		lista.perfiles.map { it.nombre } shouldBe listOf("Ana", "Zoe")
	}

	// ---- convivir con servidores de otra época ---------------------------

	"una «version» más nueva se usa igual" {
		// La APK se actualiza para todos a la vez; los sites, uno a uno. Una app
		// vieja contra un panel nuevo tiene que seguir enseñando perfiles.
		val lista = PerfilesParser.parse(
			"""{"version":99,"contrato":"c_1","perfiles":[{"id":"p","nombre":"A"}]}"""
		)
		lista.version shouldBe 99
		lista.perfiles.size shouldBe 1
	}

	"los campos que no conocemos se ignoran" {
		val lista = PerfilesParser.parse(
			"""
			{"version":1,"contrato":"c_1","algoNuevo":{"a":1},"perfiles":[
				{"id":"p","nombre":"A","tambienNuevo":[1,2]}
			]}
			""".trimIndent()
		)
		lista.perfiles.single().nombre shouldBe "A"
	}

	// ---- las iniciales de respaldo --------------------------------------

	"sin «avatar» quedan las iniciales del nombre" {
		val p = PerfilesParser.parse(minimo).perfiles.single()
		p.avatar.shouldBeNull()
		p.iniciales shouldBe "E"
	}

	"las iniciales toman la primera letra de dos palabras" {
		val lista = PerfilesParser.parse(
			"""{"version":1,"contrato":"c_1","perfiles":[{"id":"p","nombre":"Ana Sofía Pérez"}]}"""
		)
		lista.perfiles.single().iniciales shouldBe "AS"
	}

	"las iniciales de un nombre con acento se conservan" {
		val lista = PerfilesParser.parse(
			"""{"version":1,"contrato":"c_1","perfiles":[{"id":"p","nombre":"Ángel"}]}"""
		)
		lista.perfiles.single().iniciales shouldBe "Á"
	}
})

/**
 * Comprueba que el bloque rechaza la respuesta.
 *
 * No se usa `shouldThrow` de kotest por lo mismo que en `LiveConfigParserTest`:
 * viene compilado para JVM 11 y este proyecto fija 1.8 (CLAUDE.md regla 11).
 */
private fun rechaza(bloque: () -> Unit) {
	val resultado = runCatching(bloque)
	check(resultado.isFailure) { "se esperaba que rechazara la respuesta, y la aceptó" }
	val fallo = resultado.exceptionOrNull()
	check(fallo is PerfilesParser.RespuestaInvalida) {
		"se esperaba RespuestaInvalida, llegó ${fallo!!::class.java.simpleName}: ${fallo.message}"
	}
}
