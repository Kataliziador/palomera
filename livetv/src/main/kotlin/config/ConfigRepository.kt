package org.jellyfin.livetv.config

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.livetv.LiveTuning
import org.jellyfin.livetv.diagnostics.LiveLog
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * De dónde salió la configuración que se está usando.
 *
 * No es decorativo: sin esto, una caja que lleva días con una lista vieja
 * porque el servidor no responde es indistinguible de una al día, y el
 * operador no tiene forma de saberlo.
 */
enum class ConfigOrigin { RED, CACHE, NINGUNO }

data class ConfigResult(
	val config: LiveConfig?,
	val origin: ConfigOrigin,
	/** Antigüedad de la caché cuando se sirvió desde ella. */
	val cacheAgeMs: Long? = null,
	/**
	 * Qué dijo el servidor sobre **este abonado**, cuando se le preguntó con
	 * `Authorization`. Sin cabecera es siempre [AccesoAlConfig.OK]: la fila
	 * «sin cabecera → lista común» del contrato.
	 *
	 * Va aquí y no como una excepción porque **un 401 no es un fallo de
	 * carga**: hay lista, es la de nadie. Quien decide qué hacer con eso es la
	 * interfaz, que es la única que sabe si el abonado está mirando la tele.
	 */
	val acceso: AccesoAlConfig = AccesoAlConfig.OK,
	/** Lo que el servidor escribió en `error`, si lo escribió. */
	val mensajeDelServidor: String? = null,
)

/**
 * Cliente del servidor de configuración propio.
 *
 * **Tres reglas que gobiernan el diseño:**
 *
 * 1. **El suscriptor nunca se queda sin televisión por culpa del servidor.**
 *    Si la descarga falla, se sirve la última configuración buena desde disco.
 *    Un `config.json` caído no puede apagar un lineup entero.
 * 2. **Una configuración malformada se rechaza entera.** Nunca se mezcla con
 *    la anterior: media lista es peor que una lista vieja, porque el canal que
 *    falta parece averiado.
 * 3. **El servidor no entrega código** (CLAUDE.md regla 13). Solo datos y
 *    elecciones entre motores que ya vienen en el APK.
 *
 * No tiene dependencias nuevas a propósito (regla 11): `HttpURLConnection` y
 * `org.json` vienen en la plataforma.
 */
class ConfigRepository(context: Context) {

	/**
	 * Hace falta para las raíces incluidas de [RegistryTrust], y es el de la
	 * aplicación a propósito: este repositorio vive más que cualquier pantalla.
	 */
	private val contexto = context.applicationContext

	private val directorio = File(context.filesDir, "livetv")

	/**
	 * Un archivo de caché **por servidor**.
	 *
	 * Con la URL derivada del host de Jellyfin (`CLAUDE.md` §6), una caja puede
	 * cambiar de site —pruebas, un ISP que migra, un técnico— y con un solo
	 * archivo heredaría la lista del anterior: canales que ya no existen,
	 * apuntando a un Flussonic que no es el suyo.
	 *
	 * La clave es el identificador del servidor, no su dirección, para que
	 * cambiar de dirección no tire la caché.
	 */
	private companion object {
		/** Un `error` del contrato cabe de sobra; más es otra cosa. */
		const val ERROR_MAX = 512
	}

	private fun cacheDe(clave: String) = File(directorio, "config-${sanear(clave)}.json")

	/** Lo que entra viene de fuera y acaba en un nombre de archivo. */
	private fun sanear(clave: String) = clave
		.map { if (it.isLetterOrDigit() || it == '-' || it == '_') it else '_' }
		.joinToString("")
		.take(64)
		.ifEmpty { "sin-clave" }

	/**
	 * Devuelve la mejor configuración disponible, por este orden: la del
	 * servidor, la de la caché, ninguna.
	 *
	 * Que devuelva `null` no es un fallo que deba propagarse como excepción: el
	 * llamante tiene un último recurso —la lista de arranque del `BuildConfig`—
	 * y romper ahí dejaría la sección en blanco.
	 */
	/**
	 * @param cabecera el `Authorization` que construye `cabeceraDeSesion`, o
	 *   `null` para no mandar ninguna — que es lo que hacen la `rc.8` y las
	 *   1.0.0 de Roku y Samsung, y lo que sigue sirviendo la lista común.
	 */
	suspend fun load(
		configUrl: String?,
		claveDeCache: String,
		cabecera: String? = null,
	): ConfigResult = withContext(Dispatchers.IO) {
		val cacheFile = cacheDe(claveDeCache)

		if (configUrl.isNullOrBlank()) {
			// No es un error: pasa mientras no hay sesión, y con una dirección
			// de la que no se puede derivar el servicio de canales.
			LiveLog.warn("config.sinUrl", "clave" to claveDeCache)
			return@withContext desdeCache(cacheFile, ConfigOrigin.NINGUNO)
		}

		val bajada = runCatching { descargar(configUrl, cabecera) }
			.getOrElse { fallo ->
				LiveLog.warn(
					"config.descargaFallida",
					"url" to configUrl,
					"causa" to "${fallo::class.java.simpleName}: ${fallo.message}",
				)
				null
			}

		// **El 401 y el 403 no caen a la caché.** Servir la lista guardada a
		// quien acaba de perder el derecho a verla sería justo lo que la
		// cabecera viene a impedir; y servírsela a un suspendido le escondería
		// que tiene que pagar. Los dos vuelven con su veredicto y sin lista,
		// para que la interfaz haga lo suyo.
		if (bajada != null && saltaLaCache(bajada.acceso)) {
			LiveLog.warn(
				"config.accesoDenegado",
				"acceso" to bajada.acceso.name,
				"codigo" to bajada.codigo,
				"mensaje" to (bajada.mensaje ?: ""),
			)
			return@withContext ConfigResult(
				config = null,
				origin = ConfigOrigin.NINGUNO,
				acceso = bajada.acceso,
				mensajeDelServidor = bajada.mensaje,
			)
		}

		if (bajada != null && bajada.acceso == AccesoAlConfig.NO_SE_SUPO) {
			// No echa a nadie, pero tiene que dejar rastro: es la diferencia
			// entre «el site está caído» y «la lista venía vacía».
			LiveLog.warn(
				"config.servidorNoPudo",
				"codigo" to bajada.codigo,
				"mensaje" to (bajada.mensaje ?: ""),
			)
		}

		val descargada = bajada?.cuerpo

		if (descargada != null) {
			val config = runCatching { LiveConfigParser.parse(descargada) }
				.getOrElse { fallo ->
					// Se conserva la caché: una lista vieja es mejor que ninguna.
					LiveLog.error("config.malformada", fallo, "url" to configUrl)
					null
				}

			if (config != null) {
				guardarCache(cacheFile, descargada)
				// **Dice si fue firmada**, y sin eso la lista por abonado no se
				// puede diagnosticar: el 01-ene, probándola en la tele virtual,
				// el canal excluido seguía saliendo y esta línea no permitía
				// distinguir «la app no mandó la sesión» de «el panel devolvió
				// la lista entera». Son dos fallos en dos proyectos distintos.
				LiveLog.info(
					"config.desdeRed",
					"canales" to config.channels.size,
					"firmada" to (cabecera != null),
				)
				return@withContext ConfigResult(config, ConfigOrigin.RED)
			}
		}

		desdeCache(cacheFile, ConfigOrigin.NINGUNO)
	}

	private fun desdeCache(cacheFile: File, siNoHay: ConfigOrigin): ConfigResult {
		if (!cacheFile.exists()) {
			LiveLog.warn("config.sinCache")
			return ConfigResult(null, siNoHay)
		}

		val edad = System.currentTimeMillis() - cacheFile.lastModified()
		val texto = runCatching { cacheFile.readText() }
			.getOrElse {
				LiveLog.error("config.cacheIlegible", it, "ruta" to cacheFile.path)
				return ConfigResult(null, siNoHay)
			}

		val config = runCatching { LiveConfigParser.parse(texto) }
			.getOrElse {
				// Si hasta la caché está corrupta, se borra: guardarla solo
				// garantiza repetir el mismo fallo en cada arranque.
				LiveLog.error("config.cacheCorrupta", it, "ruta" to cacheFile.path)
				cacheFile.delete()
				return ConfigResult(null, siNoHay)
			}

		LiveLog.warn(
			"config.desdeCache",
			"canales" to config.channels.size,
			"antiguedadHoras" to edad / 3_600_000,
		)
		return ConfigResult(config, ConfigOrigin.CACHE, edad)
	}

	/**
	 * El `error` que el servidor escribe en el cuerpo de un 401 o un 403.
	 *
	 * **Se lee con tope y sin fallar nunca.** Es un texto de diagnóstico: si no
	 * se puede leer —porque el cuerpo viene vacío, troceado o no es JSON— el
	 * veredicto que lo acompaña sigue siendo válido, y perderlo por una errata
	 * del servidor sería cambiar un aviso pobre por ninguna decisión.
	 */
	private fun mensajeDeError(conexion: HttpURLConnection): String? = runCatching {
		val cuerpo = conexion.errorStream?.bufferedReader()?.use { it.readText().take(ERROR_MAX) }
		cuerpo?.let { Regex("\"error\"\\s*:\\s*\"([^\"]*)\"").find(it)?.groupValues?.get(1) }
	}.getOrNull()

	/** Lo que una descarga devuelve: o un cuerpo, o un veredicto sobre el abonado. */
	private data class Bajada(
		val cuerpo: String?,
		val acceso: AccesoAlConfig,
		val codigo: Int,
		val mensaje: String?,
	)

	private fun descargar(configUrl: String, cabecera: String?): Bajada {
		val conexion = (URL(configUrl).openConnection() as HttpURLConnection).apply {
			// **Si el site sirve el `config.json` por HTTPS con Let's Encrypt,
			// aquí pasa lo mismo que con el registro:** una caja de Android 5.0
			// a 7.1.0 no trae ninguna raíz de ISRG, no valida la cadena y se
			// queda sin lista de canales sin dar error visible. Entra a
			// Jellyfin, consigue autorización y la sección aparece vacía.
			//
			// En la LAN lo normal es `http` y esto no hace nada; un ISP que
			// publique su site hacia fuera se llevaba el fallo entero.
			RegistryTrust.aplicarA(this, contexto)
			connectTimeout = LiveTuning.CONFIG_CONNECT_TIMEOUT_MS
			readTimeout = LiveTuning.CONFIG_READ_TIMEOUT_MS
			requestMethod = "GET"
			setRequestProperty("Accept", "application/json")
			// La cabecera sólo viaja si hay sesión con la que construirla; ver
			// `cabeceraDeSesion`. Sin ella, el servidor sirve la lista común.
			cabecera?.let { setRequestProperty("Authorization", it) }
			instanceFollowRedirects = true
		}

		try {
			val codigo = conexion.responseCode
			val acceso = clasificarAccesoAlConfig(codigo)
			if (acceso != AccesoAlConfig.OK) {
				// **No se lanza excepción.** Un 401 o un 403 son respuestas
				// válidas del contrato, no averías: traen la decisión de vuelta
				// para que la interfaz la aplique. Un `NO_SE_SUPO` sí es una
				// avería, pero tampoco se lanza, porque su tratamiento —seguir
				// con lo que había— es el mismo que ya tiene la caché.
				return Bajada(null, acceso, codigo, mensajeDeError(conexion))
			}

			// Un `config.json` de 120 canales ronda los 40 kB. Un cuerpo
			// desmesurado significa que la URL no apunta a lo que creemos —una
			// página de error, un portal cautivo— y leerlo entero en memoria en
			// una caja de 2 GB no es aceptable.
			//
			// La longitud declarada se mira primero porque permite cortar
			// **antes** de leer nada. Pero no basta: una respuesta troceada no
			// la declara, y ahí el único límite real es el de la lectura.
			val longitud = conexion.contentLength
			if (longitud > LiveTuning.CONFIG_MAX_BYTES) {
				error("el cuerpo declara $longitud bytes, máximo ${LiveTuning.CONFIG_MAX_BYTES}")
			}

			return Bajada(
				cuerpo = conexion.inputStream.bufferedReader().use { leerAcotado(it) },
				acceso = AccesoAlConfig.OK,
				codigo = codigo,
				mensaje = null,
			)
		} finally {
			conexion.disconnect()
		}
	}

	/**
	 * Lee hasta `CONFIG_MAX_BYTES` y falla si hay más.
	 *
	 * **Falla en vez de truncar.** Un JSON cortado a la mitad no es un JSON
	 * más corto: es basura que el analizador rechazaría igual, pero con un
	 * mensaje que no diría la causa. Mejor decir que el cuerpo era demasiado
	 * grande, que es lo que de verdad pasó.
	 *
	 * El tope cuenta **caracteres**, no bytes. Para un tope de 2 MB sobre un
	 * documento ASCII la diferencia no importa, y contar bytes exactos exigiría
	 * envolver el flujo antes de decodificar, que es más código para la misma
	 * protección.
	 */
	private fun leerAcotado(lector: java.io.Reader): String {
		val tope = LiveTuning.CONFIG_MAX_BYTES
		val salida = StringBuilder()
		val trozo = CharArray(8 * 1024)
		while (true) {
			val leidos = lector.read(trozo)
			if (leidos < 0) break
			if (salida.length + leidos > tope) {
				error("el cuerpo supera $tope bytes sin declararlo")
			}
			salida.appendRange(trozo, 0, leidos)
		}
		return salida.toString()
	}

	private fun guardarCache(cacheFile: File, texto: String) {
		runCatching {
			cacheFile.parentFile?.mkdirs()
			// Se escribe aparte y se renombra: un corte de luz a mitad de
			// escritura dejaría la caché truncada, y entonces la próxima vez no
			// habría ni red ni respaldo.
			val temporal = File(cacheFile.parentFile, cacheFile.name + ".tmp")
			temporal.writeText(texto)
			if (!temporal.renameTo(cacheFile)) {
				temporal.copyTo(cacheFile, overwrite = true)
				temporal.delete()
			}
		}.onFailure {
			LiveLog.error("config.cacheNoGuardada", it, "ruta" to cacheFile.path)
		}
	}
}
