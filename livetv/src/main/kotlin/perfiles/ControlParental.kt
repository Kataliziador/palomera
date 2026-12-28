package org.jellyfin.livetv.perfiles

/**
 * «Si hay un perfil infantil, el principal tiene que tener PIN»
 * (`PERFILES_SCHEMA.md` §7.bis, decisión de Edgar del 22-dic).
 *
 * **De dónde sale**, y no de leer el contrato con lupa: ese día Samsung y
 * Android TV enseñaron lo mismo contra el contrato de la oficina — desde
 * «Peques» se entraba a «Oficina» sin que nadie pidiera nada. Las dos apps
 * respetaban `tienePin`; lo que faltaba es que el principal tuviera uno.
 *
 * Mientras eso pase, **nada de lo que §7 promete de un perfil infantil es
 * exigible**: el peque sale del suyo en dos pulsaciones y entra en uno que lo ve
 * todo. Es el agujero clásico del control parental, la puerta del cuarto cerrada
 * y la de la calle abierta.
 *
 * **Por qué aquí y no en la pantalla:** es la misma regla para las cuatro apps,
 * y se equivoca en silencio. Nadie ve que falta un PIN; se ve que un niño vio
 * algo, y para entonces ya pasó.
 *
 * **Lo que esto no hace es cumplir la regla.** Quien la hace cumplir es el panel,
 * con su 409 `elPrincipalNecesitaPin`, porque una comprobación del cliente la
 * salta cualquiera. Lo de aquí es para que la app **lleve al abonado a cerrarla**
 * en vez de enseñarle un error que no sabe qué hacer con él.
 */
object ControlParental {

	/**
	 * Hay un perfil infantil y el principal no tiene PIN: el control parental
	 * está abierto y la pantalla de administrar tiene que decirlo.
	 *
	 * Una lista **sin principal** devuelve `false` a propósito. No es que esté
	 * cerrado: es que no sabemos quién administra, y afirmar que falta un PIN de
	 * alguien que no hemos visto sería inventarse un aviso. Lo que llega mal se
	 * ignora y se registra, como todo lo demás que no se entiende (§10).
	 */
	fun faltaElPinDelPrincipal(perfiles: List<Perfil>): Boolean {
		if (perfiles.none { it.infantil }) return false
		val principal = perfiles.firstOrNull { it.principal } ?: return false
		return !principal.tienePin
	}

	/**
	 * Crear un perfil infantil pide antes poner el PIN del principal.
	 *
	 * **No depende de si ya hay otros infantiles**: lo que decide es el principal.
	 * Con uno ya creado la puerta sigue abierta exactamente igual, así que pedirlo
	 * sólo la primera vez habría dejado el caso más común —la segunda cuenta de
	 * una casa— sin cerrar.
	 */
	fun crearInfantilPideElPin(perfiles: List<Perfil>): Boolean {
		val principal = perfiles.firstOrNull { it.principal } ?: return false
		return !principal.tienePin
	}

	/**
	 * La otra mitad de la regla, y sin ella la primera no vale nada: se pone el
	 * PIN, se crea el peque y se quita el PIN a los diez segundos.
	 *
	 * La app no ofrece quitarlo; el panel además lo rechaza con el mismo 409.
	 */
	fun sePuedeQuitarElPinDelPrincipal(perfiles: List<Perfil>): Boolean =
		perfiles.none { it.infantil }
}
