package org.jellyfin.androidtv.auth

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.auth.model.SessionFailure
import org.jellyfin.androidtv.auth.model.seReintentaLaSesion

/**
 * Si al volver la app al frente hay que reintentar la sesión que el servidor
 * tumbó.
 *
 * **Medido el 28-dic en la Skyworth, y es el fallo que esto cierra.** Android
 * arrancó el proceso de la app **para un broadcast** de WorkManager a las
 * 10:57:56 —la caja se acababa de reiniciar—, `SessionInitializer` restauró la
 * sesión en ese momento, que caía **dentro de una suspensión**, y Jellyfin la
 * rechazó. A las 11:00:04 el contrato se reactivó y **nadie reintentó**:
 * `restoreSession(destroyOnly = false)` sólo corre al arrancar el proceso, y el
 * proceso seguía vivo. Edgar abrió la app a las 11:02 y se encontró la lista de
 * cuentas, con una sola cuenta ajena, sin haber tocado nada.
 *
 * **Las dos equivocaciones cuestan caro y en sentidos contrarios:** no
 * reintentar deja a un abonado al día mirando una pantalla que no entiende, y
 * reintentar de más devolvería a su cuenta a quien acaba de cerrar sesión.
 * Por eso hace falta el motivo y no basta con «no hay sesión».
 */
class ReintentoDeSesionTests : FunSpec({

	test("con la sesión viva no se reintenta nada") {
		seReintentaLaSesion(haySesion = true, ultimoFallo = SessionFailure.SUSPENDED) shouldBe false
	}

	test("sin sesión y sin fallo no se reintenta: eso es haber cerrado sesión") {
		seReintentaLaSesion(haySesion = false, ultimoFallo = null) shouldBe false
	}

	test("un contrato suspendido se reintenta, que es el caso del 28-dic") {
		seReintentaLaSesion(haySesion = false, ultimoFallo = SessionFailure.SUSPENDED) shouldBe true
	}

	test("un servidor que no contestaba se reintenta") {
		seReintentaLaSesion(haySesion = false, ultimoFallo = SessionFailure.UNREACHABLE) shouldBe true
	}

	test("un token que el servidor da por inválido no se reintenta") {
		seReintentaLaSesion(haySesion = false, ultimoFallo = SessionFailure.INVALID) shouldBe false
	}
})
