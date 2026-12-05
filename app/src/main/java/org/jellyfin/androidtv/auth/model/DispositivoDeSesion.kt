package org.jellyfin.androidtv.auth.model

import org.jellyfin.androidtv.util.sdk.forUser
import org.jellyfin.sdk.model.DeviceInfo
import java.util.UUID

/**
 * Con qué `DeviceId` habla la caja con Jellyfin en nombre de [usuario].
 *
 * Tiene que ser el mismo con el que se sacó el token: Jellyfin abre una sesión
 * por `DeviceId`, y al entrar por código la caja se autenticaba con el id base
 * y luego hablaba con el id por usuario. Medido el 05-dic con la Skyworth y el
 * rc.7: dos sesiones de la misma caja, la cuenta de 2 llena con dos teles, y
 * `POST /QuickConnect/Authorize` → 403 para la siguiente.
 *
 * @param guardado [AuthenticationStoreUser.deviceId]. Sin él —cuentas
 *   guardadas antes del arreglo—, el id por usuario de siempre.
 */
fun dispositivoDeSesion(base: DeviceInfo, usuario: UUID, guardado: String?): DeviceInfo =
	if (guardado.isNullOrBlank()) base.forUser(usuario) else base.copy(id = guardado)

/**
 * El `DeviceId` del token que da Quick Connect: Jellyfin lo crea al autorizar
 * el código, con el id de la petición `Initiate` que lo pidió. Autenticarse y
 * hablar después con otro abre una segunda sesión (medido el 05-dic con el
 * rc.8). Sin id de inicio, el base, como antes.
 */
fun dispositivoDeQuickConnect(base: DeviceInfo, idDeInicio: String?): DeviceInfo =
	if (idDeInicio.isNullOrBlank()) base else base.copy(id = idDeInicio)
