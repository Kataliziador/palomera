package org.jellyfin.livetv.perfiles

import org.jellyfin.livetv.diagnostics.LiveLog

/**
 * Qué dijo el panel, traducido a lo que la app tiene que hacer.
 *
 * Es la tabla de `PERFILES_SCHEMA.md` §9 y nada más: **la decisión vive aquí,
 * en una función pura con pruebas, y no repartida por la interfaz**. Ese reparto
 * es exactamente lo que ya costó caro dos veces en la puerta de la sesión —el
 * 28-oct, cuando un 403 y un «no contesta» acababan los dos donde acaba un 401,
 * y el 19-dic, cuando un bache de red borraba el código de activación—.
 *
 * La regla que gobierna los huecos: **en la duda, no se cierra nada.** Perder
 * la lista de perfiles es un fastidio; mandar a un abonado al día a pedir un
 * código nuevo es una llamada al proveedor, y con el Jellyfin de un site caído
 * serían todas sus teles a la vez.
 */
enum class AccesoAPerfiles {
	/** 200: seguir. */
	OK,

	/** 401: el token no vale, **y nada más que eso**. A la pantalla del código. */
	TOKEN_NO_VALE,

	/** 403: contrato suspendido. Un código nuevo no lo arregla. */
	SUSPENDIDO,

	/**
	 * 404: ese perfil ya no existe en este contrato.
	 *
	 * La lista se quedó vieja, que es lo que de verdad ha pasado: el titular
	 * borró un perfil desde el panel mientras esta tele tenía la lista en
	 * caché. Se vuelve a pedir y se enseña otra vez.
	 */
	PERFIL_DESCONOCIDO,

	/** 409: no quedan teles. Se enseñan las que hay y se ofrece quitar una. */
	LIMITE_DE_TELES,

	/**
	 * **422: el PIN es incorrecto, y todavía no bloquea.**
	 *
	 * Se dice, **se deja el teclado abierto** y se enseñan los intentos que
	 * quedan si el panel los mandó ([IntentosDePin]).
	 *
	 * Existe porque §6 fijaba «cinco fallos, quince minutos, 423» sin decir qué
	 * contesta el panel en los cuatro primeros, y **cualquier** elección
	 * razonable mandaba al abonado a la pantalla equivocada: un 401 a pedir un
	 * código de activación nuevo, un 403 a «Servicio suspendido», y un 423 a
	 * esperar un cuarto de hora **con el teclado cerrado** que nadie le había
	 * impuesto. **Lo encontró Roku el 22-dic.**
	 */
	PIN_INCORRECTO,

	/** 423: PIN bloqueado. Se dice cuánto falta y **no** se vuelve a ofrecer el teclado. */
	PIN_BLOQUEADO,

	/**
	 * **Este panel no sirve perfiles.** No es un fallo: es un site que todavía
	 * no los tiene, y el contrato dice qué hacer — **esconderlos enteros** y
	 * comportarse como hasta hoy, con una sola cuenta y sin selector (§10).
	 *
	 * Sale de un **404 a la lista**, y existe porque leerlo con la tabla de §9
	 * era un bucle: «ese perfil ya no existe» manda a pedir la lista otra vez, y
	 * la lista volvía a dar 404. **Medido el 21-dic** contra el servicio de la
	 * oficina, que contesta 200 a `/config.json` y 404 a `/v1/perfiles`.
	 */
	/**
	 * **El panel no permite ese cambio** (409 en las rutas de administrar, §7.bis).
	 *
	 * No es el 409 de §9, que es «no quedan teles» y se arregla apagando una:
	 * **lo distingue la ruta**, igual que los dos 404 de §3. Confundirlos le
	 * decía al abonado que apagara otra televisión cuando lo que había pasado
	 * era que su plan ya no admite más perfiles — un texto que miente, en una
	 * pantalla donde apagar teles no arregla nada.
	 *
	 * El cuerpo trae un `error` con cuál de los siete motivos es. La acción de
	 * la app es la misma en todos: decir qué pasó y **no cambiar nada**.
	 */
	NO_PERMITIDO,

	SIN_PERFILES,

	/**
	 * Cualquier otra cosa: el panel no pudo decidir, o no contestó.
	 *
	 * **Se sigue con el perfil activo**, con un aviso discreto. Aquí caen el
	 * 503 del contrato, los 502 y 504 de un proxy delante del panel, y todo lo
	 * que no esté en la tabla.
	 */
	NO_SE_SUPO,
	;

	/**
	 * Si esto saca al abonado de donde está.
	 *
	 * Son **dos y sólo dos**, y hay una prueba que recorre del 100 al 599 para
	 * que siga siendo verdad cuando alguien añada una fila.
	 */
	val cierraLaSesion: Boolean get() = this == TOKEN_NO_VALE || this == SUSPENDIDO

	/**
	 * Si la pantalla debe dejar teclear otra vez.
	 *
	 * **Es la única diferencia que hace útil distinguir el 422 del 423**, y por
	 * eso vive aquí y no repartida por la interfaz. §6 manda no volver a ofrecer
	 * el teclado durante un bloqueo: enseñarlo invita a teclear algo que ya no se
	 * va a validar, y el abonado cree que falló él.
	 */
	val dejaTeclearDeNuevo: Boolean get() = this == PIN_INCORRECTO

	companion object {
		/**
		 * Lo que dijo el panel sobre **un perfil concreto**: entrar, el PIN,
		 * desbloquear adultos. Es la tabla de §9 tal cual, y es la que
		 * comparten las cuatro apps.
		 */
		fun desde(codigo: Int): AccesoAPerfiles = when (codigo) {
			in 200..299 -> OK
			401 -> TOKEN_NO_VALE
			403 -> SUSPENDIDO
			404 -> PERFIL_DESCONOCIDO
			409 -> LIMITE_DE_TELES
			422 -> PIN_INCORRECTO
			423 -> PIN_BLOQUEADO
			else -> {
				LiveLog.warn("perfiles.codigoNoEsperado", "codigo" to codigo)
				NO_SE_SUPO
			}
		}

		/**
		 * Lo mismo, pero para las cuatro rutas de administrar, **y sólo cambia
		 * el 409** (§7.bis).
		 *
		 * Allí es «no quedan teles» y la app ofrece apagar una; aquí es «el
		 * panel no permite ese cambio», y apagar una tele no arregla nada. El
		 * contrato lo dice sin rodeos: **lo distingue la ruta**.
		 *
		 * Todo lo demás decide igual, y hay una prueba que lo fija para que las
		 * dos no se separen sin querer.
		 */
		fun deAdministrar(codigo: Int): AccesoAPerfiles =
			if (codigo == 409) NO_PERMITIDO else desde(codigo)

		/**
		 * Lo mismo, pero para `GET /v1/perfiles`, **y sólo cambia el 404**.
		 *
		 * La petición de la lista no lleva ningún perfil dentro, así que un 404
		 * ahí no puede estar hablando de uno: habla de la ruta, o sea de un
		 * panel que todavía no sirve perfiles. Todo lo demás decide igual, y hay
		 * una prueba que lo fija para que las dos no se separen sin querer.
		 */
		fun deLaLista(codigo: Int): AccesoAPerfiles =
			if (codigo == 404) SIN_PERFILES else desde(codigo)
	}
}
