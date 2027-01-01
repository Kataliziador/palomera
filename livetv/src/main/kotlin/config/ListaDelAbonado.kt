package org.jellyfin.livetv.config

/**
 * Cuándo la lista de canales que la caja tiene cargada **deja de ser suya**, y
 * bajo qué clave se guarda cada una.
 *
 * ## El defecto que esto arregla
 *
 * Desde que existe la lista por abonado (`CONFIG_SCHEMA.md`), el `config.json`
 * **depende de quién pregunta**: el panel mira la sesión que firma la petición
 * y devuelve el plan de ese abonado. Pero lo que decidía si había que volver a
 * pedirla miraba sólo **la dirección** y **cuánto hacía de la última carga**.
 * Cambiar de perfil no cambia ninguna de las dos: cambia quién firma.
 *
 * **Medido el 01-ene en la tele virtual**, con el panel de la oficina y el
 * contrato 2: entrando a Oficina desde Peques, la sección siguió enseñando el
 * plan de Peques —un canal— y en el registro no hay `catalogo.listo` ni
 * `config.desdeRed`, o sea que no se pidió nada. Arrancando en frío y entrando
 * directo a Oficina salen sus dos canales.
 *
 * **La dirección del daño que importa es la contraria.** Del titular a un
 * perfil infantil, lo que se queda en pantalla son los canales del titular, y
 * se pueden abrir: por número, por canal siguiente, desde favoritos y desde el
 * último visto. El control parental no lo impide, porque para la app esos
 * canales están en su lista.
 *
 * ## Las dos mitades
 *
 * No basta con volver a pedirla. La caché en disco se indexa por **servidor**
 * (`CLAUDE.md` §6), así que dos perfiles del mismo site comparten archivo: si
 * la petición nueva falla, `desdeCache` devolvería la lista del perfil
 * anterior, que es el mismo fallo entrando por la puerta de atrás. Por eso la
 * clave incluye al abonado en cuanto la lista es suya.
 *
 * Con la clave separada, un fallo de red cae en la caché **de ese perfil**, que
 * es lo correcto y mejor que quedarse en blanco. Y si ese perfil no tiene
 * ninguna todavía, se queda sin lista y se dice: enseñar la de otro sería
 * peor.
 */
enum class MotivoDeRecarga {
	/** La que hay sigue siendo de este sitio y de este abonado. */
	NINGUNO,

	/** Lleva cargada sus buenos minutos y toca mirar si el lineup cambió. */
	TIEMPO,

	/** La caja apunta a otro servicio de canales. */
	SERVIDOR,

	/** Pregunta otro abonado: el plan puede ser otro. */
	ABONADO,
	;

	/**
	 * Si lo que está en pantalla puede seguir ahí mientras llega la lista
	 * nueva.
	 *
	 * Sólo el refresco por tiempo puede: es la misma lista, de los mismos, y
	 * quien está mirando la guía no pidió nada ni tiene por qué ver parpadear
	 * un aviso. En los otros dos lo que hay en pantalla **es de otro**.
	 */
	val conservaLoQueSeVe: Boolean get() = this == NINGUNO || this == TIEMPO
}

/**
 * Por qué hay que volver a pedir la lista, o [MotivoDeRecarga.NINGUNO].
 *
 * El orden importa: el servidor manda sobre el abonado, porque si la caja
 * apunta a otro site la lista entera es de otro y el abonado no añade nada.
 *
 * `abonado` es quien firma la petición, o `null` cuando no se firma —un site
 * sin panel sirve la lista común y ahí el abonado no pinta nada—. Pasar de
 * `null` a alguien, y al revés, **son cambios**: es exactamente lo que ocurre
 * al entrar a un perfil y al salir de él.
 */
fun porQueRecargar(
	urlCargada: String?,
	url: String?,
	abonadoCargado: String?,
	abonado: String?,
	msDesdeLaCarga: Long,
	intervaloMs: Long,
): MotivoDeRecarga = when {
	urlCargada == null || urlCargada != url -> MotivoDeRecarga.SERVIDOR
	abonadoCargado != abonado -> MotivoDeRecarga.ABONADO
	msDesdeLaCarga >= intervaloMs -> MotivoDeRecarga.TIEMPO
	else -> MotivoDeRecarga.NINGUNO
}

/**
 * Bajo qué nombre se guarda la lista de este abonado.
 *
 * Sin abonado es la clave de siempre, así que **lo guardado antes se sigue
 * leyendo** y una caja que se actualiza no pierde su lista.
 *
 * El identificador del abonado se limpia antes de pegarlo: acaba siendo parte
 * de un nombre de archivo, y un separador ahí escribiría fuera de su carpeta.
 * No es una defensa teórica por gusto —el valor viene de un servidor— y cuesta
 * una línea.
 */
fun claveDeLista(claveDelServidor: String, abonado: String?): String =
	if (abonado == null) claveDelServidor
	else claveDelServidor + "." + abonado.filter { it.isLetterOrDigit() || it == '-' || it == '_' }

/**
 * Si, sin lista del servidor y sin copia guardada, se puede enseñar la lista
 * de arranque del `BuildConfig`.
 *
 * **Sólo cuando la lista no es de nadie en particular.** Con lista por abonado
 * esa lista de arranque no es de ese perfil: son los canales de desarrollo, y
 * enseñárselos a un perfil infantil es la misma clase de error que enseñarle
 * los del titular. Sin copia propia se queda sin canales, y la sección ya dice
 * que no pudo hablar con el servidor.
 *
 * En el APK de Play esa lista va vacía a propósito (`CLAUDE.md` §9), así que
 * hoy esto no cambiaría nada en producción. Se escribe igual: que algo sea
 * inofensivo porque una constante está vacía no es una regla, es una
 * coincidencia, y la siguiente persona que rellene esa constante no tiene por
 * qué saberlo.
 */
fun valeLaListaDeArranque(abonado: String?): Boolean = abonado == null
