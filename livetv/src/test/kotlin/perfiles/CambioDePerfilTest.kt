package org.jellyfin.livetv.perfiles

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

/**
 * El orden de los cinco pasos de entrar a un perfil, y qué pasa cuando cada uno
 * falla (`PERFILES_SCHEMA.md` §4).
 *
 * **Por qué esto es una tabla y no cuatro `if` dentro de la pantalla:** porque
 * los fallos de aquí no se parecen entre sí y equivocarse en cualquiera cuesta
 * caro en una dirección distinta.
 *
 * - abandonar **después** de recoger el token nuevo deja a la caja con un token
 *   que nadie guardó y la sesión vieja cerrada: el abonado se queda fuera de su
 *   propia tele;
 * - seguir adelante **tras un 403 del panel** se salta el PIN y la suspensión, o
 *   sea toda la puerta;
 * - y abandonar porque **falló el cierre de la sesión anterior** retiene al
 *   abonado por un cupo, que es exactamente lo contrario de lo que decidió el
 *   09-nov `LiberadorDeTele`: «una caja que no deja cambiar de perfil no la
 *   desbloquea nadie; un cupo atascado sí lo desbloquea el proveedor».
 *
 * Lo que se prueba aquí es esa asimetría: **hasta recoger el token, cualquier
 * fallo deshace; después, ninguno.**
 */
class CambioDePerfilTest : StringSpec({

	"el primer paso es iniciar el código con el DeviceId del perfil" {
		CambioDePerfil.empieza().paso shouldBe CambioDePerfil.Paso.INICIAR
	}

	"iniciado, se le pide al panel que autorice" {
		val c = CambioDePerfil.iniciado(CambioDePerfil.empieza(), secreto = "s1")
		c.paso shouldBe CambioDePerfil.Paso.AUTORIZAR
		c.secreto shouldBe "s1"
	}

	"si no se puede iniciar, no se ha tocado nada" {
		val c = CambioDePerfil.falloAlIniciar(CambioDePerfil.empieza())
		c.paso shouldBe CambioDePerfil.Paso.ABANDONADO
		c.sesionAnteriorIntacta shouldBe true
	}

	"autorizado por el panel, se recoge el token" {
		CambioDePerfil.autorizado(enAutorizar()).paso shouldBe CambioDePerfil.Paso.RECOGER
	}

	// La puerta entera: PIN, suspensión y contrato.
	"un 403 del panel abandona, y la sesión anterior sigue en pie" {
		val c = CambioDePerfil.respuestaDelPanel(enAutorizar(), 403)
		c.paso shouldBe CambioDePerfil.Paso.ABANDONADO
		c.sesionAnteriorIntacta shouldBe true
		c.fallo shouldBe CambioDePerfil.Fallo.NO_AUTORIZADO
	}

	"un 423 abandona por PIN bloqueado" {
		CambioDePerfil.respuestaDelPanel(enAutorizar(), 423).fallo shouldBe
			CambioDePerfil.Fallo.PIN_BLOQUEADO
	}

	"un 422 abandona por PIN incorrecto" {
		CambioDePerfil.respuestaDelPanel(enAutorizar(), 422).fallo shouldBe
			CambioDePerfil.Fallo.PIN_INCORRECTO
	}

	"un 409 abandona porque no quedan teles" {
		CambioDePerfil.respuestaDelPanel(enAutorizar(), 409).fallo shouldBe
			CambioDePerfil.Fallo.SIN_TELES
	}

	"un 200 del panel es la autorización" {
		CambioDePerfil.respuestaDelPanel(enAutorizar(), 200).paso shouldBe
			CambioDePerfil.Paso.RECOGER
	}

	"no contestar también abandona, sin tocar la sesión" {
		val c = CambioDePerfil.respuestaDelPanel(enAutorizar(), null)
		c.paso shouldBe CambioDePerfil.Paso.ABANDONADO
		c.sesionAnteriorIntacta shouldBe true
	}

	"si Jellyfin no entrega el token, se abandona y la sesión sigue" {
		val c = CambioDePerfil.falloAlRecoger(enRecoger())
		c.paso shouldBe CambioDePerfil.Paso.ABANDONADO
		c.sesionAnteriorIntacta shouldBe true
	}

	"con el token nuevo en la mano, toca cerrar la anterior" {
		val c = CambioDePerfil.recogido(enRecoger(), token = "t2")
		c.paso shouldBe CambioDePerfil.Paso.CERRAR_ANTERIOR
		c.tokenNuevo shouldBe "t2"
		c.sesionAnteriorIntacta shouldBe false
	}

	"cerrada la anterior, el cambio está hecho" {
		val c = CambioDePerfil.cerradaLaAnterior(enCerrar(), logrado = true)
		c.paso shouldBe CambioDePerfil.Paso.HECHO
		c.tokenNuevo shouldBe "t2"
	}

	// La regla del 09-nov: nunca se retiene al abonado por un cupo.
	"si no se pudo cerrar la anterior, el cambio está hecho igual" {
		val c = CambioDePerfil.cerradaLaAnterior(enCerrar(), logrado = false)
		c.paso shouldBe CambioDePerfil.Paso.HECHO
		c.tokenNuevo shouldBe "t2"
		c.cupoPendiente shouldBe true
	}

	"y cuando sí se cierra, no queda cupo pendiente" {
		CambioDePerfil.cerradaLaAnterior(enCerrar(), logrado = true).cupoPendiente shouldBe false
	}

	"una respuesta del panel fuera de paso no mueve nada" {
		val hecho = CambioDePerfil.cerradaLaAnterior(enCerrar(), logrado = true)
		CambioDePerfil.respuestaDelPanel(hecho, 403) shouldBe hecho
	}
	// **Lo que el panel dice de más con un 422 y con un 423 tiene que llegar
	// hasta la pantalla.** Sin esto, un PIN equivocado dice «PIN incorrecto» a
	// secas y un bloqueo dice «más tarde» en vez de «en 15 minutos»: medido el
	// 26-dic en el Android TV virtual, y se perdía aquí, al quedarse el paso
	// sólo con el código HTTP.
	"un 422 se queda con los intentos que dijo el panel" {
		val c = CambioDePerfil.respuestaDelPanel(enAutorizar(), 422, intentosRestantes = 3)
		c.fallo shouldBe CambioDePerfil.Fallo.PIN_INCORRECTO
		c.intentosRestantes shouldBe 3
	}

	"un 423 se queda con los segundos que dijo el panel" {
		val c = CambioDePerfil.respuestaDelPanel(enAutorizar(), 423, reintentarEnS = 900)
		c.fallo shouldBe CambioDePerfil.Fallo.PIN_BLOQUEADO
		c.reintentarEnS shouldBe 900
	}

	// **Un dato que no es de ese fallo no se arrastra.** Si un panel mandara
	// intentos con un 403, enseñarlos diría que quedan oportunidades donde no
	// las hay.
	"los intentos de un código que no es 422 se descartan" {
		val c = CambioDePerfil.respuestaDelPanel(enAutorizar(), 403, intentosRestantes = 3)
		c.fallo shouldBe CambioDePerfil.Fallo.NO_AUTORIZADO
		c.intentosRestantes shouldBe null
	}

	"los segundos de un código que no es 423 se descartan" {
		val c = CambioDePerfil.respuestaDelPanel(enAutorizar(), 422, reintentarEnS = 900)
		c.reintentarEnS shouldBe null
	}

	"sin los datos de más, un 422 sigue valiendo" {
		CambioDePerfil.respuestaDelPanel(enAutorizar(), 422).intentosRestantes shouldBe null
	}
})

private fun enAutorizar() = CambioDePerfil.iniciado(CambioDePerfil.empieza(), "s1")
private fun enRecoger() = CambioDePerfil.autorizado(enAutorizar())
private fun enCerrar() = CambioDePerfil.recogido(enRecoger(), "t2")
