package org.jellyfin.livetv.perfiles

/**
 * Si la pantalla de cuentas de Jellyfin sobra, porque detrás viene la de
 * perfiles.
 *
 * **El problema que resuelve se vio en pantalla el 22-dic**, no se dedujo: la
 * pantalla de cuentas que trae el upstream **ya se titula «¿Quién está
 * viendo?»**, exactamente igual que la de perfiles de `PERFILES_SCHEMA.md`. En
 * un contrato con perfiles el abonado vería las dos seguidas, con el mismo
 * título y con cosas distintas dentro: la primera, cuentas de Jellyfin; la
 * segunda, las personas de la casa. La que le importa es la segunda.
 *
 * **Por qué no basta cambiarle el título a una.** Sería más barato y se
 * descartó: con perfiles, la cuenta de Jellyfin es **una sola** —la del
 * contrato— y elegir de una lista de uno no es elegir. El título repetido es
 * el síntoma; el paso de más es la causa.
 *
 * **Por qué no se puede decidir mirando el site.** Para preguntarle al panel
 * si sirve perfiles hace falta un token, y el token sale justo de la cuenta
 * que esta pantalla elige. Así que `sitioConPerfiles` **no es lo que el site
 * dice ahora, sino lo que dijo la última vez** ([SitiosConPerfiles]). La
 * primera entrada de una caja recién activada pasa por la pantalla una vez, y
 * desde la segunda ya no. Eso es deliberado: la alternativa —adivinar— se
 * equivocaría en los sites sin panel, que son la mayoría durante meses.
 */
object ElectorDeCuentas {

	/**
	 * @param cuentas cuántas cuentas de Jellyfin hay guardadas para este site.
	 * @param sitioConPerfiles si la última vez este site sirvió perfiles.
	 * @param yaSalto si en esta pantalla ya se saltó una vez.
	 */
	fun seSalta(cuentas: Int, sitioConPerfiles: Boolean, yaSalto: Boolean): Boolean {
		// El flujo de cuentas vuelve a emitir, así que sin esta guarda el
		// salto se dispararía sobre sí mismo.
		if (yaSalto) return false

		// «Sin perfiles sigue como hoy». Es la mitad de la regla que protege
		// a los sites que todavía no tienen panel.
		if (!sitioConPerfiles) return false

		// Exactamente una. Con cero no hay a dónde entrar —de ese caso ya se
		// encarga la regla de la lista vacía, que lleva al código de
		// activación— y con dos o más hay una elección de verdad que hacer,
		// anterior a la de perfil.
		return cuentas == 1
	}
}
