package org.jellyfin.livetv.perfiles

/**
 * Qué hace el botón de usuario de la barra principal.
 *
 * Vive aquí, en una función pura, por lo mismo que [LiberarTele]: equivocarse
 * cuesta en los dos sentidos y la rama cara no se ve leyendo el código.
 *
 * - **Equivocarse de más** —ofrecer perfiles donde no los hay— enseña una
 *   pantalla que se reemplaza sola por el inicio sin pintar nada.
 * - **Equivocarse de menos** —cerrar la sesión de quien sí tiene perfiles—
 *   saca al abonado a pedir un código de activación a su proveedor.
 *
 * No son comparables, así que ante la duda se va a perfiles.
 */
enum class QueHaceElBoton {
	/** Llevar a «¿Quién está viendo?». **No** se destruye la sesión. */
	CAMBIAR_DE_PERFIL,

	/** Lo de siempre: cerrar sesión y volver a la pantalla de acceso. */
	CERRAR_SESION,
}

/**
 * **Medido el 29-dic en la Skyworth, con Edgar delante y el contrato 2.** Entró
 * a Peques, pulsó este botón para volver a Oficina y acabó en la pantalla del
 * código. No hubo ningún 401 ni 403: la app se desconectó a sí misma.
 *
 * La causa está en que [sirveParaLaCuenta] se apunta **por servidor y cuenta**
 * (ver [ClaveDePerfiles]) y sólo se escribe cuando alguien pide la lista, cosa
 * que ocurre con la cuenta del titular. Al entrar a un perfil la cuenta activa
 * es otra, para la que no hay nada apuntado, así que la única rama que quedaba
 * era cerrar sesión. Leído en los archivos de la propia caja: su
 * `livetv.perfiles.sitios.xml` tenía **una** entrada, la del titular.
 *
 * Y es un callejón sin salida: la marca de la cuenta nueva sólo se escribiría
 * volviendo a la pantalla de perfiles, que es justo adonde el botón ya no deja
 * ir. Sin un arranque en frío de por medio no se arregla solo.
 *
 * Por eso la segunda condición, y es la que de verdad cierra el caso: **si la
 * caja está dentro de un perfil, este botón es para cambiarlo**, diga lo que
 * diga la marca de la cuenta. En la Skyworth, al pulsar, [PerfilDeLaCaja] tenía
 * `p_4` guardado —está en el registro de las 18:17:12.906— y se borró justo
 * después, al destruirse la sesión.
 *
 * @param sirveParaLaCuenta lo que recuerda [SitiosConPerfiles] de la cuenta
 *   que tiene la sesión ahora mismo.
 * @param perfilDeLaCaja el perfil en el que está esta caja para este servidor,
 *   o `null` si no está en ninguno. De [PerfilDeLaCaja.actual].
 */
fun queHaceElBoton(
	sirveParaLaCuenta: Boolean,
	perfilDeLaCaja: String?,
): QueHaceElBoton = when {
	sirveParaLaCuenta -> QueHaceElBoton.CAMBIAR_DE_PERFIL
	!perfilDeLaCaja.isNullOrBlank() -> QueHaceElBoton.CAMBIAR_DE_PERFIL
	else -> QueHaceElBoton.CERRAR_SESION
}
