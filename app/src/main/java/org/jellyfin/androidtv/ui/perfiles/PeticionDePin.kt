package org.jellyfin.androidtv.ui.perfiles

import org.jellyfin.livetv.perfiles.RespuestaDelPanel

/**
 * Un PIN que hay que pedir: qué se enseña y a quién se le manda.
 *
 * Existe para que el teclado **no sepa** si está pidiendo el PIN de un perfil o
 * el de adultos. Son dos rutas distintas del panel (§4 y §7) y el mismo teclado,
 * la misma longitud y la misma tabla de errores; meter esa rama dentro del
 * teclado habría significado que cada pantalla que lo use vuelva a decidir qué
 * hacer con un 422, que es el reparto que este contrato existe para evitar.
 *
 * @param titulo lo que se lee arriba: «PIN de Oficina» o «PIN de adultos».
 * @param exito lo que se dice al acertar.
 * @param enviar la llamada al panel. Devuelve lo que contestó, ya decidido.
 */
data class PeticionDePin(
	val titulo: String,
	val exito: String,
	val enviar: suspend (String) -> RespuestaDelPanel,
)
