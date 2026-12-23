package org.jellyfin.livetv.perfiles

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

/**
 * La tabla de errores de `PERFILES_SCHEMA.md` §9, convertida en decisiones.
 *
 * Esto se prueba aparte del lector y con tanto cuidado porque **es la parte que
 * ya salió mal tres veces en el propio contrato**: el 21-dic, las revisiones de
 * Roku y de Samsung encontraron por separado que tres códigos mandaban al
 * abonado a la pantalla equivocada. Un código que significa dos cosas es el
 * defecto más caro de esta familia, y la única defensa es una tabla con pruebas.
 *
 * Es también el mismo defecto que la app ya tuvo dos veces en su propia puerta
 * —el 28-oct con `SessionRepository` y el 19-dic con el sondeo del código—, las
 * dos veces por no distinguir «no contestó» de «te dijo que no».
 */
class AccesoAPerfilesTest : StringSpec({

	"200 sigue" {
		AccesoAPerfiles.desde(200) shouldBe AccesoAPerfiles.OK
	}

	"401 es sólo que el token no vale" {
		AccesoAPerfiles.desde(401) shouldBe AccesoAPerfiles.TOKEN_NO_VALE
	}

	"403 es el contrato suspendido, y un código nuevo no lo arregla" {
		AccesoAPerfiles.desde(403) shouldBe AccesoAPerfiles.SUSPENDIDO
	}

	"404 es que ese perfil ya no existe: la lista se quedó vieja" {
		// Cambió el 21-dic. Antes daba 403, así que a un abonado al día se le
		// enseñaba «Servicio suspendido» porque el titular había borrado un
		// perfil desde el panel. Lo encontraron las dos revisiones por separado.
		AccesoAPerfiles.desde(404) shouldBe AccesoAPerfiles.PERFIL_DESCONOCIDO
	}

	"409 es el límite de teles" {
		AccesoAPerfiles.desde(409) shouldBe AccesoAPerfiles.LIMITE_DE_TELES
	}

	"423 es el PIN bloqueado" {
		AccesoAPerfiles.desde(423) shouldBe AccesoAPerfiles.PIN_BLOQUEADO
	}

	"422 es el PIN equivocado, y todavía no bloquea" {
		// **Lo encontró Roku el 22-dic.** El contrato fijaba «cinco fallos,
		// quince minutos, 423» y no decía qué contesta el panel en los cuatro
		// primeros, así que cualquier elección razonable mandaba al abonado a
		// la pantalla equivocada: 401 a pedir un código nuevo, 403 a
		// «Servicio suspendido», y 423 a esperar un cuarto de hora **con el
		// teclado cerrado** que nadie le había impuesto.
		AccesoAPerfiles.desde(422) shouldBe AccesoAPerfiles.PIN_INCORRECTO
	}

	"un PIN equivocado no saca al abonado de donde está" {
		AccesoAPerfiles.PIN_INCORRECTO.cierraLaSesion shouldBe false
	}

	"el teclado se queda abierto con un 422 y se cierra con un 423" {
		// Es la única diferencia que hace útil distinguirlos. §6 manda no
		// volver a ofrecer el teclado durante un bloqueo, porque enseñarlo
		// invita a teclear algo que ya no se va a validar.
		AccesoAPerfiles.PIN_INCORRECTO.dejaTeclearDeNuevo shouldBe true
		AccesoAPerfiles.PIN_BLOQUEADO.dejaTeclearDeNuevo shouldBe false
	}

	"ningún otro código deja volver a teclear" {
		val dejan = (100..599).filter { AccesoAPerfiles.desde(it).dejaTeclearDeNuevo }
		dejan shouldBe listOf(422)
	}

	"503 es que el panel no pudo decidir, y se sigue con el perfil activo" {
		// Y **no** es un 401. Con un 401, una caída del Jellyfin del site
		// mandaría a todas las teles del ISP a pedir un código nuevo a la vez,
		// y ninguna lo necesitaba. Lo pidió Roku.
		AccesoAPerfiles.desde(503) shouldBe AccesoAPerfiles.NO_SE_SUPO
	}

	"502 y 504 se tratan como un 503" {
		// Un proxy delante del panel contesta esto, y significa lo mismo: nadie
		// ha dicho que no, simplemente no hubo respuesta.
		AccesoAPerfiles.desde(502) shouldBe AccesoAPerfiles.NO_SE_SUPO
		AccesoAPerfiles.desde(504) shouldBe AccesoAPerfiles.NO_SE_SUPO
	}

	"un 500 no apaga nada" {
		AccesoAPerfiles.desde(500) shouldBe AccesoAPerfiles.NO_SE_SUPO
	}

	"un código que no está en la tabla no cierra la sesión" {
		// La regla que lo gobierna todo: en la duda, **no** mandar al abonado a
		// la pantalla del código. Perder la lista de perfiles es un fastidio;
		// perder la sesión es una llamada al proveedor.
		AccesoAPerfiles.desde(418) shouldBe AccesoAPerfiles.NO_SE_SUPO
		AccesoAPerfiles.desde(302) shouldBe AccesoAPerfiles.NO_SE_SUPO
	}

	// ---- el 404 significa dos cosas, según a qué conteste ----------------

	"en la lista, un 404 es un panel que todavía no sirve perfiles" {
		// **Medido el 21-dic**, no supuesto: el servicio de canales de la
		// oficina contesta 200 a `/config.json` y **404 a `/v1/perfiles`**. Con
		// la lectura de la tabla de §9 eso sería «ese perfil ya no existe → pide
		// la lista otra vez», y la lista volvería a dar 404: un bucle.
		//
		// La petición de la lista **no lleva ningún perfil dentro**, así que un
		// 404 ahí no puede hablar de ninguno. Habla de la ruta.
		AccesoAPerfiles.deLaLista(404) shouldBe AccesoAPerfiles.SIN_PERFILES
	}

	"en lo demás, la lista decide igual que la tabla" {
		for (codigo in listOf(200, 401, 403, 409, 423, 503, 500, 418)) {
			AccesoAPerfiles.deLaLista(codigo) shouldBe AccesoAPerfiles.desde(codigo)
		}
	}

	"un panel sin perfiles no saca al abonado de donde está" {
		AccesoAPerfiles.SIN_PERFILES.cierraLaSesion shouldBe false
	}

	"sólo dos códigos mandan a la pantalla del código o a la de suspensión" {
		val cierran = (100..599).filter { AccesoAPerfiles.desde(it).cierraLaSesion }
		cierran shouldBe listOf(401, 403)
	}

	"ninguno de los demás pide volver a activar la tele" {
		val pidenCodigo = (100..599).filter { AccesoAPerfiles.desde(it) == AccesoAPerfiles.TOKEN_NO_VALE }
		pidenCodigo shouldBe listOf(401)
	}

	// ── Los códigos de éxito de §7.bis (23-dic) ─────────────────────────────
	//
	// **Crear devuelve 201 y borrar 204**, y la tabla sólo conocía el 200. Con
	// eso, cada perfil creado y cada perfil borrado **con éxito** le decía al
	// abonado «no se pudo guardar» y dejaba la lista sin refrescar, mientras el
	// registro apuntaba un `perfiles.codigoNoEsperado` por cada acierto.
	//
	// Es el modo de fallar más caro que hay: la acción **sí ocurrió** en el
	// panel. Quien lea «no se pudo» vuelve a pulsar, y en crear eso es un perfil
	// duplicado.

	"crear contesta 201, y 201 es que salió bien" {
		AccesoAPerfiles.desde(201) shouldBe AccesoAPerfiles.OK
	}

	"borrar contesta 204, y 204 es que salió bien" {
		AccesoAPerfiles.desde(204) shouldBe AccesoAPerfiles.OK
	}

	"ningún 2xx se lee como un fallo" {
		for (codigo in 200..299) {
			AccesoAPerfiles.desde(codigo) shouldBe AccesoAPerfiles.OK
		}
	}

	// ── El 409 no significa lo mismo en las dos rutas (§7.bis) ──────────────
	//
	// En `entrar` es «no quedan teles» y la app ofrece apagar una; en las cuatro
	// de administrar es «el panel no permite ese cambio». **Lo distingue la
	// ruta**, dice el contrato, igual que los dos 404 de §3.
	//
	// Sin esto, llegar al tope de perfiles le decía al abonado que apagara otra
	// televisión: un texto que miente, en una pantalla donde apagar teles no
	// arregla nada.

	"administrar y entrar no leen igual un 409" {
		AccesoAPerfiles.deAdministrar(409) shouldBe AccesoAPerfiles.NO_PERMITIDO
		AccesoAPerfiles.desde(409) shouldBe AccesoAPerfiles.LIMITE_DE_TELES
	}

	"en lo demás, administrar decide igual que la tabla" {
		for (codigo in listOf(200, 201, 204, 401, 403, 404, 422, 423, 503)) {
			AccesoAPerfiles.deAdministrar(codigo) shouldBe AccesoAPerfiles.desde(codigo)
		}
	}

	"un cambio que el panel no permite no saca al abonado de donde está" {
		AccesoAPerfiles.NO_PERMITIDO.cierraLaSesion shouldBe false
	}
})
