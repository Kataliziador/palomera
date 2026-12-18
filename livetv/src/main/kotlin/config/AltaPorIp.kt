package org.jellyfin.livetv.config

/**
 * Qué hace la app al arrancar, según lo que conteste el registro.
 *
 * **Esto es una decisión, no una pantalla**, y vive aparte por lo mismo que
 * `LiberarTele.kt`: equivocarse cuesta en los dos sentidos. **Entrar de más**
 * mete a una caja en el site de otro ISP; **entrar de menos** le pide a un
 * abonado que confirme el nombre de su propio proveedor, que es la pregunta
 * que el 18-dic se quitó por no tener más que una respuesta posible.
 */
sealed interface AltaDecidida {
	/** La red es de un ISP con contrato: se entra sin preguntar nada. */
	data class EntrarEn(val proveedor: Proveedor) : AltaDecidida

	/**
	 * La red es de ese ISP, pero en esta caja alguien ya dijo que no es suyo.
	 * Se le pregunta en vez de entrar sola: sin esto, su caja volvería a
	 * entrar en el mismo site en cada arranque y el abonado no tendría forma
	 * de romper el bucle.
	 */
	data class Preguntar(val proveedor: Proveedor) : AltaDecidida

	/**
	 * No se pudo resolver por red. **No es un fallo**: es la ruta del
	 * código y la de la dirección a mano, que `CLAUDE.md` §6 exige que
	 * sigan existiendo porque hay cajas que llegan a la red del ISP y no a
	 * internet.
	 */
	data object PedirCodigo : AltaDecidida
}

/**
 * @param rechazados ids de proveedores que en **esta** caja se marcaron como
 *   «no soy de este cliente». Es por id y no un interruptor global, para que
 *   una caja que se mude a la red de otro ISP siga entrando sola allí.
 */
fun decidirAlta(respuesta: RespuestaProveedor, rechazados: Set<String>): AltaDecidida =
	when (respuesta) {
		is RespuestaProveedor.Encontrado ->
			if (respuesta.proveedor.id in rechazados) AltaDecidida.Preguntar(respuesta.proveedor)
			else AltaDecidida.EntrarEn(respuesta.proveedor)

		// Los tres casos restantes son el mismo para el alta: no hay
		// proveedor que ofrecer, así que se pide el código. La diferencia
		// entre ellos es el **mensaje**, y ése lo elige la pantalla.
		RespuestaProveedor.Ninguno,
		RespuestaProveedor.NoSeSupo,
		RespuestaProveedor.DemasiadosIntentos,
		-> AltaDecidida.PedirCodigo
	}

/** En qué proveedor entró sola esta caja la última vez. */
data class ProveedorRecordado(val id: String, val serverUrl: String)

/**
 * El id del proveedor al que ofrecer «no soy de este cliente» en la pantalla
 * de acceso, o `null` si no hay nada que ofrecer.
 *
 * **Existe porque la pantalla de acceso no sabe de dónde salió su dirección.**
 * Sin este dato habría que enseñar esa salida en todos los accesos, incluido
 * el de quien escribió la dirección a mano, y ahí no significa nada.
 */
fun salidaOfrecida(recordado: ProveedorRecordado?, servidorActual: String): String? =
	recordado?.takeIf { sinBarraFinal(it.serverUrl) == sinBarraFinal(servidorActual) }?.id

private fun sinBarraFinal(url: String) = url.trimEnd('/')

/**
 * Si conviene saltar solo desde la pantalla de bienvenida al site que el
 * registro reconoció, sin que el abonado pulse nada.
 *
 * **Son dos condiciones y las dos importan.** Que el registro reconozca la red
 * no basta: si la caja ya tiene un servidor guardado, saltarle a otro sería
 * pisar lo que el abonado —o el técnico que la aprovisionó— ya eligió. Y
 * `Preguntar` no salta nunca, porque significa que ya dijo que no es de ese
 * proveedor: el salto lo devolvería justo adonde no quería ir.
 */
fun conviene(decidida: AltaDecidida, hayGuardados: Boolean): Boolean =
	decidida is AltaDecidida.EntrarEn && !hayGuardados
