package auth

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.auth.model.FALLOS_SEGUIDOS_TOLERADOS
import org.jellyfin.androidtv.auth.model.SondeoDelCodigo
import org.jellyfin.androidtv.auth.model.elCodigoSigueEnPantalla
import org.jellyfin.androidtv.auth.model.seguirSondeando
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.api.client.exception.TimeoutException

/**
 * Si el sondeo del código de activación sigue vivo tras un fallo.
 *
 * **El defecto que fija esta prueba** (medido el 19-dic en la Skyworth contra el
 * site de la oficina, tres arranques seguidos): el bucle hacía `break` ante
 * *cualquier* `ApiClientException`, así que **un solo fallo de conexión mataba
 * la pantalla del código para siempre** y la caja caía al formulario de
 * contraseña a los ~15 s. Red medida sana —60 pings, 0 % de pérdida, 0,68 ms de
 * media— y el mismo sondeo desde el servidor, 6 de 6 en HTTP 200.
 *
 * Es el mismo defecto que arregló [asSessionFailure] el 28-oct, por la misma
 * puerta: el SDK convierte `ConnectException`, `InterruptedIOException` y
 * `UnknownHostException` **las tres** en [TimeoutException], así que «no llegó
 * una petición» era indistinguible de «Quick Connect no existe aquí».
 */
class SondeoDelCodigoTest : FunSpec({

	test("un fallo de conexión no mata el sondeo: se reintenta") {
		seguirSondeando(TimeoutException("Connection failed", null), fallosSeguidos = 1) shouldBe true
	}

	test("aguanta varios seguidos, porque un bache dura más de una petición") {
		seguirSondeando(TimeoutException("Connection failed", null), fallosSeguidos = 2) shouldBe true
	}

	test("pero no para siempre: al pasarse el tope, se rinde") {
		// Sin tope, una caja sin red se quedaría sondeando un código muerto y
		// enseñando al abonado unos dígitos que ya no sirven.
		seguirSondeando(
			TimeoutException("Connection failed", null),
			fallosSeguidos = FALLOS_SEGUIDOS_TOLERADOS + 1,
		) shouldBe false
	}

	test("un 404 se rinde a la primera: el secreto ya no existe") {
		// Esto no es un bache: el servidor dice que ese código se consumió o
		// caducó. Reintentarlo sería sondear algo que no va a volver.
		seguirSondeando(InvalidStatusException(404, null), fallosSeguidos = 1) shouldBe false
	}

	test("un 401 tampoco se reintenta") {
		seguirSondeando(InvalidStatusException(401, null), fallosSeguidos = 1) shouldBe false
	}

	test("ni un 500, aunque sea del servidor") {
		// Podría discutirse, y se decide que no: un servidor roto que contesta
		// es distinto de uno que no contesta, y aquí lo que importa es no dejar
		// al abonado mirando un código que nadie va a poder autorizar.
		seguirSondeando(InvalidStatusException(500, null), fallosSeguidos = 1) shouldBe false
	}

	test("el tope es mayor que uno, que es justo lo que estaba mal") {
		// La prueba que habría fallado antes del arreglo, escrita como tal: con
		// el código viejo el primer fallo rompía el bucle, o sea un tope de cero.
		FALLOS_SEGUIDOS_TOLERADOS shouldBe 3
	}

	// --- el bucle, que es donde estaba el defecto ---
	//
	// Las pruebas de arriba miran la decisión; éstas miran la **secuencia**, que
	// es lo que se midió en la caja. Sin el arreglo, la primera de ellas falla:
	// con `break` al primer fallo, el código desaparecía de la pantalla.

	test("la secuencia medida en la Skyworth: dos sondeos bien y el tercero falla") {
		// 22:11:52 Initiate · :57 ok · :02 ok · :07 ConnectException
		val medida = listOf(
			SondeoDelCodigo.Vivo,
			SondeoDelCodigo.Vivo,
			SondeoDelCodigo.Fallido(TimeoutException("Connection failed", null)),
		)
		elCodigoSigueEnPantalla(medida) shouldBe true
	}

	test("un bache largo tampoco lo tira, mientras no pase del tope") {
		val baches = List(FALLOS_SEGUIDOS_TOLERADOS) {
			SondeoDelCodigo.Fallido(TimeoutException("Connection failed", null))
		}
		elCodigoSigueEnPantalla(baches) shouldBe true
	}

	test("pero una caja sin red acaba rindiéndose") {
		val sinRed = List(FALLOS_SEGUIDOS_TOLERADOS + 1) {
			SondeoDelCodigo.Fallido(TimeoutException("Connection failed", null))
		}
		elCodigoSigueEnPantalla(sinRed) shouldBe false
	}

	test("un sondeo bueno borra la cuenta, porque el bache pasó") {
		// Importa: sin reinicio, tres baches sueltos a lo largo de media hora
		// acabarían tirando una pantalla que funciona perfectamente.
		val f = SondeoDelCodigo.Fallido(TimeoutException("Connection failed", null))
		elCodigoSigueEnPantalla(listOf(f, f, SondeoDelCodigo.Vivo, f, f)) shouldBe true
	}

	test("y un 404 lo tira aunque sea el primero") {
		elCodigoSigueEnPantalla(
			listOf(SondeoDelCodigo.Vivo, SondeoDelCodigo.Fallido(InvalidStatusException(404, null))),
		) shouldBe false
	}
})
