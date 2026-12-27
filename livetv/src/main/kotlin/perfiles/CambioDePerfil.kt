package org.jellyfin.livetv.perfiles

/**
 * Los cinco pasos de entrar a un perfil, y qué pasa cuando cada uno falla
 * (`PERFILES_SCHEMA.md` §4).
 *
 * ```
 * 1. QuickConnect/Initiate      con el DeviceId DEL PERFIL
 * 2. POST /v1/perfiles/entrar   el panel valida contrato, suspensión, PIN y teles
 * 3. AuthenticateWithQuickConnect   se recoge el token nuevo
 * 4. POST /Sessions/Logout      con el token VIEJO, antes de olvidarlo
 * 5. hecho
 * ```
 *
 * **Por qué esto es una tabla y no cuatro `if` dentro de la pantalla:** los
 * fallos no se parecen entre sí, y equivocarse en cada uno cuesta caro en una
 * dirección distinta.
 *
 * - abandonar **después** de recoger el token deja a la caja con un token que
 *   nadie guardó y la sesión vieja cerrada: el abonado fuera de su propia tele;
 * - seguir **tras un 403 del panel** se salta el PIN y la suspensión, o sea la
 *   puerta entera;
 * - abandonar porque **falló el cierre de la anterior** retiene al abonado por un
 *   cupo, justo lo contrario de lo que decidió `LiberadorDeTele` el 09-nov: una
 *   caja que no deja cambiar de perfil no la desbloquea nadie, y un cupo atascado
 *   sí lo desbloquea el proveedor desde el panel.
 *
 * La asimetría que esto fija: **hasta recoger el token, cualquier fallo deshace;
 * después, ninguno.** `sesionAnteriorIntacta` es lo que lo dice, y es lo que la
 * pantalla mira para saber si puede volver atrás sin dejar a nadie colgado.
 *
 * **Por qué el `DeviceId` del perfil va ya en el paso 1:** Jellyfin liga el token
 * al `DeviceId` de la cabecera con la que se **recoge**, así que iniciar con el
 * de la caja y recoger con el del perfil reproduce la expulsión doble que se
 * midió el 20-dic. Lo encontró la revisión de Roku del 21-dic.
 */
object CambioDePerfil {

	enum class Paso { INICIAR, AUTORIZAR, RECOGER, CERRAR_ANTERIOR, HECHO, ABANDONADO }

	enum class Fallo {
		/** No se pudo pedir el código a Jellyfin. */
		NO_SE_INICIO,

		/** 403: otro contrato, o suspendido. El panel no dice cuál (§4). */
		NO_AUTORIZADO,

		/** 422: el PIN no era, con sus intentos. */
		PIN_INCORRECTO,

		/** 423: demasiados fallos (§6). */
		PIN_BLOQUEADO,

		/** 409: no quedan teles (§5). */
		SIN_TELES,

		/** Jellyfin no entregó el token después de autorizar. */
		NO_SE_RECOGIO,

		/** Cualquier otra cosa, incluido no contestar. */
		NO_SE_SUPO,
	}

	data class Cambio(
		val paso: Paso,
		val secreto: String? = null,
		val tokenNuevo: String? = null,
		val fallo: Fallo? = null,
		/**
		 * Mientras sea `true`, abandonar es seguro: el abonado se queda donde
		 * estaba. Pasa a `false` en cuanto hay token nuevo.
		 */
		val sesionAnteriorIntacta: Boolean = true,

		/**
		 * Lo que el panel dijo de más al rechazar, y que la pantalla necesita
		 * para decir algo útil: los intentos que quedan de un 422 y los
		 * segundos de espera de un 423 (§6 de `PERFILES_SCHEMA.md`).
		 *
		 * **Van aquí porque este paso era donde se perdían.** Antes sólo
		 * viajaba el código HTTP, así que un PIN equivocado acababa en «PIN
		 * incorrecto» a secas y un bloqueo en «más tarde» en vez de «en 15
		 * minutos» — el dato llegaba del panel, se registraba, y se tiraba una
		 * capa antes de la pantalla.
		 */
		val intentosRestantes: Int? = null,
		val reintentarEnS: Int? = null,
		/**
		 * El cierre de la sesión anterior no se logró. **No impide entrar**: deja
		 * una tele ocupada que el proveedor libera desde el panel.
		 */
		val cupoPendiente: Boolean = false,
	)

	fun empieza(): Cambio = Cambio(paso = Paso.INICIAR)

	fun iniciado(c: Cambio, secreto: String): Cambio =
		if (c.paso != Paso.INICIAR) c else c.copy(paso = Paso.AUTORIZAR, secreto = secreto)

	fun falloAlIniciar(c: Cambio): Cambio =
		if (c.paso != Paso.INICIAR) c else abandona(c, Fallo.NO_SE_INICIO)

	/** Atajo para cuando el panel ya dijo que sí. */
	fun autorizado(c: Cambio): Cambio = respuestaDelPanel(c, 200)

	/**
	 * **Cada dato se guarda sólo con el fallo del que habla.** Unos intentos
	 * restantes junto a un 403 dirían que quedan oportunidades donde no las
	 * hay, y unos segundos de espera junto a un 422 pondrían un reloj donde el
	 * abonado puede volver a teclear ya.
	 */
	fun respuestaDelPanel(
		c: Cambio,
		codigo: Int?,
		intentosRestantes: Int? = null,
		reintentarEnS: Int? = null,
	): Cambio {
		if (c.paso != Paso.AUTORIZAR) return c
		return when (codigo) {
			200, 204 -> c.copy(paso = Paso.RECOGER)
			403 -> abandona(c, Fallo.NO_AUTORIZADO)
			422 -> abandona(c, Fallo.PIN_INCORRECTO).copy(intentosRestantes = intentosRestantes)
			423 -> abandona(c, Fallo.PIN_BLOQUEADO).copy(reintentarEnS = reintentarEnS)
			409 -> abandona(c, Fallo.SIN_TELES)
			else -> abandona(c, Fallo.NO_SE_SUPO)
		}
	}

	fun falloAlRecoger(c: Cambio): Cambio =
		if (c.paso != Paso.RECOGER) c else abandona(c, Fallo.NO_SE_RECOGIO)

	/**
	 * **El punto de no retorno.** A partir de aquí la sesión anterior deja de
	 * estar intacta, y nada de lo que falle después deshace el cambio.
	 */
	fun recogido(c: Cambio, token: String): Cambio =
		if (c.paso != Paso.RECOGER) {
			c
		} else {
			c.copy(paso = Paso.CERRAR_ANTERIOR, tokenNuevo = token, sesionAnteriorIntacta = false)
		}

	/**
	 * Haya salido bien o mal, se entra. El contrato lo dice sin rodeos: «si ese
	 * cierre falla, se sigue adelante igual».
	 */
	fun cerradaLaAnterior(c: Cambio, logrado: Boolean): Cambio =
		if (c.paso != Paso.CERRAR_ANTERIOR) c else c.copy(paso = Paso.HECHO, cupoPendiente = !logrado)

	private fun abandona(c: Cambio, fallo: Fallo): Cambio =
		c.copy(paso = Paso.ABANDONADO, fallo = fallo, sesionAnteriorIntacta = true)
}
