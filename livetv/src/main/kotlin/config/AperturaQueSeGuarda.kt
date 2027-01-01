package org.jellyfin.livetv.config

import java.net.URI

/**
 * Las piezas de apertura de un proveedor, listas para guardarse en disco.
 *
 * Es el resultado de [aperturaQueSeGuarda], y existe para que los dos caminos
 * que descubren un proveedor —la consulta por IP al arrancar y el código que el
 * abonado teclea— guarden **lo mismo y bajo la misma clave**.
 */
data class AperturaQueSeGuarda(
	/** El host del Jellyfin del site. Es como lo busca el arranque siguiente. */
	val clave: String,
	val logoUrl: String,
	val simboloUrl: String?,
	val nombreUrl: String?,
	val marca: MarcaEnDisco,
)

/**
 * Qué hay que guardar de [marca] para que la próxima apertura sea la del ISP.
 *
 * Devuelve `null` cuando no hay nada que guardar, y eso no es un fallo: un
 * registro que todavía no manda los campos de apertura produce exactamente el
 * comportamiento de antes.
 *
 * **Por qué el host y no la URL entera:** es lo único que el arranque siguiente
 * conoce. Ahí la dirección sale de la sesión guardada, que puede llevar ruta o
 * puerto distintos de los que mandó el registro; el host es lo que no cambia.
 *
 * **Y por qué esta función existe:** hasta el 29-dic esta decisión estaba escrita
 * dentro de `StartupActivity`, en el camino de la consulta por IP, y el camino
 * del código no guardaba nada. Un abonado cuyo site no tiene la IP registrada
 * entraba con código y veía el logo de Palomera **en todos sus arranques**,
 * teniendo su ISP logo y efecto. Compartir la decisión es lo que impide que los
 * dos caminos se separen otra vez.
 */
fun aperturaQueSeGuarda(serverUrl: String?, marca: Brand?): AperturaQueSeGuarda? {
	val logo = marca?.logoAperturaUrl ?: return null
	val clave = serverUrl
		?.let { runCatching { URI(it).host }.getOrNull() }
		?.takeIf { it.isNotBlank() }
		?: return null
	return AperturaQueSeGuarda(
		clave = clave,
		logoUrl = logo,
		simboloUrl = marca.simboloAperturaUrl,
		nombreUrl = marca.nombreAperturaUrl,
		marca = MarcaEnDisco(marca.animacion, marca.accent),
	)
}
