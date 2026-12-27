package org.jellyfin.livetv.perfiles

import android.content.Context
import org.jellyfin.livetv.diagnostics.LiveLog

/**
 * Qué sites han servido perfiles, recordado entre arranques.
 *
 * Existe porque [ElectorDeCuentas] necesita saberlo **antes** de que haya
 * sesión con la que preguntarlo, y esa pregunta es circular: el token sale de
 * la cuenta que la pantalla de cuentas elige.
 *
 * **Indexado por servidor de Jellyfin y cuenta** (ver [ClaveDePerfiles]), no
 * por dirección: igual que el caché del `config.json` (`CLAUDE.md` §6), un site
 * que cambia de dirección no pierde lo aprendido y dos sites no se mezclan. La
 * cuenta entró el 26-dic, porque la respuesta del panel es de una cuenta y
 * guardarla por site la hacía hablar por todas.
 *
 * **Se olvida en cuanto deja de ser cierto.** Si el panel contesta que ya no
 * hay perfiles, la marca cae y la pantalla de cuentas vuelve: un abonado al
 * que su proveedor le quitó los perfiles tiene que poder elegir cuenta otra
 * vez, y una marca vieja se lo impediría sin que nada avisara.
 */
class SitiosConPerfiles(context: Context) {

	private val prefs = context.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE)

	/** Si la última vez que se preguntó, este site sirvió perfiles a esta cuenta. */
	fun sirve(servidorId: String?, usuarioId: String?): Boolean {
		val clave = ClaveDePerfiles.de(servidorId, usuarioId) ?: return false
		return prefs.getBoolean(clave, false)
	}

	/**
	 * Apunta lo que el panel acaba de contestar.
	 *
	 * Sólo se llama con una respuesta que **se entendió**: un «no contesta» no
	 * es un «no hay perfiles», y tratarlo como tal devolvería la pantalla de
	 * cuentas cada vez que la red tosiera. Es la misma distinción que la app ya
	 * hace en la puerta de la sesión (`CLAUDE.md` §4.7, arreglo del 28-oct).
	 */
	fun recuerda(servidorId: String?, usuarioId: String?, sirve: Boolean) {
		val clave = ClaveDePerfiles.de(servidorId, usuarioId) ?: return
		if (prefs.getBoolean(clave, false) == sirve) return
		prefs.edit().putBoolean(clave, sirve).apply()
		LiveLog.info(
			"perfiles.sitioRecordado",
			"servidor" to servidorId,
			"cuenta" to usuarioId,
			"sirve" to sirve,
		)
	}

	private companion object {
		const val ARCHIVO = "livetv.perfiles.sitios"
	}
}
