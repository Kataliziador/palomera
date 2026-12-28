package org.jellyfin.androidtv.auth.model

import org.jellyfin.androidtv.auth.repository.Session
import org.jellyfin.androidtv.auth.repository.SessionOutcome
import java.util.UUID

/**
 * Si, después de intentar poner una sesión, la caja quedó hablando con el
 * usuario que se pedía.
 *
 * **Separa «no hacía falta» de «no se pudo», que es el defecto del 26-dic.**
 * `switchCurrentSession` devolvía `NotAttempted` por tres motivos distintos
 * —el usuario pedido ya era el de la sesión, el usuario no existe, y el
 * servidor falta o su versión no vale—, y sólo los dos últimos son fallos. El
 * primero es lo contrario: la sesión ya está exactamente como se pide.
 *
 * Medido ese día en la Skyworth con el contrato 2: elegir Oficina —el perfil
 * cuya sesión ya estaba abierta— daba «No se pudo entrar al perfil. Intenta de
 * nuevo» con el PIN correcto, con el panel contestando `200 OK` y con Jellyfin
 * entregando el token. Se perdía en el último paso, y es la ruta de después de
 * cada arranque en frío.
 *
 * Es una función aparte y con pruebas porque equivocarse cuesta en los dos
 * sentidos: dar por buena una sesión que no quedó puesta deja a la caja
 * hablando como quien no es, y dar por fallida una que sí lo está deja al
 * abonado fuera de su propio perfil.
 */
fun sesionQuedoPuesta(outcome: SessionOutcome): Boolean = when (outcome) {
	SessionOutcome.Ok -> true
	SessionOutcome.AlreadyCurrent -> true
	SessionOutcome.NotAttempted -> false
	is SessionOutcome.Rejected -> false
}

/**
 * Si la sesión en marcha ya es exactamente la que se pide, de modo que no hay
 * nada que cambiar.
 *
 * **No basta con que coincida el usuario, y ésa es la segunda mitad del
 * defecto del 26-dic.** Entrar a un perfil saca un token nuevo por Quick
 * Connect; si la sesión no lo adopta porque el usuario es el mismo, la caja
 * sigue hablando con el token viejo, y el paso siguiente —cerrar la sesión
 * anterior para no ocupar dos teles (§4.7, 09-nov)— cierra entonces **la que
 * está en uso**. Medido en el Android TV virtual: Jellyfin contesta 401 a la
 * siguiente llamada y la app se cae al lanzador.
 *
 * Así que la sesión sólo está puesta si coinciden **el usuario y el token**.
 *
 * @param actual la que la caja usa ahora
 * @param guardada la que saldría de lo almacenado para ese usuario
 */
fun laSesionYaEsEsa(actual: Session?, guardada: Session?, usuarioPedido: UUID): Boolean {
	if (actual == null || guardada == null) return false
	if (actual.userId != usuarioPedido) return false
	return actual.accessToken == guardada.accessToken
}
