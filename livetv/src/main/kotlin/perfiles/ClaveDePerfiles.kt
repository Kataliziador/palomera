package org.jellyfin.livetv.perfiles

/**
 * Con qué se guarda lo que el panel contestó sobre los perfiles.
 *
 * **Es la pareja site + cuenta, no el site solo, y eso costó una hora el
 * 26-dic.** La respuesta de la lista es de una cuenta: medido contra el panel
 * de la oficina, `GET /v1/perfiles` con el token de una cuenta sin contrato
 * devuelve `404 {"error":"esta cuenta no tiene perfiles"}`. Guardada bajo el
 * identificador del servidor, esa frase pasaba a hablar por **todas** las
 * cuentas del site: en un site donde unos contratos tienen perfiles y otros no
 * —que es el caso normal mientras se migra—, el primero que entrase sin ellos
 * le quitaba «¿Quién está viendo?» al titular que sí los tiene, sin que nada
 * avisara.
 *
 * La otra mitad: **sin cuenta no hay clave**. Una respuesta de la que no se
 * sabe de quién es no puede guardarse como si fuera del site entero; quien
 * pregunta se queda con el valor por defecto, que es el de siempre.
 *
 * El separador no es decorativo: sin él, («site-1», «0cuenta») y («site-10»,
 * «cuenta») caerían en la misma celda. Hay una prueba que lo fija.
 */
object ClaveDePerfiles {

	fun de(servidorId: String?, usuarioId: String?): String? {
		val site = servidorId?.trim().orEmpty()
		val cuenta = usuarioId?.trim().orEmpty()
		if (site.isEmpty() || cuenta.isEmpty()) return null
		return "$site$SEPARADOR$cuenta"
	}

	/** No aparece en un UUID de Jellyfin, que es lo que son las dos partes. */
	private const val SEPARADOR = "|"
}
