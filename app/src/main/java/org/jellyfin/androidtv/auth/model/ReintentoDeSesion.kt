package org.jellyfin.androidtv.auth.model

/**
 * Si al volver la app al frente hay que reintentar la sesión que el servidor
 * del ISP tumbó.
 *
 * **Lo que arregla, medido el 28-dic en la Skyworth.** Android arranca procesos
 * sin que nadie abra nada: a las 10:57:56 levantó el de esta app **para un
 * broadcast** de WorkManager, igual que el de Tubi y el de Amazon, porque la
 * caja se acababa de reiniciar. `SessionInitializer` restauró la sesión justo
 * ahí, dentro de una suspensión, Jellyfin la rechazó y `destroyCurrentSession`
 * dejó la app sin sesión **y sin pantalla abierta**. El contrato se reactivó a
 * las 11:00:04 y no pasó nada: `restoreSession(destroyOnly = false)` se llama
 * en un solo sitio, al arrancar el proceso, y el proceso seguía vivo. Edgar
 * abrió la app a las 11:02 y se encontró la lista de cuentas.
 *
 * **Por qué hace falta el motivo y no basta «no hay sesión»:** equivocarse
 * cuesta en los dos sentidos. Sin reintentar, un abonado al día se queda
 * mirando una pantalla que no entiende y que le pide elegir una cuenta que no
 * es la suya. Reintentando de más, quien acaba de cerrar sesión se la
 * encontraría abierta otra vez.
 *
 * Y por eso un `INVALID` **no** se reintenta: ese token está muerto y
 * preguntarlo otra vez da lo mismo en bucle. Los otros dos son estados
 * temporales del servidor —un contrato suspendido se reactiva, un servidor que
 * no contesta vuelve—, y ahí el reintento es justo lo que faltaba.
 *
 * `restoreSession` vuelve a mirar `alwaysAuthenticate` y `autoLoginBehavior` por
 * su cuenta, así que esta función no decide si se puede entrar solo: decide si
 * vale la pena volver a preguntárselo.
 */
fun seReintentaLaSesion(haySesion: Boolean, ultimoFallo: SessionFailure?): Boolean = when {
	haySesion -> false
	ultimoFallo == SessionFailure.SUSPENDED -> true
	ultimoFallo == SessionFailure.UNREACHABLE -> true
	else -> false
}
