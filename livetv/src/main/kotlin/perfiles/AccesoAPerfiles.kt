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

	/** 423: PIN bloqueado. Se dice cuánto falta y **no** se vuelve a ofrecer el teclado. */
	PIN_BLOQUEADO,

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

	companion object {
		fun desde(codigo: Int): AccesoAPerfiles = when (codigo) {
			200 -> OK
			401 -> TOKEN_NO_VALE
			403 -> SUSPENDIDO
			404 -> PERFIL_DESCONOCIDO
			409 -> LIMITE_DE_TELES
			423 -> PIN_BLOQUEADO
			else -> {
				LiveLog.warn("perfiles.codigoNoEsperado", "codigo" to codigo)
				NO_SE_SUPO
			}
		}
	}
}
