package org.jellyfin.livetv.perfiles

/**
 * Cuánto dura un desbloqueo de adultos, y qué botón toca enseñar (§7).
 *
 * ## Esto no abre ni cierra nada
 *
 * Quien abre y cierra de verdad es **el panel**, metiendo o quitando la
 * biblioteca `Adultos` de la política de Jellyfin del perfil. El contrato lo
 * dice sin rodeos: el plazo «es lo único que manda», y los otros tres cierres
 * —cambiar de perfil, cerrar la app, el botón— son ayudas.
 *
 * Así que lo único que decide esto es **qué botón ve el abonado**. Y por eso se
 * equivoca siempre hacia cerrado: ofrecer «Ver adultos» cuando ya estaba
 * desbloqueado cuesta un PIN de más; ofrecer «Bloquear» sobre una ventana
 * vencida es un botón que no hace nada, que es peor — el abonado lo pulsa, no
 * pasa nada visible, y deja de fiarse de la pantalla.
 */
object VentanaDeAdultos {

	/** Dos horas, de §7 del contrato. */
	const val DURACION_MS: Long = 2L * 60 * 60 * 1000

	/**
	 * ¿Sigue abierta la ventana que se abrió en [desbloqueadoEn]?
	 *
	 * **Un desbloqueo en el futuro cierra**, y no es un caso de laboratorio: una
	 * caja sin red arranca en 1970 y salta cuando NTP contesta, así que lo
	 * guardado puede quedar por delante del reloj. Con la resta en negativo,
	 * «abierta» diría que sí durante horas. Vale lo mismo que para el bloqueo
	 * por intentos: lo que depende del reloj de la caja no puede dar permisos.
	 */
	fun abierta(desbloqueadoEn: Long?, ahora: Long): Boolean {
		if (desbloqueadoEn == null) return false
		val pasado = ahora - desbloqueadoEn
		return pasado in 0 until DURACION_MS
	}
}
