package org.jellyfin.androidtv.auth

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.serialization.json.Json
import org.jellyfin.androidtv.auth.model.AuthenticationStoreUser
import org.jellyfin.androidtv.auth.model.dispositivoDeQuickConnect
import org.jellyfin.androidtv.auth.model.dispositivoDeSesion
import org.jellyfin.androidtv.util.sdk.forUser
import org.jellyfin.sdk.model.DeviceInfo
import java.util.UUID

/**
 * Con qué `DeviceId` habla la caja con Jellyfin después de entrar.
 *
 * ## El fallo que arregla (medido el 05-dic)
 *
 * Al entrar por código, la caja se autenticaba con el id **base** del aparato,
 * y luego hablaba con el id **por usuario** ([forUser]). Jellyfin vio dos
 * aparatos y abrió dos sesiones: la Skyworth con el rc.7 ocupaba **dos** de
 * las teles de `MaxActiveSessions`, y con la Samsung la cuenta de 2 quedó
 * llena — `POST /QuickConnect/Authorize` contestó 403 a una tele nueva.
 *
 * La regla: la sesión usa el id **con el que se sacó el token**, guardado con
 * la cuenta. Sin él (cuentas guardadas antes de esto), el de siempre.
 *
 * Con Quick Connect, el token lo crea Jellyfin **al autorizar el código**, con
 * el `DeviceId` de la petición `Initiate` (medido el 05-dic con el rc.8: el
 * primer intento guardó el de la llamada de autenticación y siguieron saliendo
 * dos aparatos). Ese es el que manda.
 */
class DispositivoDeSesionTests : FunSpec({
	val base = DeviceInfo(id = "caja-base", name = "4K Google TV Box")
	val usuario = UUID.fromString("ff560289-b029-4008-b537-f812f7444ccc")

	test("con el id guardado, la sesión habla con el mismo con el que se autenticó") {
		val d = dispositivoDeSesion(base, usuario, guardado = "caja-base")
		d.id shouldBe "caja-base"
		d.name shouldBe "4K Google TV Box"
	}

	test("sin id guardado, el de antes: por usuario") {
		dispositivoDeSesion(base, usuario, guardado = null).id shouldBe base.forUser(usuario).id
	}

	test("un id guardado vacío cuenta como ninguno") {
		dispositivoDeSesion(base, usuario, guardado = "").id shouldBe base.forUser(usuario).id
	}

	test("el id por nombre y el id por usuario no coinciden: por eso hay que guardarlo") {
		base.forUser("prueba.api.oficina").id shouldNotBe base.forUser(usuario).id
	}

	test("Quick Connect: el id es el de la petición que pidió el código") {
		val inicio = base.forUser(UUID.randomUUID())
		dispositivoDeQuickConnect(base, inicio.id).id shouldBe inicio.id
		dispositivoDeQuickConnect(base, inicio.id).name shouldBe "4K Google TV Box"
	}

	test("Quick Connect sin id de inicio: el base, como antes") {
		dispositivoDeQuickConnect(base, null).id shouldBe "caja-base"
	}

	test("una cuenta guardada antes de esto se sigue leyendo, sin id") {
		val viejo = """{"name":"maria","last_used":1,"access_token":"t"}"""
		Json.decodeFromString<AuthenticationStoreUser>(viejo).deviceId shouldBe null
	}

	test("el id se guarda y se vuelve a leer") {
		val u = AuthenticationStoreUser(name = "maria", accessToken = "t", deviceId = "caja-base")
		val leido = Json.decodeFromString<AuthenticationStoreUser>(Json.encodeToString(AuthenticationStoreUser.serializer(), u))
		leido.deviceId shouldBe "caja-base"
	}
})
