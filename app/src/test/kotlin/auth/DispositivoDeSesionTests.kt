package org.jellyfin.androidtv.auth

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.serialization.json.Json
import org.jellyfin.androidtv.auth.model.AuthenticationStoreUser
import org.jellyfin.androidtv.auth.model.dispositivoDeQuickConnect
import org.jellyfin.androidtv.auth.model.dispositivoDePerfil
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

	// ## El fallo del 22-dic: el sufijo se aplicaba dos veces
	//
	// `EntradaAPerfil` derivaba el dispositivo del perfil a partir de
	// `sesiones.dispositivo.value`, que **ya es el del perfil** en cuanto se ha
	// entrado a uno. Entrar otra vez al mismo perfil daba `base-p_4-p_4`, o sea
	// un aparato **nuevo** para Jellyfin.
	//
	// Medido ese dia en el Android TV virtual: dos dispositivos `AOSP TV on x86`
	// del mismo perfil con 44 s de diferencia, y el contrato en 5 de 5 teles.
	// Cada vez que el abonado vuelve a su perfil, una tele menos.

	test("el dispositivo de un perfil se deriva de la instalacion, no de la sesion") {
		dispositivoDePerfil(DeviceInfo(id = "caja1", name = "Caja"), "p_4").id shouldBe "caja1--perfil-p_4"
	}

	test("volver al mismo perfil da el mismo dispositivo, no uno nuevo") {
		val instalacion = DeviceInfo(id = "caja1", name = "Caja")
		dispositivoDePerfil(instalacion, "p_4").id shouldBe dispositivoDePerfil(instalacion, "p_4").id
	}

	test("aplicarlo sobre un dispositivo que ya es de perfil no encadena sufijos") {
		val yaDePerfil = dispositivoDePerfil(DeviceInfo(id = "caja1", name = "Caja"), "p_4")
		dispositivoDePerfil(yaDePerfil, "p_4").id shouldBe "caja1--perfil-p_4"
	}

	test("una id de instalacion con guiones no se parte") {
		val conGuiones = DeviceInfo(id = "a1b2-c3d4-e5f6", name = "Caja")
		dispositivoDePerfil(conGuiones, "p_4").id shouldBe "a1b2-c3d4-e5f6--perfil-p_4"
	}

	test("dos perfiles de la misma caja son dos dispositivos") {
		val instalacion = DeviceInfo(id = "caja1", name = "Caja")
		dispositivoDePerfil(instalacion, "p_2").id shouldNotBe dispositivoDePerfil(instalacion, "p_4").id
	}

	test("cambiar de perfil desde otro perfil no arrastra el anterior") {
		val enPeques = dispositivoDePerfil(DeviceInfo(id = "caja1", name = "Caja"), "p_4")
		dispositivoDePerfil(enPeques, "p_2").id shouldBe "caja1--perfil-p_2"
	}
})
