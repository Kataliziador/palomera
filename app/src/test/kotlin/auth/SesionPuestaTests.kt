package org.jellyfin.androidtv.auth

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.auth.model.SessionFailure
import org.jellyfin.androidtv.auth.model.laSesionYaEsEsa
import org.jellyfin.androidtv.auth.model.sesionQuedoPuesta
import org.jellyfin.androidtv.auth.repository.Session
import java.util.UUID
import org.jellyfin.androidtv.auth.repository.SessionOutcome

/**
 * La tabla de «¿quedó puesta la sesión?», que es lo que decide si una entrada
 * se da por hecha o se enseña un error.
 *
 * Existe por el 26-dic: en la Skyworth, elegir Oficina —el perfil cuya sesión
 * ya estaba abierta— enseñaba «No se pudo entrar al perfil. Intenta de nuevo»
 * con el PIN correcto y con el panel contestando 200. Es la ruta más común que
 * hay, porque es la de después de cada arranque en frío.
 */
class SesionPuestaTests : FunSpec({
	test("una sesión cambiada queda puesta") {
		sesionQuedoPuesta(SessionOutcome.Ok) shouldBe true
	}

	// **El defecto del 26-dic.** «Ya estabas en ese usuario» es la entrada
	// hecha, no un fallo: no hay nada que cambiar porque ya está como se pide.
	test("entrar donde ya estabas cuenta como entrada hecha") {
		sesionQuedoPuesta(SessionOutcome.AlreadyCurrent) shouldBe true
	}

	// Y las otras dos causas que antes compartían valor con ésa **siguen
	// siendo fallos**: ahí la sesión de verdad no quedó puesta.
	test("no haber llegado a intentarlo no pone ninguna sesión") {
		sesionQuedoPuesta(SessionOutcome.NotAttempted) shouldBe false
	}

	test("una sesión rechazada no queda puesta, sea cual sea el motivo") {
		SessionFailure.entries.forEach { motivo ->
			sesionQuedoPuesta(SessionOutcome.Rejected(motivo)) shouldBe false
		}
	}

	// --- y si hace falta cambiarla o no ---

	test("otro usuario siempre exige cambiar la sesión") {
		laSesionYaEsEsa(sesion(ANA, "t1"), sesion(BETO, "t2"), BETO) shouldBe false
	}

	test("el mismo usuario con el mismo token ya está puesto") {
		laSesionYaEsEsa(sesion(ANA, "t1"), sesion(ANA, "t1"), ANA) shouldBe true
	}

	// **La segunda mitad del defecto del 26-dic.** Entrar a un perfil saca un
	// token nuevo por Quick Connect; si la sesión no lo adopta por ser el mismo
	// usuario, la caja sigue hablando con el viejo — y el paso que cierra la
	// sesión anterior mata entonces la que está en uso. Se vio en la tele
	// virtual: 401 y la app se cae al lanzador.
	test("el mismo usuario con un token nuevo exige adoptarlo") {
		laSesionYaEsEsa(sesion(ANA, "viejo"), sesion(ANA, "nuevo"), ANA) shouldBe false
	}

	test("sin sesión en marcha no hay nada que dar por puesto") {
		laSesionYaEsEsa(null, sesion(ANA, "t1"), ANA) shouldBe false
	}

	test("sin token guardado tampoco") {
		laSesionYaEsEsa(sesion(ANA, "t1"), null, ANA) shouldBe false
	}
})

private val ANA: UUID = UUID.fromString("00000000-0000-0000-0000-00000000000a")
private val BETO: UUID = UUID.fromString("00000000-0000-0000-0000-00000000000b")

private fun sesion(usuario: UUID, token: String) = Session(
	userId = usuario,
	serverId = UUID.fromString("00000000-0000-0000-0000-0000000000ff"),
	accessToken = token,
)
