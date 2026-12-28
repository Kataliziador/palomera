package org.jellyfin.livetv.perfiles

import org.jellyfin.livetv.diagnostics.LiveLog

/**
 * Por qué el panel no permitió un cambio: el `error` de un 409 (§7.bis).
 *
 * ## Por qué un motivo y no un código por cada cosa
 *
 * Es la pregunta que el contrato se hace a sí mismo, y la respuesta es que **lo
 * que hace daño no es que un código signifique dos cosas: es que la app tenga
 * que hacer cosas distintas y no pueda saber cuál**. Aquí la acción es la misma
 * en los ocho —decir qué pasó y dejarlo todo como estaba—, así que lo único
 * que cambia es el texto.
 *
 * Y el texto importa: con un solo mensaje para todo, llegar al tope de perfiles
 * y escribir un nombre vacío se parecen, y el abonado no sabe cuál de las dos
 * cosas arreglar.
 *
 * ## Lo que no conoce no lo rompe
 *
 * Un `error` que esta versión no tenga escrito devuelve `null` y se registra.
 * Es §10: una APK vieja va a convivir con un panel nuevo durante meses, y la
 * salida es el mensaje genérico, nunca un fallo.
 */
enum class MotivoDelPanel {
	LIMITE_DE_PERFILES,
	NO_SE_BORRA_EL_PRINCIPAL,
	EL_PRINCIPAL_NO_ES_INFANTIL,
	SOLO_EL_PRINCIPAL_ADMINISTRA,
	NOMBRE_NO_VALIDO,
	AVATAR_DESCONOCIDO,
	EL_PRINCIPAL_NECESITA_PIN,

	/**
	 * El panel no deja poner PIN a un perfil infantil (§8, 26-dic). No hay nada
	 * que proteger hacia dentro del perfil con menos acceso del contrato, y un
	 * PIN ahí sólo serviría para que el peque no entrase en el suyo.
	 */
	EL_INFANTIL_NO_LLEVA_PIN,
	;

	companion object {
		private val PORNOMBRE = mapOf(
			"limiteDePerfiles" to LIMITE_DE_PERFILES,
			"noSeBorraElPrincipal" to NO_SE_BORRA_EL_PRINCIPAL,
			"elPrincipalNoEsInfantil" to EL_PRINCIPAL_NO_ES_INFANTIL,
			"soloElPrincipalAdministra" to SOLO_EL_PRINCIPAL_ADMINISTRA,
			"nombreNoValido" to NOMBRE_NO_VALIDO,
			"avatarDesconocido" to AVATAR_DESCONOCIDO,
			"elPrincipalNecesitaPin" to EL_PRINCIPAL_NECESITA_PIN,
			"elInfantilNoLlevaPin" to EL_INFANTIL_NO_LLEVA_PIN,
		)

		/**
		 * Saca el motivo del cuerpo de un 409.
		 *
		 * **Sólo mira el `error` de la raíz.** Uno anidado dentro de otro objeto
		 * no cuenta: si contara, un panel que metiera un texto libre con esa
		 * palabra dentro cambiaría lo que ve el abonado sin querer. Por eso se
		 * cuenta la profundidad en vez de buscar la cadena a secas.
		 */
		fun delCuerpo(cuerpo: String?): MotivoDelPanel? {
			val texto = cuerpo?.takeIf { it.isNotBlank() } ?: return null
			val nombre = valorDeErrorEnLaRaiz(texto) ?: return null
			val motivo = PORNOMBRE[nombre]
			if (motivo == null) {
				LiveLog.warn("perfiles.motivoNoConocido", "error" to nombre)
			}
			return motivo
		}

		private fun valorDeErrorEnLaRaiz(texto: String): String? {
			var profundidad = 0
			var i = 0
			var enCadena = false
			var escapado = false
			var inicioDeClave = -1
			while (i < texto.length) {
				val c = texto[i]
				when {
					escapado -> escapado = false
					c == '\\' && enCadena -> escapado = true
					c == '"' -> {
						if (enCadena) {
							// Cierra una cadena: si estaba en la raíz y dice
							// «error», lo que sigue tras los dos puntos es el valor.
							if (profundidad == 1 && inicioDeClave >= 0) {
								val clave = texto.substring(inicioDeClave, i)
								if (clave == "error") return cadenaTrasLosDosPuntos(texto, i + 1)
							}
							enCadena = false
							inicioDeClave = -1
						} else {
							enCadena = true
							inicioDeClave = i + 1
						}
					}
					enCadena -> Unit
					c == '{' || c == '[' -> profundidad++
					c == '}' || c == ']' -> profundidad--
				}
				i++
			}
			return null
		}

		private fun cadenaTrasLosDosPuntos(texto: String, desde: Int): String? {
			var i = desde
			while (i < texto.length && texto[i].isWhitespace()) i++
			if (i >= texto.length || texto[i] != ':') return null
			i++
			while (i < texto.length && texto[i].isWhitespace()) i++
			if (i >= texto.length || texto[i] != '"') return null
			val fin = texto.indexOf('"', i + 1)
			return if (fin < 0) null else texto.substring(i + 1, fin)
		}
	}
}
