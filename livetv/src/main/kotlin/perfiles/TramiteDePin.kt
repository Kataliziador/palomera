package org.jellyfin.livetv.perfiles

/**
 * Cambiar un PIN es **un solo trámite**, no dos pantallas sueltas
 * (`PERFILES_SCHEMA.md` §7.bis).
 *
 * **De dónde sale:** Edgar lo probó en Samsung el 22-dic metiendo a propósito un
 * PIN actual equivocado. La app pasó igual a la pantalla del PIN nuevo y allí se
 * quedó atascado — no podía ni seguir ni volver. El contrato **no permite
 * comprobar el actual antes**, porque `actual` y `nuevo` viajan en la misma
 * petición: el error sólo puede llegar cuando ya se tecleó todo.
 *
 * Así que lo que decide si esto está bien o mal no es la pantalla: es **a dónde
 * vuelve un 422**. Aquí vuelve al PIN actual, con los intentos que quedan y sin
 * nada tecleado guardado.
 *
 * **Por qué se olvida lo tecleado al volver:** si el trámite conservara el PIN
 * nuevo, la vuelta al paso uno acabaría enviando otra vez en cuanto el abonado
 * teclee cuatro cifras — y cada envío gasta uno de los cinco intentos que §6 le
 * da. Costaría el bloqueo de quince minutos a quien sólo se equivocó una vez.
 *
 * **Y lo que no se sabe, cierra.** Un código inesperado o un «no contestó» dejan
 * el trámite cerrado en vez de reabrir el teclado: no sabemos si el PIN cambió,
 * y ofrecer teclear otra vez invita a repetir un cambio que quizá ya ocurrió.
 */
object TramiteDePin {

	enum class Paso {
		/** Pidiendo el PIN que ya existe. */
		ACTUAL,

		/** Pidiendo el que va a quedar. */
		NUEVO,

		/** Con los dos en la mano, esperando al panel. */
		ENVIANDO,

		/** El panel lo aceptó. */
		HECHO,

		/** No se puede seguir, y no se vuelve a ofrecer teclado. */
		CERRADO,
	}

	enum class Fallo {
		/** 422: el `actual` no era. Se vuelve al paso uno. */
		ACTUAL_INCORRECTO,

		/** 423: demasiados fallos, quince minutos (§6). */
		BLOQUEADO,

		/** 409: el panel no permite ese cambio (§7.bis). */
		NO_PERMITIDO,

		/** Cualquier otra cosa, incluido no contestar. */
		NO_SE_SUPO,
	}

	data class Tramite(
		val paso: Paso,
		val actual: String? = null,
		val nuevo: String? = null,
		/** Quitar el PIN es cambiarlo a nada, y se distingue de no haberlo tecleado. */
		val quitando: Boolean = false,
		val intentosRestantes: Int? = null,
		val fallo: Fallo? = null,
	)

	/**
	 * Poner el primero **no pide nada**, porque no hay nada que saber (§7.bis).
	 * Cambiarlo o quitarlo empieza por el actual.
	 */
	fun empieza(yaTienePin: Boolean): Tramite =
		Tramite(paso = if (yaTienePin) Paso.ACTUAL else Paso.NUEVO)

	/** Una tecleada de cuatro cifras, venga del paso que venga. */
	fun tecleado(t: Tramite, pin: String): Tramite = when (t.paso) {
		Paso.ACTUAL -> t.copy(paso = Paso.NUEVO, actual = pin, fallo = null)
		Paso.NUEVO -> t.copy(paso = Paso.ENVIANDO, nuevo = pin, fallo = null)
		else -> t
	}

	/**
	 * Quitar el PIN: se tecleó el actual y ya no hace falta uno nuevo.
	 *
	 * Va aparte de [tecleado] porque `nuevo = null` significa dos cosas distintas
	 * —«todavía no lo ha tecleado» y «no va a haber»— y confundirlas mandaría al
	 * panel un cuerpo que quita el PIN cuando el abonado sólo iba por la mitad.
	 */
	fun quita(t: Tramite, actual: String): Tramite =
		t.copy(paso = Paso.ENVIANDO, actual = actual, nuevo = null, quitando = true, fallo = null)

	/**
	 * Lo que contestó el panel. `codigo` nulo es «no contestó».
	 */
	fun respuesta(t: Tramite, codigo: Int?, intentosRestantes: Int?): Tramite = when (codigo) {
		200, 204 -> t.copy(paso = Paso.HECHO, actual = null, nuevo = null, fallo = null)

		// El hallazgo de Edgar: se vuelve al paso uno, no se deja a nadie parado.
		422 -> t.copy(
			paso = Paso.ACTUAL,
			actual = null,
			nuevo = null,
			quitando = t.quitando,
			intentosRestantes = intentosRestantes,
			fallo = Fallo.ACTUAL_INCORRECTO,
		)

		423 -> cerrado(t, Fallo.BLOQUEADO)
		409 -> cerrado(t, Fallo.NO_PERMITIDO)
		else -> cerrado(t, Fallo.NO_SE_SUPO)
	}

	private fun cerrado(t: Tramite, fallo: Fallo): Tramite =
		t.copy(paso = Paso.CERRADO, actual = null, nuevo = null, fallo = fallo)
}
