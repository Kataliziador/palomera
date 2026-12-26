package org.jellyfin.androidtv.auth.model

import org.jellyfin.sdk.api.client.exception.TimeoutException

/**
 * Cuántos fallos de conexión seguidos aguanta el **inicio** de Quick Connect
 * antes de rendirse.
 *
 * **Tres**, por lo mismo que [FALLOS_SEGUIDOS_TOLERADOS] en el sondeo: cubre un
 * bache de red de unos segundos y no deja al abonado esperando ante una caja
 * que de verdad no tiene red. Es un número aparte del otro porque mide otra
 * cosa —una petición única, no un bucle— y mezclarlos escondería que al
 * cambiarlos uno se arrastra al otro.
 *
 * **Antes era cero**, sin que nadie lo escribiera: el `runCatching` se rendía al
 * primer fallo.
 */
const val INICIOS_SEGUIDOS_TOLERADOS = 3

/**
 * Si pedirle a Jellyfin un código de Quick Connect se vuelve a intentar tras
 * [err].
 *
 * @param intentosHechos cuántos van seguidos, contando éste.
 *
 * **Es el mismo defecto del 19-dic por otra puerta**, y por eso la regla es la
 * misma: el SDK convierte `ConnectException`, `InterruptedIOException` y
 * `UnknownHostException` las tres en [TimeoutException], así que «no llegó la
 * petición» era indistinguible de «este servidor no hace Quick Connect».
 *
 * Lo que lo hizo visible fue peor que una espera: este paso ocurre **antes** de
 * que el PIN se compruebe, así que un bache de red le decía al abonado «no se
 * pudo entrar al perfil» —el mismo aviso que un fallo de verdad— mientras su
 * PIN, que estaba bien, no llegaba a salir de la caja.
 *
 * Cualquier respuesta **con** código HTTP se rinde a la primera: si el servidor
 * contesta que no hace Quick Connect, repetirlo tres veces sólo alarga la
 * espera antes del mismo aviso.
 */
fun sePuedeReintentarElInicio(err: Throwable, intentosHechos: Int): Boolean =
	err is TimeoutException && intentosHechos <= INICIOS_SEGUIDOS_TOLERADOS
