package org.jellyfin.livetv.config

import android.content.Context
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.livetv.LiveTuning
import org.jellyfin.livetv.diagnostics.LiveLog
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * El logo de apertura del ISP, guardado en la caja.
 *
 * **Tiene archivo propio y no la caché de imágenes de la app**, y la razón es
 * la que hace que la apertura sirva de algo: la de Coil descarta por
 * antigüedad, así que el día que se llene con carátulas de películas la
 * apertura se quedaría sin logo **justo en el arranque sin red**, que es
 * precisamente cuando tiene que funcionar. Esto se guarda como la caché del
 * registro, al lado y con la misma regla.
 *
 * **Indexado por host**, igual que la autorización y la marca (`CLAUDE.md` §6):
 * una caja que cambia de site no hereda el logo del anterior.
 *
 * **El nombre lleva el hash de la URL** porque el contrato pide nombres
 * inmutables (`REGISTRY_SCHEMA.md` §3): si el ISP sube un logo nuevo cambia la
 * URL, cambia el nombre y la caja se lo baja. Reemplazar el archivo
 * conservando el nombre dejaría a las cajas enseñando el viejo durante días, y
 * con esto no puede pasar.
 */
class CacheDeApertura(private val contexto: Context) {

	private val directorio = File(contexto.filesDir, "livetv")

	private fun sanear(host: String) = host.replace(Regex("[^A-Za-z0-9._-]"), "_").take(64)

	private fun huella(url: String): String {
		val bytes = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
		return bytes.take(8).joinToString("") { "%02x".format(it) }
	}

	internal fun archivoDe(host: String, url: String, pieza: Pieza = Pieza.LOGO) =
		File(directorio, "${pieza.prefijo}-${sanear(host)}-${huella(url)}.png")

	/**
	 * Las tres piezas que puede tener una apertura.
	 *
	 * El logo entero es lo único obligatorio. El símbolo y el nombre son para
	 * los efectos que los mueven por separado —el símbolo entra, se corre y el
	 * nombre sale de detrás—, y sin ellos el efecto se aplica al logo entero.
	 */
	enum class Pieza(val prefijo: String) {
		LOGO("apertura"),
		SIMBOLO("aperturasim"),
		NOMBRE("aperturanom"),
	}

	/**
	 * El logo listo para pintar, o nulo.
	 *
	 * Nunca descarga: esto es lo que la pantalla de arranque pregunta, y la
	 * pantalla de arranque no puede esperar a la red.
	 */
	fun guardado(host: String, url: String?): File? {
		if (url.isNullOrBlank()) return null
		val archivo = archivoDe(host, url)
		return if (archivo.isFile && archivo.length() > 0) archivo else null
	}

	/**
	 * El logo guardado de ese host, **sin saber de qué URL vino**.
	 *
	 * Hace falta y no es un atajo: la marca que resuelve el selector de
	 * proveedor por IP **no se guarda en ningún sitio** —la caché del registro
	 * es la de la autorización, que es otra pregunta—, así que al siguiente
	 * arranque nadie recuerda la URL y preguntar otra vez era volver a
	 * depender de la red. Medido el 28-dic en la Android TV virtual: con el
	 * registro apagado, la segunda apertura salía sin marca teniendo el PNG
	 * en el disco.
	 *
	 * El archivo lleva el hash de la URL en el nombre, así que buscar por host
	 * no pierde la inmutabilidad: un logo nuevo es un nombre nuevo.
	 */
	/**
	 * ¿Esta caja ya tiene guardado el logo de apertura de **algún** ISP?
	 *
	 * Se pregunta **antes de pintar el primer cuadro**, para no enseñar
	 * Palomera a quien ya tiene marca propia (ver `loQueSePinta`). Por eso no
	 * pide el host: averiguarlo exige leer la sesión, y eso tardó 2 s en la
	 * Skyworth —medido el 28-dic—, mucho más que la pantalla en aparecer.
	 * Listar un directorio con tres archivos no se nota.
	 *
	 * La imprecisión que admite es a favor de lo seguro: una caja que cambió
	 * de site espera unos cuadros con el fondo y acaba en Palomera, que es
	 * exactamente lo que habría visto de todas formas.
	 */
	/** Dónde se guarda cómo animar el logo de este site. */
	private fun fichaDe(host: String) = File(directorio, "marca-${sanear(host)}.txt")

	/**
	 * Guarda **con el PNG** cómo hay que animarlo.
	 *
	 * Sin esto el arranque siguiente dibuja el logo plano, que es lo que pasó
	 * el 29-dic: ver [MarcaEnDisco]. Un fallo de escritura no se traga —queda
	 * en el registro— pero tampoco rompe nada: se pierde el efecto, no el logo.
	 */
	/**
	 * Guarda de una vez las cuatro piezas que decide [aperturaQueSeGuarda].
	 *
	 * Está aquí y no en cada pantalla porque **las dos que descubren un
	 * proveedor tienen que guardar lo mismo**: la consulta por IP del arranque
	 * y el código que teclea el abonado. Hasta el 29-dic sólo guardaba la
	 * primera, y quien entraba con código no veía nunca la marca de su ISP.
	 */
	suspend fun guarda(apertura: AperturaQueSeGuarda) = withContext(Dispatchers.IO) {
		asegura(apertura.clave, apertura.logoUrl)
		// El símbolo y el nombre van detrás del logo a propósito: lo que no
		// llegue deja el efecto aplicándose al logo entero, que se ve peor que
		// lo pedido y muchísimo mejor que no verse.
		asegura(apertura.clave, apertura.simboloUrl, Pieza.SIMBOLO)
		asegura(apertura.clave, apertura.nombreUrl, Pieza.NOMBRE)
		// **Y cómo animarlo, que es la otra mitad.** Sin esta línea el arranque
		// siguiente —que es el que de verdad usa lo guardado— dibuja el logo
		// plano. Ver [MarcaEnDisco].
		guardaLaMarca(apertura.clave, apertura.marca)
	}

	fun guardaLaMarca(host: String, marca: MarcaEnDisco) {
		runCatching {
			directorio.mkdirs()
			fichaDe(host).writeText(marca.aTexto())
		}.onFailure {
			LiveLog.warn("marca.fichaNoSeGuardo", "detalle" to (it.message ?: it::class.simpleName))
		}
	}

	/** Lo guardado por [guardaLaMarca], o `null` si esta caja no lo tiene. */
	fun marcaDe(host: String): MarcaEnDisco? =
		marcaEnDiscoDe(runCatching { fichaDe(host).takeIf { it.isFile }?.readText() }.getOrNull())

	fun hayAlguno(): Boolean =
		directorio.listFiles { f -> f.name.startsWith(Pieza.LOGO.prefijo + "-") }?.isNotEmpty() == true

	fun guardadoDe(host: String, pieza: Pieza = Pieza.LOGO): File? {
		val prefijo = "${pieza.prefijo}-${sanear(host)}-"
		return directorio.listFiles()
			?.filter { it.isFile && it.name.startsWith(prefijo) && it.name.endsWith(".png") && it.length() > 0 }
			?.maxByOrNull { it.lastModified() }
	}

	/**
	 * Descarga el logo si no está, lo valida y lo guarda. Para el **próximo**
	 * arranque, no para éste.
	 *
	 * Se escribe en un temporal y se renombra, por lo mismo que el XMLTV y la
	 * caché del `config.json`: un corte a mitad de escritura dejaría un PNG
	 * truncado, y entonces no habría ni red ni respaldo.
	 *
	 * **No lanza nunca.** Un logo que no se pudo bajar deja la apertura en
	 * Palomera, que es un resultado correcto, no un error que el abonado deba
	 * ver.
	 */
	fun asegura(host: String, url: String?, pieza: Pieza = Pieza.LOGO) {
		if (url.isNullOrBlank()) return
		val destino = archivoDe(host, url, pieza)
		if (destino.isFile && destino.length() > 0) return

		runCatching { descargar(url, destino) }.onFailure {
			LiveLog.warn("marca.aperturaNoDescargada", "host" to host, "motivo" to (it.message ?: it::class.java.simpleName))
		}
	}

	private fun descargar(url: String, destino: File) {
		directorio.mkdirs()
		val temporal = File(destino.parentFile, destino.name + ".tmp")

		val conexion = (URL(url).openConnection() as HttpURLConnection).apply {
			// El logo de apertura lo sirve el registro, que va por HTTPS y es
			// nuestro: es exactamente el caso para el que existe esta
			// confianza, y sin ella una caja anterior a 7.1.1 se quedaría sin
			// marca para siempre.
			RegistryTrust.aplicarA(this, contexto)
			connectTimeout = LiveTuning.EPG_CONNECT_TIMEOUT_MS
			readTimeout = LiveTuning.EPG_READ_TIMEOUT_MS
			requestMethod = "GET"
			setRequestProperty("Accept", "image/png")
			instanceFollowRedirects = true
		}

		try {
			val codigo = conexion.responseCode
			if (codigo !in 200..299) error("HTTP $codigo")

			var leidos = 0L
			temporal.outputStream().use { salida ->
				conexion.inputStream.use { entrada ->
					val bloque = ByteArray(16 * 1024)
					while (true) {
						val n = entrada.read(bloque)
						if (n <= 0) break
						leidos += n
						// Se corta **mientras se baja**, no al final: el tope
						// existe para no gastar la red del ISP ni el disco de
						// la caja, y comprobarlo después ya habría gastado las
						// dos cosas.
						if (leidos > LiveTuning.APERTURA_MAX_BYTES) error("pesa más de ${LiveTuning.APERTURA_MAX_BYTES} bytes")
						salida.write(bloque, 0, n)
					}
				}
			}

			val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
			BitmapFactory.decodeFile(temporal.absolutePath, medidas)

			if (!logoDeAperturaValido(leidos, medidas.outWidth, medidas.outHeight)) {
				LiveLog.warn(
					"marca.aperturaDescartada",
					"bytes" to leidos,
					"ancho" to medidas.outWidth,
					"alto" to medidas.outHeight,
				)
				error("no cumple los límites")
			}

			if (!temporal.renameTo(destino)) error("no se pudo renombrar")

			// **El anterior se borra.** El nombre lleva el hash de la URL, así
			// que un logo nuevo no pisa al viejo — y sin esto la caja iría
			// acumulando un PNG por cada vez que el ISP cambie su marca, y
			// `guardadoDe` tendría que adivinar cuál vale.
			directorio.listFiles()
				?.filter { it.isFile && it != destino && it.name.endsWith(".png") }
				?.filter { it.name.startsWith(destino.name.substringBeforeLast('-') + "-") }
				?.forEach { it.delete() }
			LiveLog.info("marca.aperturaGuardada", "bytes" to leidos, "ancho" to medidas.outWidth, "alto" to medidas.outHeight)
		} finally {
			temporal.delete()
			conexion.disconnect()
		}
	}
}
