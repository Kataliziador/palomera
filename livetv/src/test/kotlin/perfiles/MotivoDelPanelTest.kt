package perfiles

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.livetv.perfiles.MotivoDelPanel

/**
 * El `error` que trae un 409 de las rutas de administrar (§7.bis).
 *
 * **La acción de la app es la misma en los siete** —decir qué pasó y no cambiar
 * nada—, así que esto no decide un camino: decide un texto. Y un texto que
 * miente es lo que §7 de `CLAUDE.md` permite arreglar incluso con la interfaz
 * congelada, porque es lo que el abonado va a creerse.
 */
class MotivoDelPanelTest : StringSpec({

	"lee el motivo de un cuerpo del contrato" {
		MotivoDelPanel.delCuerpo("""{"error":"limiteDePerfiles","maxPerfiles":5}""") shouldBe
			MotivoDelPanel.LIMITE_DE_PERFILES
	}

	"los ocho motivos del contrato se reconocen" {
		val delContrato = mapOf(
			"limiteDePerfiles" to MotivoDelPanel.LIMITE_DE_PERFILES,
			"noSeBorraElPrincipal" to MotivoDelPanel.NO_SE_BORRA_EL_PRINCIPAL,
			"elPrincipalNoEsInfantil" to MotivoDelPanel.EL_PRINCIPAL_NO_ES_INFANTIL,
			"soloElPrincipalAdministra" to MotivoDelPanel.SOLO_EL_PRINCIPAL_ADMINISTRA,
			"nombreNoValido" to MotivoDelPanel.NOMBRE_NO_VALIDO,
			"avatarDesconocido" to MotivoDelPanel.AVATAR_DESCONOCIDO,
			"elPrincipalNecesitaPin" to MotivoDelPanel.EL_PRINCIPAL_NECESITA_PIN,
			// Añadido el 26-dic con §8: un perfil infantil no lleva PIN, y el
			// panel rechaza con 409 el que intente ponérselo.
			"elInfantilNoLlevaPin" to MotivoDelPanel.EL_INFANTIL_NO_LLEVA_PIN,
		)
		delContrato.forEach { (texto, motivo) ->
			MotivoDelPanel.delCuerpo("""{"error":"$texto"}""") shouldBe motivo
		}
	}

	// **Un motivo que la app no conoce no es un fallo de la app**: es un panel
	// más nuevo, que es lo que §10 dice que va a pasar durante meses. Se enseña
	// el mensaje genérico y se sigue.
	"un motivo que no conoce no tira nada" {
		MotivoDelPanel.delCuerpo("""{"error":"algoQueNadieHaEscrito"}""") shouldBe null
	}

	"un cuerpo sin error, vacío o roto da null" {
		MotivoDelPanel.delCuerpo("""{"maxPerfiles":5}""") shouldBe null
		MotivoDelPanel.delCuerpo("") shouldBe null
		MotivoDelPanel.delCuerpo(null) shouldBe null
		MotivoDelPanel.delCuerpo("no es json") shouldBe null
	}

	// El panel puede escribir el JSON con espacios o con comillas simples
	// alrededor de nada: lo que no puede es obligar a la app a adivinar.
	"tolera espacios alrededor de los dos puntos" {
		MotivoDelPanel.delCuerpo("""{ "error" : "nombreNoValido" }""") shouldBe
			MotivoDelPanel.NOMBRE_NO_VALIDO
	}

	// **`error` dentro de otra cosa no cuenta.** Un cuerpo que mencione la
	// palabra en un texto libre no puede cambiar lo que ve el abonado.
	"no confunde un error anidado con el del contrato" {
		MotivoDelPanel.delCuerpo("""{"detalle":{"error":"limiteDePerfiles"}}""") shouldBe null
	}
})
