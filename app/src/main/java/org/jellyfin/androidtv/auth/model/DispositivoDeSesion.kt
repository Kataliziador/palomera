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

/**
 * Con qué `DeviceId` habla la caja cuando está en un **perfil** del contrato.
 *
 * Es `<id de la instalación>-<id del perfil>`: dos perfiles de la misma caja son
 * dos aparatos para Jellyfin —que es lo que el cupo de teles tiene que contar—,
 * y volver al mismo perfil da **el mismo** aparato.
 *
 * ## El fallo del 22-dic, y por qué la idempotencia no es un adorno
 *
 * Esto se derivaba de `sesiones.dispositivo.value`, o sea del dispositivo de la
 * sesión **en curso**. En cuanto se ha entrado a un perfil, ese valor ya lleva
 * el sufijo, así que volver a entrar daba `base-p_4-p_4`: un aparato nuevo, una
 * tele menos del cupo, y **cada vez**.
 *
 * Medido ese día en el Android TV virtual: dos dispositivos `AOSP TV on x86` del
 * mismo perfil con 44 s de diferencia, y el contrato en 5 de 5 teles, con el
 * panel contestando 409 a la siguiente entrada.
 *
 * Por eso quita un sufijo que ya esté puesto antes de poner el suyo: quien llama
 * no siempre tiene a mano el dispositivo de la instalación, y una función que
 * hace lo correcto con cualquiera de los dos no se puede usar mal.
 *
 * **El separador no es un guion suelto a propósito.** Cortar por el primer
 * guion daría por sufijo media id de instalación en cuanto una traiga uno
 * —un UUID los lleva—, y eso mezclaría dos cajas en un mismo aparato. Con una
 * marca que nadie genera por accidente, la suposición desaparece.
 */
fun dispositivoDePerfil(base: DeviceInfo, perfilId: String): DeviceInfo {
	val raiz = base.id.substringBefore(SEPARADOR_DE_PERFIL)
	return dispositivoDeQuickConnect(base, raiz + SEPARADOR_DE_PERFIL + perfilId)
}

private const val SEPARADOR_DE_PERFIL = "--perfil-"
