package org.jellyfin.livetv.perfiles

/**
 * Qué quiere hacerse con el PIN de un perfil (`PERFILES_SCHEMA.md` §7.bis).
 *
 * Es un tipo y no un `String?` **porque `null` significaría dos cosas**: «no lo
 * toques» y «quítalo». Con `PATCH` esa confusión no da un error: deja a un
 * perfil sin PIN sin que nadie lo pidiera, y no se ve hasta que un peque entra
 * donde no debía.
 */
sealed interface CambioDePin {
	/** Ponerlo por primera vez. No pide el actual, porque no hay nada que saber. */
	data class Pone(val nuevo: String) : CambioDePin

	/** Cambiar uno que ya existe. Pide el actual. */
	data class Cambia(val nuevo: String, val actual: String) : CambioDePin

	/** Quitarlo. Es `"pin": null` con su actual, nunca un PATCH sin `pin`. */
	data class Quita(val actual: String) : CambioDePin
}

/**
 * El cuerpo de un `PATCH /v1/perfiles/{id}`: **sólo los campos que cambian**.
 *
 * No es una optimización. Con `PATCH`, un campo que viaja es un campo que se
 * escribe, así que mandar el `avatar` actual porque estaba en pantalla **pisa en
 * el panel lo que otra tele haya cambiado mientras tanto** y nadie se entera. Es
 * la razón por la que el contrato eligió `PATCH` y no `PUT`, y tirarla desde el
 * cliente sería quedarse con lo peor de los dos.
 *
 * Devuelve `null` cuando no hay nada que mandar, y entonces **no se llama al
 * panel**: una petición vacía gasta una conexión para no cambiar nada y deja en
 * el registro del site una línea que parece un cambio.
 */
object CuerpoDeEdicion {

	fun de(
		nombre: String? = null,
		avatar: String? = null,
		infantil: Boolean? = null,
		pin: CambioDePin? = null,
	): String? {
		val campos = mutableListOf<String>()

		// Un nombre que es sólo espacios no es un cambio: es un descuido, y
		// mandarlo dejaría el perfil llamándose «   » en las cuatro apps.
		nombre?.trim()?.takeIf { it.isNotEmpty() }?.let { campos += """"nombre":${json(it)}""" }
		avatar?.let { campos += """"avatar":${json(it)}""" }
		infantil?.let { campos += """"infantil":$it""" }

		when (pin) {
			is CambioDePin.Pone -> campos += """"pin":${json(pin.nuevo)}"""
			is CambioDePin.Cambia -> {
				campos += """"pin":${json(pin.nuevo)}"""
				campos += """"pinActual":${json(pin.actual)}"""
			}
			is CambioDePin.Quita -> {
				campos += """"pin":null"""
				campos += """"pinActual":${json(pin.actual)}"""
			}
			null -> Unit
		}

		return if (campos.isEmpty()) null else campos.joinToString(",", "{", "}")
	}

	/** Las mismas reglas que usa el resto del cliente para escapar texto. */
	private fun json(valor: String): String = buildString {
		append('"')
		valor.forEach { c ->
			when (c) {
				'"' -> append("\\\"")
				'\\' -> append("\\\\")
				'\n' -> append("\\n")
				'\r' -> append("\\r")
				'\t' -> append("\\t")
				else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
			}
		}
		append('"')
	}
}
