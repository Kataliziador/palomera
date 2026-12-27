package org.jellyfin.livetv.perfiles

import android.content.Context
import org.jellyfin.livetv.diagnostics.LiveLog

/**
 * En qué perfil está esta caja ahora mismo, por site.
 *
 * **Para qué, y lo vio una prueba el 22-dic.** Elegir el perfil en el que ya
 * estás daba «no se pudo entrar»: la sesión de Jellyfin ya era la de ese
 * usuario, y `SessionRepository.switchCurrentSession` contesta `NotAttempted`
 * cuando el usuario pedido es el actual. Un no-cambio no es un fallo, pero
 * llegaba como tal hasta la pantalla — y desde ese día esa pantalla es **la
 * primera que ve el abonado al abrir la app**, así que el error salía en la
 * puerta.
 *
 * **Por qué aquí y no preguntándoselo al panel:** el panel no lo dice. La lista
 * de perfiles no trae cuál es el de esta caja, y pedir una ruta nueva al
 * contrato por esto sería cambiar cinco proyectos para ahorrar un booleano
 * local.
 *
 * Se indexa **por servidor**, por lo mismo que la caché de canales (`CLAUDE.md`
 * §6): una caja que cambia de site no hereda el perfil del anterior.
 */
class PerfilDeLaCaja(context: Context) {

	private val prefs = context.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE)

	/** El perfil en el que entró esta caja la última vez, o `null`. */
	fun actual(servidorId: String?): String? {
		if (servidorId.isNullOrBlank()) return null
		return prefs.getString(servidorId, null)
	}

	/**
	 * Apunta el perfil al que se acaba de entrar.
	 *
	 * Sólo se llama **cuando el cambio salió bien**: apuntarlo antes dejaría a
	 * la caja creyendo que está en un perfil al que no llegó a entrar, y el
	 * siguiente intento se saltaría el cambio de verdad.
	 */
	fun recuerda(servidorId: String?, perfilId: String?) {
		if (servidorId.isNullOrBlank() || perfilId.isNullOrBlank()) return
		if (prefs.getString(servidorId, null) == perfilId) return
		prefs.edit().putString(servidorId, perfilId).apply()
		LiveLog.info("perfiles.cajaEnPerfil", "servidor" to servidorId, "perfil" to perfilId)
	}

	/** La caja deja de estar en ningún perfil: al cerrar sesión o borrar el site. */
	fun olvida(servidorId: String?) {
		if (servidorId.isNullOrBlank()) return
		// **El desbloqueo de adultos se cae con el perfil** (§7), y se tira aquí
		// porque éste es el único sitio por el que pasan las dos salidas: cerrar
		// sesión y cambiar de perfil.
		olvidaDesbloqueoDeAdultos(servidorId)
		if (!prefs.contains(servidorId)) return
		prefs.edit().remove(servidorId).apply()
	}

	/**
	 * Cuándo se desbloqueó la biblioteca de adultos en esta caja, o nulo.
	 *
	 * **Es una pista para saber qué botón enseñar**, no un permiso: quien abre y
	 * cierra de verdad es el panel, en la política de Jellyfin. Ver
	 * [VentanaDeAdultos].
	 *
	 * Va por servidor y no por perfil a propósito: el desbloqueo **se cae al
	 * cambiar de perfil** (§7), y es [olvida] quien lo tira, en el mismo sitio
	 * donde se olvida el perfil. Guardarlo por perfil haría que volver al
	 * anterior reviviera una ventana que el panel ya cerró.
	 */
	fun desbloqueoDeAdultos(servidorId: String?): Long? {
		if (servidorId.isNullOrBlank()) return null
		return prefs.getLong(CLAVE_ADULTOS + servidorId, 0L).takeIf { it > 0L }
	}

	fun recuerdaDesbloqueoDeAdultos(servidorId: String?, cuando: Long) {
		if (servidorId.isNullOrBlank()) return
		prefs.edit().putLong(CLAVE_ADULTOS + servidorId, cuando).apply()
		LiveLog.info("perfiles.adultosDesbloqueados", "servidor" to servidorId)
	}

	fun olvidaDesbloqueoDeAdultos(servidorId: String?) {
		if (servidorId.isNullOrBlank()) return
		if (!prefs.contains(CLAVE_ADULTOS + servidorId)) return
		prefs.edit().remove(CLAVE_ADULTOS + servidorId).apply()
	}

	private companion object {
		const val ARCHIVO = "livetv.perfiles.caja"

		/**
		 * Prefijo propio para que la marca de adultos no choque con la clave
		 * del perfil, que es el id del servidor pelado.
		 */
		const val CLAVE_ADULTOS = "adultos."
	}
}
