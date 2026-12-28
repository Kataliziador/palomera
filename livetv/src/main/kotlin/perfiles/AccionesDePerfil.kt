package org.jellyfin.livetv.perfiles

import android.content.Context
import org.jellyfin.livetv.LiveTuning
import org.jellyfin.livetv.config.RegistryTrust
import org.jellyfin.livetv.config.ServiceUrl
import org.jellyfin.livetv.diagnostics.LiveLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Lo que contestó el panel a una acción sobre un perfil.
 *
 * Lleva **siempre** un [acceso], y además los dos datos que la pantalla necesita
 * para decir algo útil en vez de «error»:
 *
 * - [intentosRestantes], del cuerpo de un 422 (§6);
 * - [reintentarEnS], del `Retry-After` de un 423 (§9).
 *
 * Los dos pueden ser nulos aunque el código los permita, y eso **no es un
 * fallo**: el contrato dice que si el panel no los manda, la app dice lo que
 * sabe y nada más. Inventar el número de intentos es peor que no darlo.
 */
data class RespuestaDelPanel(
	val acceso: AccesoAPerfiles,
	val codigo: Int? = null,
	val intentosRestantes: Int? = null,
	val reintentarEnS: Int? = null,
	/**
	 * El `error` de un 409 de administrar (§7.bis), si lo trajo y lo conocemos.
	 *
	 * Nulo en todo lo demás, y nulo también cuando el panel manda uno que esta
	 * versión no tiene escrito: entonces vale el mensaje genérico (§10).
	 */
	val motivo: MotivoDelPanel? = null,
) {
	/** Si la pantalla debe dejar teclear otra vez el PIN. */
	val dejaTeclearDeNuevo: Boolean get() = acceso.dejaTeclearDeNuevo
}

/**
 * Las escrituras del contrato de perfiles: entrar, y los dos botones de adultos.
 *
 * Vive aparte de [PerfilesRepository] —que sólo lee la lista— porque lo que
 * hacen es distinto en lo que importa: **esto cambia algo en el panel**, así que
 * ni se reintenta solo ni se cachea. Un reintento automático de un PIN gasta un
 * intento del abonado sin que él haya tecleado nada, que es exactamente el daño
 * que §6 limita a cinco.
 *
 * ## Qué hace cada ruta, y qué necesita
 *
 * | ruta | cuerpo | hace falta Quick Connect |
 * |---|---|---|
 * | `POST /v1/perfiles/entrar` | `secret`, `perfil`, `pin?`, `deviceId`, `caja` | **sí** (§4) |
 * | `POST /v1/perfiles/adultos/desbloquear` | `pin` | no |
 * | `POST /v1/perfiles/adultos/bloquear` | — | no |
 *
 * Esa última columna es la que decide qué se puede probar sin tocar la puerta de
 * entrada compartida con el VOD: **los dos botones de adultos validan un PIN
 * contra el panel real sin cambiar de sesión**, y entrar a otro perfil no.
 */
class AccionesDePerfil(context: Context) {

	private val contexto = context.applicationContext

	/**
	 * Entra al perfil elegido (§4).
	 *
	 * **No recoge el token ni cierra la sesión anterior**: eso es el camino de
	 * entrada compartido con el VOD y va por su propio sitio. Aquí sólo se le
	 * pide al panel que autorice el código para ese perfil, que es el paso que
	 * valida el PIN y el límite de teles.
	 */
	suspend fun entrar(
		direccionJellyfin: String?,
		cabecera: String?,
		secreto: String,
		perfil: String,
		pin: String?,
		deviceId: String,
		caja: String,
		baseDelServicio: String? = null,
	): RespuestaDelPanel {
		val cuerpo = buildString {
			append("""{"secret":""").append(json(secreto))
			append(""","perfil":""").append(json(perfil))
			if (!pin.isNullOrBlank()) append(""","pin":""").append(json(pin))
			append(""","deviceId":""").append(json(deviceId))
			append(""","caja":""").append(json(caja))
			append('}')
		}
		return postear(direccionJellyfin, cabecera, RUTA_ENTRAR, cuerpo, "entrar", baseDelServicio)
	}

	/**
	 * Desbloquea la biblioteca de adultos durante dos horas (§7).
	 *
	 * Quien la añade a la política de Jellyfin es el panel; la app sólo manda el
	 * PIN y **limpia su propia caché de accesos** si tuviera una — en Android TV
	 * no la hay, así que no hace falta nada más. Esa limpieza es obligatoria en
	 * Moonfin, y está escrita en el contrato porque allí sin ella el PIN correcto
	 * no enseñaba nada.
	 */
	suspend fun desbloquearAdultos(
		direccionJellyfin: String?,
		cabecera: String?,
		pin: String,
		baseDelServicio: String? = null,
	): RespuestaDelPanel = postear(
		direccionJellyfin,
		cabecera,
		RUTA_DESBLOQUEAR,
		"""{"pin":${json(pin)}}""",
		"adultos.desbloquear",
		baseDelServicio,
	)

	/** Vuelve a quitar la biblioteca de adultos. Sin cuerpo (§7). */
	suspend fun bloquearAdultos(
		direccionJellyfin: String?,
		cabecera: String?,
		baseDelServicio: String? = null,
	): RespuestaDelPanel = postear(
		direccionJellyfin,
		cabecera,
		RUTA_BLOQUEAR,
		null,
		"adultos.bloquear",
		baseDelServicio,
	)

	/**
	 * Crear un perfil (`POST /v1/perfiles`, §7.bis).
	 *
	 * El tope lo hace cumplir **el panel**, con su 409 `limiteDePerfiles`: la app
	 * esconde el botón cuando ya se llegó, pero esconder no es impedir — dos teles
	 * a la vez ven las dos el mismo hueco libre.
	 */
	suspend fun crear(
		direccionJellyfin: String?,
		cabecera: String?,
		nombre: String,
		avatar: String?,
		infantil: Boolean,
		baseDelServicio: String? = null,
	): RespuestaDelPanel {
		val cuerpo = buildString {
			append("""{"nombre":""").append(json(nombre.trim()))
			if (!avatar.isNullOrBlank()) append(""","avatar":""").append(json(avatar))
			append(""","infantil":""").append(infantil)
			append('}')
		}
		return postear(
			direccionJellyfin, cabecera, RUTA_PERFILES, cuerpo, "crear", baseDelServicio,
			administrando = true,
		)
	}

	/**
	 * Editar un perfil (`PATCH /v1/perfiles/{id}`, §7.bis).
	 *
	 * El cuerpo lo arma [CuerpoDeEdicion], que manda **sólo lo que cambia**. Un
	 * cuerpo nulo no se envía: una petición que no cambia nada gasta una conexión
	 * y deja en el registro del site una línea que parece un cambio.
	 */
	suspend fun editar(
		direccionJellyfin: String?,
		cabecera: String?,
		perfilId: String,
		cuerpo: String?,
		baseDelServicio: String? = null,
	): RespuestaDelPanel {
		if (cuerpo == null) {
			LiveLog.info("perfiles.sinCambios", "perfil" to perfilId)
			return RespuestaDelPanel(AccesoAPerfiles.OK, codigo = 204)
		}
		return postear(
			direccionJellyfin, cabecera, "$RUTA_PERFILES/$perfilId", cuerpo,
			"editar", baseDelServicio, metodo = "PATCH", administrando = true,
		)
	}

	/**
	 * Borrar un perfil (`DELETE /v1/perfiles/{id}`, §7.bis).
	 *
	 * **Se va todo lo suyo**, favoritos y «seguir viendo» incluidos (decisión de
	 * Edgar del 22-dic), así que quien llama a esto tiene que haber enseñado antes
	 * un aviso que **nombre al perfil** y diga que es definitivo. No se puede
	 * deshacer desde ninguna de las cuatro apps.
	 */
	suspend fun borrar(
		direccionJellyfin: String?,
		cabecera: String?,
		perfilId: String,
		baseDelServicio: String? = null,
	): RespuestaDelPanel = postear(
		direccionJellyfin, cabecera, "$RUTA_PERFILES/$perfilId", null,
		"borrar", baseDelServicio, metodo = "DELETE", administrando = true,
	)

	/**
	 * Poner, cambiar o quitar el PIN de adultos (`POST /v1/perfiles/adultos/pin`).
	 *
	 * Uno por contrato (§6), así que no lleva id de perfil. `nuevo` nulo lo quita,
	 * y entonces `actual` es obligatorio: «el que se puede quitar sin saberlo no
	 * es un PIN».
	 */
	suspend fun pinDeAdultos(
		direccionJellyfin: String?,
		cabecera: String?,
		nuevo: String?,
		actual: String?,
		baseDelServicio: String? = null,
	): RespuestaDelPanel {
		val cuerpo = buildString {
			append("""{"nuevo":""")
			append(if (nuevo == null) "null" else json(nuevo))
			if (!actual.isNullOrBlank()) append(""","actual":""").append(json(actual))
			append('}')
		}
		return postear(
			direccionJellyfin, cabecera, RUTA_PIN_ADULTOS, cuerpo,
			"pinDeAdultos", baseDelServicio, administrando = true,
		)
	}

	/**
	 * Las teles del contrato (`GET /v1/teles`, §9.bis).
	 *
	 * **Existe porque §9 pedía algo imposible**: decía que ante un 409 la app
	 * ofreciera quitar una tele, y no había con qué saber cuáles hay.
	 *
	 * Un fallo devuelve la lista vacía en vez de lanzar. La pantalla que la
	 * pide ya está enseñando un error —el cupo lleno—, y encadenar un segundo
	 * fallo encima no le dice nada nuevo al abonado.
	 */
	suspend fun teles(
		direccionJellyfin: String?,
		cabecera: String?,
		baseDelServicio: String? = null,
	): ListaDeTeles = withContext(Dispatchers.IO) {
		val r = pedir(direccionJellyfin, cabecera, RUTA_TELES, "teles", baseDelServicio)
		if (r == null) ListaDeTeles() else TelesParser.parse(r)
	}

	/**
	 * Libera una tele (`DELETE /v1/teles/{caja}`, §9.bis).
	 *
	 * Cierra sus sesiones **en todos los perfiles** y deja el hueco libre. Un
	 * **404** dice que esa caja no es del contrato.
	 */
	suspend fun quitarTele(
		direccionJellyfin: String?,
		cabecera: String?,
		caja: String,
		baseDelServicio: String? = null,
	): RespuestaDelPanel = postear(
		direccionJellyfin, cabecera, "$RUTA_TELES/$caja", null,
		"quitarTele", baseDelServicio, metodo = "DELETE",
	)

	/**
	 * Un `GET` que devuelve el texto, o nulo.
	 *
	 * Es la única petición de este archivo que necesita **el cuerpo** y no sólo
	 * el código, así que no cabe en [enviar] sin meterle la respuesta entera a
	 * [RespuestaDelPanel], que la usan todas las demás.
	 *
	 * Comparte con [postear] lo que importa que no se separe: la derivación de
	 * la URL por el puerto del servicio y `RegistryTrust`, que es lo que vigila
	 * la comprobación `e)`.
	 */
	private fun pedir(
		direccionJellyfin: String?,
		cabecera: String?,
		ruta: String,
		que: String,
		baseDelServicio: String?,
	): String? {
		if (cabecera.isNullOrBlank()) {
			LiveLog.warn("perfiles.sinCabecera", "accion" to que)
			return null
		}
		val url = baseDelServicio?.let { it + ruta }
			?: ServiceUrl.configDesdeServidor(
				direccionJellyfin,
				LiveTuning.CHANNEL_SERVICE_PORT,
				ruta,
			) ?: run {
			LiveLog.warn("perfiles.sinUrl", "accion" to que, "direccion" to direccionJellyfin)
			return null
		}

		return runCatching {
			val conexion = (URL(url).openConnection() as HttpURLConnection).apply {
				RegistryTrust.aplicarA(this, contexto)
				connectTimeout = LiveTuning.CONFIG_CONNECT_TIMEOUT_MS
				readTimeout = LiveTuning.CONFIG_READ_TIMEOUT_MS
				requestMethod = "GET"
				setRequestProperty("Authorization", cabecera)
				setRequestProperty("Accept", "application/json")
			}
			try {
				val codigo = conexion.responseCode
				LiveLog.info("perfiles.accion", "accion" to que, "codigo" to codigo)
				if (codigo !in 200..299) {
					null
				} else {
					conexion.inputStream.bufferedReader().use { it.readText().take(MAX_BYTES) }
				}
			} finally {
				conexion.disconnect()
			}
		}.getOrElse { fallo ->
			LiveLog.warn(
				"perfiles.accionNoSePudo",
				"accion" to que,
				"fallo" to (fallo.message ?: fallo::class.java.simpleName),
			)
			null
		}
	}

	private suspend fun postear(
		direccionJellyfin: String?,
		cabecera: String?,
		ruta: String,
		cuerpo: String?,
		que: String,
		baseDelServicio: String?,
		metodo: String = "POST",
		administrando: Boolean = false,
	): RespuestaDelPanel = withContext(Dispatchers.IO) {
		if (cabecera.isNullOrBlank()) {
			LiveLog.warn("perfiles.sinCabecera", "accion" to que)
			return@withContext RespuestaDelPanel(AccesoAPerfiles.NO_SE_SUPO)
		}

		val url = baseDelServicio?.let { it + ruta }
			?: ServiceUrl.configDesdeServidor(
				direccionJellyfin,
				LiveTuning.CHANNEL_SERVICE_PORT,
				ruta,
			) ?: run {
			LiveLog.warn("perfiles.sinUrl", "accion" to que, "direccion" to direccionJellyfin)
			return@withContext RespuestaDelPanel(AccesoAPerfiles.NO_SE_SUPO)
		}

		runCatching { enviar(url, cabecera, cuerpo, metodo, administrando) }.getOrElse { fallo ->
			// **No se reintenta.** Con un PIN dentro, un reintento automático
			// gasta un intento del abonado sin que él haya tecleado nada.
			LiveLog.warn(
				"perfiles.accionNoSePudo",
				"accion" to que,
				"url" to url,
				"fallo" to (fallo.message ?: fallo::class.java.simpleName),
			)
			RespuestaDelPanel(AccesoAPerfiles.NO_SE_SUPO)
		}.also {
			LiveLog.info(
				"perfiles.accion",
				"accion" to que,
				"codigo" to it.codigo,
				"decision" to it.acceso.name,
				"intentos" to it.intentosRestantes,
			)
		}
	}

	private fun enviar(
		url: String,
		cabecera: String,
		cuerpo: String?,
		metodo: String = "POST",
		administrando: Boolean = false,
	): RespuestaDelPanel {
		val conexion = (URL(url).openConnection() as HttpURLConnection).apply {
			RegistryTrust.aplicarA(this, contexto)
			connectTimeout = LiveTuning.CONFIG_CONNECT_TIMEOUT_MS
			readTimeout = LiveTuning.CONFIG_READ_TIMEOUT_MS
			// **`PATCH` no lo acepta `setRequestMethod`**: su lista está fija en
			// `java.net.HttpURLConnection` y no lo incluye, así que lanza.
			//
			// **Lo primero que probé fue `X-HTTP-Method-Override`, y está
			// medido que no sirve**: el 22-dic, contra el panel de la oficina,
			// `PATCH` directo contesta **401** —la ruta existe y pide
			// autorización— y `POST` con esa cabecera contesta **405**. O sea
			// que el atajo habría fallado en producción sin que nadie lo viera
			// hasta que un abonado intentara cambiarse el nombre.
			//
			// Y el contrato **no se cambia para esto**: el panel hace `PATCH`
			// nativo y Roku y las smart TV no tienen este problema. Es un
			// defecto de una clase de Java, no del diseño.
			//
			// Se escribe el campo heredado a mano. La alternativa era traer
			// OkHttp al módulo —ya está en el classpath por Media3—, pero eso
			// obliga a rehacer el camino de `RegistryTrust`, que es justo lo
			// que vigila la comprobación `e)`, y por una ruta no compensa.
			if (metodo == "PATCH") {
				requestMethod = "POST"
				val puesto = runCatching {
					java.net.HttpURLConnection::class.java
						.getDeclaredField("method")
						.apply { isAccessible = true }
						.set(this, "PATCH")
				}.isSuccess
				// **Nunca se manda un POST creyendo que es un PATCH.** Si el
				// campo no se deja escribir, se abandona: en esa ruta un POST
				// es otra cosa, y hacerlo en silencio cambiaría algo que nadie
				// pidió. Medido que hoy funciona; esto es para el día que no.
				if (!puesto) throw java.net.ProtocolException("PATCH no disponible")
			} else {
				requestMethod = metodo
			}
			setRequestProperty("Accept", "application/json")
			setRequestProperty("Authorization", cabecera)
			// Un POST sin cuerpo es legítimo aquí: `/adultos/bloquear` no lleva
			// ninguno (§7). Declarar `Content-Type` igualmente evita que algún
			// proxy del site lo rechace por no saber qué es.
			setRequestProperty("Content-Type", "application/json")
			instanceFollowRedirects = false
			doOutput = cuerpo != null
		}

		try {
			cuerpo?.let { texto ->
				conexion.outputStream.use { it.write(texto.toByteArray(Charsets.UTF_8)) }
			}

			val codigo = conexion.responseCode
			// **El 409 no significa lo mismo en las dos rutas** (§7.bis): en
			// `entrar` es «no quedan teles» y en administrar es «el panel no
			// permite ese cambio». Lo distingue la ruta, no el cuerpo.
			val acceso = if (administrando) {
				AccesoAPerfiles.deAdministrar(codigo)
			} else {
				AccesoAPerfiles.desde(codigo)
			}

			// El cuerpo de un error llega por `errorStream`, no por
			// `inputStream`: pedirlo del sitio equivocado lanza, y entonces los
			// intentos restantes de un 422 se perderían siempre.
			val leido = runCatching {
				val flujo = if (codigo in 200..299) conexion.inputStream else conexion.errorStream
				flujo?.bufferedReader()?.use { it.readText()?.take(MAX_BYTES) }
			}.getOrNull()

			return RespuestaDelPanel(
				acceso = acceso,
				codigo = codigo,
				intentosRestantes = if (acceso == AccesoAPerfiles.PIN_INCORRECTO) {
					IntentosDePin.delCuerpo(leido)
				} else {
					null
				},
				// Sólo la forma numérica, por lo mismo que en la lista: la forma
				// con fecha depende del reloj de la caja, y una tele adelantada
				// convertiría «espera 15 minutos» en «ya puedes».
				reintentarEnS = if (acceso == AccesoAPerfiles.PIN_BLOQUEADO) {
					conexion.getHeaderField("Retry-After")?.trim()?.toIntOrNull()?.takeIf { it > 0 }
				} else {
					null
				},
				motivo = if (acceso == AccesoAPerfiles.NO_PERMITIDO) {
					MotivoDelPanel.delCuerpo(leido)
				} else {
					null
				},
			)
		} finally {
			conexion.disconnect()
		}
	}

	/** Escapa lo justo para meter un valor en el JSON a mano, sin dependencias. */
	private fun json(valor: String): String = buildString {
		append('"')
		valor.forEach { c ->
			when (c) {
				'"' -> append("\\\"")
				'\\' -> append("\\\\")
				'\n' -> append("\\n")
				'\r' -> append("\\r")
				'\t' -> append("\\t")
				else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
			}
		}
		append('"')
	}

	private companion object {
		const val RUTA_PERFILES = "/v1/perfiles"
		const val RUTA_PIN_ADULTOS = "/v1/perfiles/adultos/pin"
		const val RUTA_ENTRAR = "/v1/perfiles/entrar"
		const val RUTA_DESBLOQUEAR = "/v1/perfiles/adultos/desbloquear"
		const val RUTA_BLOQUEAR = "/v1/perfiles/adultos/bloquear"
		const val RUTA_TELES = "/v1/teles"

		/** Una respuesta de error de estas rutas es un objeto de dos campos. */
		const val MAX_BYTES = 8 * 1024
	}
}
