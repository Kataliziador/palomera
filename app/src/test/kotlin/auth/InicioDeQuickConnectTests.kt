package org.jellyfin.androidtv.auth

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.auth.model.INICIOS_SEGUIDOS_TOLERADOS
import org.jellyfin.androidtv.auth.model.sePuedeReintentarElInicio
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.api.client.exception.TimeoutException

/**
 * Medido el 26-dic en la Skyworth, con Edgar delante y el contrato 2: entre dos
 * intentos de PIN que el panel sí contestó —«te quedan 4» y «te quedan 3»— hubo
 * dos que no llegaron a salir de la caja. El registro:
 *
 * ```
 * 14:14:38 perfiles.accion accion=entrar codigo=422 PIN_INCORRECTO intentos=4
 * 14:14:57 WARN perfiles.cambioNoInicio fallo=sin mensaje
 * 14:15:03 WARN perfiles.cambioNoInicio fallo=sin mensaje
 * 14:15:08 perfiles.accion accion=entrar codigo=422 PIN_INCORRECTO intentos=3
 * ```
 *
 * `cambioNoInicio` es el paso 1 —pedirle a Jellyfin un código de Quick
 * Connect—, o sea **antes de que el PIN se compruebe**. De ahí que el contador
 * fuera de 4 a 3 sin pasar por ninguno intermedio: esos dos intentos no
 * existieron para el panel.
 *
 * Es el defecto del 19-dic por otra puerta, y con la misma regla al lado.
 */
class InicioDeQuickConnectTests : FunSpec({
	test("un fallo de conexión se reintenta") {
		sePuedeReintentarElInicio(TimeoutException("Connection failed"), 1) shouldBe true
	}

	test("aguanta hasta los tolerados y ni uno más") {
		sePuedeReintentarElInicio(TimeoutException(""), INICIOS_SEGUIDOS_TOLERADOS) shouldBe true
		sePuedeReintentarElInicio(TimeoutException(""), INICIOS_SEGUIDOS_TOLERADOS + 1) shouldBe false
	}

	// **Una respuesta con código HTTP se rinde a la primera**: si este servidor
	// no hace Quick Connect, insistir sólo alarga la espera del abonado.
	test("una respuesta del servidor no se reintenta") {
		sePuedeReintentarElInicio(InvalidStatusException(401), 1) shouldBe false
	}

	test("cualquier otro fallo del cliente no se reintenta") {
		sePuedeReintentarElInicio(ApiClientException("otra cosa"), 1) shouldBe false
	}

	// **Lo que no es del SDK tampoco**: un fallo de programación nuestro no se
	// arregla repitiéndolo tres veces.
	test("un fallo que no es del SDK no se reintenta") {
		sePuedeReintentarElInicio(IllegalStateException("bug"), 1) shouldBe false
	}
})
