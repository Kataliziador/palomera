package org.jellyfin.livetv.config

import android.content.Context
import org.jellyfin.livetv.diagnostics.LiveLog

/**
 * Qué sites han declarado que tienen panel de abonados.
 *
 * Existe por una circularidad: para pedir el `config.json` **con** cabecera hay
 * que saber si este site la quiere, y quien lo dice es el propio
 * `config.json` — que para leerlo sin riesgo se pide **sin** cabecera. Así que
 * lo que el site declaró una vez se apunta aquí y vale para la vez siguiente,
 * igual que `SitiosConPerfiles` hace con los perfiles.
 *
 * La clave es el **identificador del servidor de Jellyfin**, no su dirección,
 * por lo mismo que la caché del `config.json` (`CLAUDE.md` §6): cambiar de
 * dirección no debe borrar lo aprendido, y cambiar de site no debe heredarlo.
 *
 * **Sólo se apunta lo que se entendió.** Un site que no contesta no es un site
 * sin panel; tratarlo como tal quitaría los perfiles cada vez que la red
 * tosiera, que es la misma distinción que la app ya hace en la puerta de la
 * sesión.
 */
class SitiosConPanel(context: Context) {

	private val prefs = context.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE)

	/** Lo que este site declaró la última vez, o `null` si nunca dijo nada. */
	fun declarado(servidorId: String?): Boolean? {
		val clave = servidorId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
		if (!prefs.contains(clave)) return null
		return prefs.getBoolean(clave, false)
	}

	/** Apunta lo que el `config.json` acaba de traer. */
	fun recuerda(servidorId: String?, declarado: Boolean?) {
		val clave = servidorId?.trim()?.takeIf { it.isNotEmpty() } ?: return
		// **La regla vive en `recordarDeclarado`, con pruebas**, porque es la
		// misma que leen Roku y las smart TV y porque aquí dentro no se podía
		// ejercitar sin un `Context`. En resumen: un `config.json` que no trae
		// el campo **no borra** lo aprendido —una versión vieja del servicio no
		// puede desactivar el panel de un site que lo tenía— y el `false`
		// explícito sí, que es como se apaga.
		val previo = declarado(servidorId)
		val nuevo = recordarDeclarado(previo = previo, llegado = declarado) ?: return
		if (prefs.contains(clave) && prefs.getBoolean(clave, false) == nuevo) return
		prefs.edit().putBoolean(clave, nuevo).apply()
		LiveLog.info("config.panelDelSite", "servidor" to servidorId, "listaPorAbonado" to nuevo)
	}

	private companion object {
		const val ARCHIVO = "livetv.sitios.panel"
	}
}
