package org.jellyfin.androidtv.auth.model

sealed class QuickConnectState

/**
 * State unknown until first poll completed.
 */
data object UnknownQuickConnectState : QuickConnectState()

/**
 * Server does not have QuickConnect enabled.
 */
data object UnavailableQuickConnectState : QuickConnectState()

/**
 * Connection is pending.
 */
data class PendingQuickConnectState(val code: String) : QuickConnectState()

/**
 * User connected.
 */
data object ConnectedQuickConnectState : QuickConnectState()

/**
 * **El código que había ya no sirve**, y el servidor sí hace Quick Connect.
 *
 * ## Por qué no basta con [UnavailableQuickConnectState] (23-dic)
 *
 * Hasta hoy los dos casos acababan ahí, y ese estado **apaga «Activar con
 * código» y manda al formulario de contraseña**. O sea que cuando un código
 * vencía, la app apagaba el único botón que pediría otro: la pantalla sólo se
 * destrababa reiniciando la app.
 *
 * **Y el caso realista es el peor.** El abonado llama a su proveedor, espera
 * diez minutos al teléfono, el secreto vence, y para cuando lo atienden la
 * pantalla está muerta. Nadie va a forzar el cierre de una app para arreglarlo.
 * Lo reportó Panel-Abonados el 23-dic y se reprodujo en el Android TV virtual.
 *
 * La diferencia que importa: **«no se puede» frente a «hay que volver a
 * pedirlo»**. Si la app llegó a enseñar un código, este servidor hace Quick
 * Connect — eso ya está probado, y no puede desaprenderse porque un secreto
 * caduque.
 */
data object CaducadoQuickConnectState : QuickConnectState()
