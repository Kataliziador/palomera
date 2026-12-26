package org.jellyfin.livetv.perfiles

import android.content.Context
import org.jellyfin.livetv.LiveTuning
import org.jellyfin.livetv.config.RegistryTrust
import org.jellyfin.livetv.config.ServiceUrl
import org.jellyfin.livetv.diagnostics.LiveLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.Reader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Lo que la app sabe tras preguntar por los perfiles.
 *
 * Lleva **siempre** un [acceso], tenga lista o no, porque la interfaz no decide
 * a partir de «vino nula»: decide a partir de qué dijo el panel. Esa diferencia
 * es la que separa «este contrato está suspendido» de «el panel no contestó», y
 * es la que se trató como una sola cosa en los dos defectos de la puerta de la
 * sesión (§9 del contrato, y `AccesoAPerfiles`).
 */
data class ResultadoDePerfiles(
	val lista: ListaDePerfiles?,
	val acceso: AccesoAPerfiles,
	val codigo: Int? = null,
	/** Segundos que pide esperar un 423, si los dijo. */
	val reintentarEnS: Int? = null,
)

/**
 * Pide la lista de perfiles al mismo sitio del que ya sale la lista de canales.
 *
 * **Ni una dirección nueva ni nada que el abonado tenga que escribir**
 * (`PERFILES_SCHEMA.md` §2): se deriva del host de Jellyfin con el mismo puerto
 * que el `config.json`, `LiveTuning.CHANNEL_SERVICE_PORT`.
 *
 * **No cachea, y es deliberado.** La lista de canales se cachea porque sin ella
 * no hay televisión; ésta no, porque una lista vieja de perfiles tiene ya su
 * propio remedio en el contrato —el **404** dice «ese perfil ya no existe» y la
 * app vuelve a pedirla (§9)—. Guardarla añadiría una segunda fuente de verdad
 * para el mismo dato y un camino por el que enseñar un perfil que el titular
 * borró hace una semana.
 *
 * Sin dependencias nuevas (regla 11): `HttpURLConnection` y el mismo `Json` del
 * lector.
 */
class PerfilesRepository(context: Context) {

	private val contexto = context.applicationContext

	/**
	 * @param direccionJellyfin la del servidor al que el abonado entró; de ahí
	 *   sale el host, y el puerto lo pone la convención.
	 * @param cabecera el `Authorization` de Jellyfin. **Sin él no se pregunta**:
	 *   este servicio recibe escrituras y sólo acepta tokens del contrato (§2),
	 *   así que preguntar sin cabecera sería gastar una petición para que
	 *   conteste 401 y mandar al abonado a la pantalla del código.
	 */
	suspend fun cargar(
		direccionJellyfin: String?,
		cabecera: String?,
		/**
		 * `esquema://host:puerto` del servicio del que salió la lista de
		 * canales, si se sabe. **Precede a la derivación por convención**, para
		 * que las dos rutas no acaben en servicios distintos: medido el 22-dic,
		 * en la oficina `/v1/perfiles` lo sirve el 8095 y el 8097 da 404.
		 */
		baseDelServicio: String? = null,
	): ResultadoDePerfiles = withContext(Dispatchers.IO) {
		if (cabecera.isNullOrBlank()) {
			LiveLog.warn("perfiles.sinCabecera")
			return@withContext ResultadoDePerfiles(null, AccesoAPerfiles.NO_SE_SUPO)
		}

		val url = baseDelServicio?.let { it + RUTA }
			?: ServiceUrl.configDesdeServidor(
				direccionJellyfin,
				LiveTuning.CHANNEL_SERVICE_PORT,
				RUTA,
			)
		if (url == null) {
			LiveLog.warn("perfiles.sinUrl", "direccion" to direccionJellyfin)
			return@withContext ResultadoDePerfiles(null, AccesoAPerfiles.NO_SE_SUPO)
		}

		val bajada = runCatching { descargar(url, cabecera) }.getOrElse { fallo ->
			// **No se lanza.** Una caja encendida antes que su router no puede
			// quedarse sin perfiles con un error en pantalla: se sigue con el
			// perfil activo, que es lo que dice la fila del 503.
			LiveLog.warn(
				"perfiles.noSePudoPedir",
				"url" to url,
				"fallo" to (fallo.message ?: fallo::class.java.simpleName),
			)
			return@withContext ResultadoDePerfiles(null, AccesoAPerfiles.NO_SE_SUPO)
		}

		if (bajada.acceso != AccesoAPerfiles.OK) {
			// **Con la URL.** Sin ella, un 404 no distingue «el panel dice que
			// esta cuenta no tiene perfiles» de «se preguntó al puerto
			// equivocado y ahí no existe la ruta», y las dos acaban en
			// `SIN_PERFILES`: la pantalla no sale y nada dice por qué. Costó
			// una hora el 26-dic, con las dos respuestas delante.
			LiveLog.warn(
				"perfiles.acceso",
				"url" to url,
				"codigo" to bajada.codigo,
				"decision" to bajada.acceso.name,
			)
			return@withContext ResultadoDePerfiles(
				lista = null,
				acceso = bajada.acceso,
				codigo = bajada.codigo,
				reintentarEnS = bajada.reintentarEnS,
			)
		}

		val lista = runCatching { PerfilesParser.parse(bajada.cuerpo.orEmpty()) }
			.getOrElse { fallo ->
				// Una respuesta que no se entiende **no** es un 401. Es un panel
				// que contestó algo raro, y el remedio es el mismo que el del
				// 503: seguir con lo que hay.
				LiveLog.warn("perfiles.respuestaIlegible", "motivo" to fallo.message)
				return@withContext ResultadoDePerfiles(null, AccesoAPerfiles.NO_SE_SUPO, bajada.codigo)
			}

		ResultadoDePerfiles(lista, AccesoAPerfiles.OK, bajada.codigo)
	}

	private data class Bajada(
		val cuerpo: String?,
		val acceso: AccesoAPerfiles,
		val codigo: Int,
		val reintentarEnS: Int?,
	)

	private fun descargar(url: String, cabecera: String): Bajada {
		val conexion = (URL(url).openConnection() as HttpURLConnection).apply {
			// Lo mismo que para el `config.json`: una caja de Android 5 a 7.1 no
			// trae ninguna raíz de ISRG, y un site publicado con Let's Encrypt
			// la dejaría sin perfiles sin dar error visible.
			RegistryTrust.aplicarA(this, contexto)
			connectTimeout = LiveTuning.CONFIG_CONNECT_TIMEOUT_MS
			readTimeout = LiveTuning.CONFIG_READ_TIMEOUT_MS
			requestMethod = "GET"
			setRequestProperty("Accept", "application/json")
			setRequestProperty("Authorization", cabecera)
			instanceFollowRedirects = true
		}

		try {
			val codigo = conexion.responseCode
			val acceso = AccesoAPerfiles.deLaLista(codigo)
			if (acceso != AccesoAPerfiles.OK) {
				return Bajada(null, acceso, codigo, reintentarEnS(conexion))
			}

			val longitud = conexion.contentLength
			if (longitud > MAX_BYTES) {
				error("el cuerpo declara $longitud bytes, máximo $MAX_BYTES")
			}

			return Bajada(
				cuerpo = conexion.inputStream.bufferedReader().use { leerAcotado(it) },
				acceso = AccesoAPerfiles.OK,
				codigo = codigo,
				reintentarEnS = null,
			)
		} finally {
			conexion.disconnect()
		}
	}

	/**
	 * El `Retry-After` de un 423, en segundos.
	 *
	 * Sólo se acepta la forma numérica. La forma con fecha existe en HTTP, pero
	 * depende del reloj de la caja, y una tele que va media hora adelantada
	 * convertiría «espera 15 minutos» en «ya puedes» — justo en el campo que
	 * protege un PIN de cuatro cifras.
	 */
	private fun reintentarEnS(conexion: HttpURLConnection): Int? =
		conexion.getHeaderField("Retry-After")?.trim()?.toIntOrNull()?.takeIf { it > 0 }

	/** Igual que el del `config.json`: falla en vez de truncar. */
	private fun leerAcotado(lector: Reader): String {
		val salida = StringBuilder()
		val trozo = CharArray(8 * 1024)
		while (true) {
			val leidos = lector.read(trozo)
			if (leidos < 0) break
			if (salida.length + leidos > MAX_BYTES) error("el cuerpo supera $MAX_BYTES bytes sin declararlo")
			salida.appendRange(trozo, 0, leidos)
		}
		return salida.toString()
	}

	private companion object {
		const val RUTA = "/v1/perfiles"

		/**
		 * Cinco perfiles con nombre y avatar no llegan a 2 kB.
		 *
		 * El tope es mucho más bajo que el del `config.json` —2 MB para 120
		 * canales— porque aquí un cuerpo grande sólo puede significar que la URL
		 * no apunta a lo que creemos: un portal cautivo o una página de error.
		 */
		const val MAX_BYTES = 64 * 1024
	}
}
