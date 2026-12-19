package org.jellyfin.livetv.config

/**
 * Lo que el servidor de canales contesta al pedirle el `config.json` con la
 * cabecera `Authorization`, traducido a lo que la app debe hacer.
 *
 * **No confundir con [Acceso]**, que es la puerta del registro: aquélla decide
 * si este site tiene contrato, y ésta qué canales ve **este abonado** dentro de
 * un site que ya está autorizado. Son dos servicios y dos decisiones.
 *
 * La tabla vive en `CONFIG_SCHEMA.md` desde el 19-dic y la leen las tres apps.
 */
enum class AccesoAlConfig {
	/** 2xx: es la lista de **este** abonado. No se guarda en caché. */
	OK,

	/** 401: la sesión no vale para los canales. Vuelta a la pantalla del código. */
	SESION_NO_VALE,

	/** 403: el contrato está suspendido. Un código nuevo no lo arregla. */
	SUSPENDIDO,

	/**
	 * Todo lo demás. **No echa a nadie**: se sigue con lo que ya se tenía y se
	 * reintenta. Que un servicio nuestro falle no puede apagarle la televisión
	 * a un abonado que está al día — la misma regla que §6 fija para el
	 * registro.
	 */
	NO_SE_SUPO,
}

/**
 * @param codigo el código HTTP, tal cual.
 *
 * **Sólo el 401 y el 403 son del abonado.** Cualquier otro fallo —un 500, un
 * 404 por una URL mal derivada, un 400— es del despliegue o del servidor, y
 * tratarlo como «esta caja no tiene derecho» mandaría a activar de nuevo una
 * caja que no tiene nada roto.
 */
fun clasificarAccesoAlConfig(codigo: Int): AccesoAlConfig = when (codigo) {
	in 200..299 -> AccesoAlConfig.OK
	401 -> AccesoAlConfig.SESION_NO_VALE
	403 -> AccesoAlConfig.SUSPENDIDO
	else -> AccesoAlConfig.NO_SE_SUPO
}

/**
 * La cabecera `Authorization` para pedir el `config.json`, o `null` si todavía
 * no hay sesión con la que pedirlo.
 *
 * **Es la misma que la app ya manda a Jellyfin**, sin reescribir: el servidor de
 * canales la pasa entera al panel, que de sus campos lee sólo `Token` y
 * `DeviceId` con una expresión regular `\bCampo="([^"]*)"`. Los demás viajan y
 * no se usan; se mandan igual porque es la cabecera que ya se construye.
 *
 * **Sin token devuelve `null` a propósito.** El panel contesta 401 a una
 * cabecera sin `Token=`, así que mandarla a medias convertiría «todavía no hay
 * sesión» en «tu sesión no vale», y eso echa al abonado de la televisión por un
 * estado que se arregla solo.
 */
fun cabeceraDeSesion(
	token: String?,
	deviceId: String,
	cliente: String,
	aparato: String,
	version: String,
): String? {
	if (token.isNullOrBlank()) return null
	return "MediaBrowser " + listOf(
		"Token" to token,
		"DeviceId" to deviceId,
		"Client" to cliente,
		"Device" to aparato,
		"Version" to version,
	).joinToString(", ") { (campo, valor) -> """$campo="${sinComillas(valor)}"""" }
}

/**
 * Quita las comillas de un valor.
 *
 * **No es cosmético:** el panel corta cada campo en la primera comilla de
 * cierre, así que una comilla dentro de un valor le entrega un campo truncado.
 * Los modelos de caja los escribe el fabricante —hay cajas que se llaman
 * `Caja "Pro" 4K`— y el token lo escribe el servidor, así que ninguno de los dos
 * se puede dar por limpio.
 */
private fun sinComillas(valor: String) = valor.replace("\"", "").trim()

/**
 * Si esa respuesta se salta la caché y deja la sección sin lista.
 *
 * **Sólo el 401 y el 403.** Servir la lista guardada a quien acaba de perder el
 * derecho a verla sería justo lo que la cabecera viene a impedir, y servírsela a
 * un suspendido le escondería que tiene que pagar.
 *
 * **El resto no**, y es la diferencia que tuve mal: un 500 o un 503 son una
 * avería del servidor, no una decisión sobre el abonado, así que se sigue con lo
 * que había. Escrito como `acceso != OK` dejaba sin televisión a un abonado al
 * día porque el servidor se cayó — el fallo contra el que avisa §6 entero.
 */
fun saltaLaCache(acceso: AccesoAlConfig): Boolean = when (acceso) {
	AccesoAlConfig.SESION_NO_VALE, AccesoAlConfig.SUSPENDIDO -> true
	AccesoAlConfig.OK, AccesoAlConfig.NO_SE_SUPO -> false
}
