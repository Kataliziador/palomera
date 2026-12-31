package org.jellyfin.androidtv.auth.model

import java.net.URI

/**
 * ¿A esta petición del reproductor le toca la credencial de la sesión?
 *
 * **El fallo que arregla, medido el 31-dic en el Android TV virtual.** La
 * reproducción directa de una película se pide con
 * `/Videos/<id>/stream?container=…&static=true&…` y **sin ninguna credencial**:
 * ni en la dirección ni en las cabeceras, porque el reproductor usa un cliente
 * de OkHttp pelado (`PlaybackModule`) y el servidor la sirve igual —comprobado,
 * HTTP 206 pidiéndola sin token—. Funciona en casa y **no funciona desde
 * internet**: la puerta de la v21 pregunta por la sesión con `forward_auth`
 * contra `/Users/Me` para todo `/Videos*`, `/Audio*` y `/LiveTv/Live*`.
 *
 * La transcodificada y los subtítulos **ya llevaban** `ApiKey` en la dirección
 * —los pone el propio servidor—, así que ésos pasaban y no cambian.
 *
 * **Por qué una función aparte y con pruebas:** equivocarse cuesta en los dos
 * sentidos. De menos, la película no abre desde fuera. De más, la credencial
 * del abonado viaja a un host que no es el suyo: `PlaybackManager` reproduce
 * `source.path` tal cual cuando la fuente es remota, y eso puede apuntar a
 * cualquier sitio.
 *
 * La regla es la mínima que sirve: **mismo esquema, mismo host y mismo
 * puerto** que el servidor al que el abonado entró. Un `http://` hacia un site
 * que es `https://` no la recibe, porque sería mandar el token en claro.
 */
fun esElMismoSitio(urlPeticion: String, urlDelServidor: String?): Boolean {
	val peticion = aOrigen(urlPeticion) ?: return false
	val servidor = aOrigen(urlDelServidor ?: return false) ?: return false
	return peticion == servidor
}

/** Esquema, host y puerto efectivo, en minúsculas; `null` si no se puede leer. */
private fun aOrigen(url: String): Triple<String, String, Int>? = runCatching {
	val uri = URI(url.trim())
	val esquema = uri.scheme?.lowercase() ?: return null
	val host = uri.host?.lowercase() ?: return null
	val puerto = when {
		uri.port != -1 -> uri.port
		esquema == "https" -> 443
		esquema == "http" -> 80
		else -> return null
	}
	Triple(esquema, host, puerto)
}.getOrNull()
