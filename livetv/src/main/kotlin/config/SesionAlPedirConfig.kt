package org.jellyfin.livetv.config

/**
 * Si la app manda la cabecera `Authorization` al pedir el `config.json`, y
 * **quién lo decide**.
 *
 * ## El problema que esto quita
 *
 * Hasta el 28-dic lo decidía un interruptor del menú de desarrollador, apagado
 * de fábrica. Eso significaba que la lista por abonado y la pantalla de
 * perfiles **sólo funcionaban en una caja que alguien hubiera tocado a mano**,
 * de una en una, y nosotros somos los únicos que llegamos a ellas.
 *
 * El interruptor no era una preferencia: era una decisión de despliegue —«este
 * site ya tiene panel»— guardada en el peor sitio posible. Es el mismo
 * argumento que `CLAUDE.md` §6 hace para los `deviceOverrides`, sólo que peor,
 * porque allí es por site y aquí era por caja.
 *
 * ## Por qué no bastaba con encenderlo de fábrica
 *
 * Porque cambia lo que contesta el site. Con cabecera, un site cuyo secreto de
 * panel no esté puesto devuelve **401** (`CONFIG_SCHEMA.md`, 19-dic), y en
 * [AccesoAlConfig] un 401 es `SESION_NO_VALE`, que manda a la pantalla del
 * código. O sea que una APK que mandara siempre la cabecera no dejaría a esos
 * abonados con la lista común: los mandaría a pedirle un código a su proveedor.
 *
 * ## Quién lo decide ahora: el site
 *
 * El `config.json` común —el que ya se sirve **sin** cabecera— trae un campo
 * opcional `listaPorAbonado`. Si dice que sí, la app vuelve a pedirlo con
 * cabecera y recibe la lista de ese abonado y sus perfiles. Si no está, o dice
 * que no, pasa exactamente lo de hoy.
 *
 * **Y lo dice quien lo sabe, no quien se lo creyó.** El servicio de canales ya
 * decide en tiempo de ejecución con `if sesion and config.panel_secreto:`
 * (`canales/app.py`, leído el 28-dic): emitir el campo es publicar algo que ya
 * tiene a mano, no una línea que alguien teclea al dar de alta el site. Un
 * campo en el registro habría sido lo segundo, y el día que se olvidara, ese
 * site mandaría a sus abonados a la pantalla del código.
 *
 * **Lo que esto no arregla, y se dice:** el secreto *mal* puesto. El contrato
 * da el mismo 401 para «no configurado» y «no coincide», a propósito y por la
 * decisión del 19-dic, así que ése sigue fallando ruidosamente. La versión
 * fuerte —que el servicio pruebe el secreto contra el panel antes de declarar
 * el campo— es trabajo de `servidor-canales` y está pedida en
 * `INTEGRACION_CANALES.md`.
 */
enum class ModoDeSesion {
	/** Lo que diga el site. Es el valor de fábrica. */
	AUTOMATICO,

	/** Mandarla siempre, diga lo que diga el site. Para probar. */
	SIEMPRE,

	/** No mandarla nunca. Gana al site, que es para lo que existe. */
	NUNCA,
}

/**
 * @param declaradoPorElSite lo que trajo el `config.json`, o `null` si el campo
 *   no venía — que **no** es lo mismo que `false`: uno es «este site aún no
 *   habla de esto» y el otro «este site dice que no».
 */
fun seMandaLaSesion(declaradoPorElSite: Boolean?, modo: ModoDeSesion): Boolean = when (modo) {
	ModoDeSesion.SIEMPRE -> true
	ModoDeSesion.NUNCA -> false
	ModoDeSesion.AUTOMATICO -> declaradoPorElSite == true
}

/**
 * El campo tal cual viene del `config.json`.
 *
 * Existe para que «ausente» y «false» no se confundan en el camino: un site que
 * todavía no conoce el campo y uno que dice que no hacen hoy lo mismo, pero no
 * son lo mismo, y el registro de diagnóstico tiene que poder distinguirlos.
 */
fun listaPorAbonadoDe(crudo: Boolean?): Boolean? = crudo

/**
 * El modo guardado en la caja, entendiendo también lo de antes.
 *
 * **Hasta el 28-dic esto era un booleano** y «encendido» significaba «manda
 * siempre». Una caja que ya lo tenía puesto —las de pruebas— no puede cambiar
 * de comportamiento sola al actualizarse, así que ese valor se sigue leyendo y
 * se traduce a [ModoDeSesion.SIEMPRE]. El booleano apagado no se traduce a
 * `NUNCA` sino a `AUTOMATICO`, porque apagado era el valor de fábrica y lo que
 * significaba era «no lo he tocado».
 */
fun modoDeSesionGuardado(texto: String?, booleanoViejo: Boolean): ModoDeSesion {
	val limpio = texto?.trim()?.lowercase()
	if (!limpio.isNullOrEmpty()) {
		return ModoDeSesion.entries.firstOrNull { it.name.lowercase() == limpio }
			?: ModoDeSesion.AUTOMATICO
	}
	return if (booleanoViejo) ModoDeSesion.SIEMPRE else ModoDeSesion.AUTOMATICO
}

/**
 * Qué se queda apuntado de este site cuando llega un `config.json`.
 *
 * **Es la regla de cómo se apaga la lista por abonado, y vale igual para las
 * cuatro apps.** Estaba metida dentro de `SitiosConPanel` —que necesita un
 * `Context` y por eso no tenía prueba ninguna—, y el contrato describía el
 * primer contacto como si fuera el estado estable. Sacada aquí se puede
 * ejercitar sin Android y Roku puede copiarla tal cual.
 *
 * | lo que trae el config | qué queda apuntado |
 * |---|---|
 * | `true` | sí: se pide con cabecera |
 * | `false` | no: vuelve a la lista común. **Así es como se apaga** |
 * | el campo no está | lo que ya hubiera; si nunca hubo nada, nada |
 *
 * **Por qué ausente conserva y no borra.** El campo lo emite el servicio en
 * tiempo de ejecución desde algo que ya tiene (`if sesion and
 * config.panel_secreto:`), así que un `config.json` sin él es casi siempre una
 * versión vieja del servicio, no un site que se quedó sin panel. Borrar por eso
 * le quitaría a todos los abonados de ese site la lista de su plan mientras
 * alguien redespliega, y nadie se enteraría: se verían **más** canales, que es
 * un fallo que no se parece a un fallo.
 *
 * **Y el riesgo de conservar está tapado por el otro lado.** Lo que daba miedo
 * era un site que pierde el panel y una caja que sigue firmando: el 401 es
 * `SESION_NO_VALE` y manda a la pantalla del código. El panel entrega la lista
 * común aunque le llegue la sesión, así que ese camino deja de acabar en 401.
 * El que sigue abierto es el secreto **mal** puesto, que por decisión del
 * 19-dic falla ruidosamente a propósito.
 */
fun recordarDeclarado(previo: Boolean?, llegado: Boolean?): Boolean? =
	llegado ?: previo
