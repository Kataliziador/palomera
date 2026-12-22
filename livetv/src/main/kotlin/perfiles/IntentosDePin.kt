package org.jellyfin.livetv.perfiles

import org.jellyfin.livetv.config.int
import org.jellyfin.livetv.diagnostics.LiveLog
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * Cuántos intentos de PIN le quedan al abonado, según lo dijo el panel.
 *
 * Sale del cuerpo de un **422** (`PERFILES_SCHEMA.md` §6):
 *
 * ```json
 * { "error": "pinIncorrecto", "intentosRestantes": 3 }
 * ```
 *
 * ## Por qué la app no lleva su propia cuenta
 *
 * **No puede.** El contador es por perfil y por contrato, no por caja (§6), así
 * que esta tele no sabe cuántas veces se ha fallado desde otra. Una app que
 * llevara el suyo propio enseñaría un número falso en cuanto el contrato tenga
 * dos teles, que es el caso normal.
 *
 * ## Por qué un valor raro se trata como ausente, y no se arregla
 *
 * Porque **equivocarse cuesta caro en los dos sentidos**: un número de más deja
 * al abonado confiado y se bloquea sin avisar, y uno de menos le hace llamar al
 * proveedor cuando todavía le quedaban intentos. Ante un valor que no encaja, lo
 * honesto es no decir ninguno — la pantalla dirá «PIN incorrecto» y ya, que es
 * exactamente lo que §6 manda cuando el campo no viene.
 *
 * Es la misma regla que §3 fija para los perfiles: **un campo ausente nunca abre
 * una puerta**, y aquí un número inventado es peor que ninguno.
 */
object IntentosDePin {

	/**
	 * @param cuerpo el de la respuesta 422, o `null` si no se pudo leer.
	 * @return los intentos que quedan, o `null` si el panel no lo dijo o dijo
	 *   algo que no sirve. **Nunca lanza**: la respuesta ya dijo lo que importaba
	 *   con su código, y un cuerpo roto no puede convertir «PIN incorrecto» en un
	 *   error en pantalla.
	 */
	fun delCuerpo(cuerpo: String?): Int? {
		if (cuerpo.isNullOrBlank()) return null

		val raiz = runCatching { lector.parseToJsonElement(cuerpo).jsonObject }
			.getOrElse {
				// No se registra como aviso: un 422 sin cuerpo legible es una
				// posibilidad prevista por el contrato, no una anomalía.
				return null
			}

		val crudo = raiz.int(CAMPO) ?: return null

		// En un 422 el valor es **1 o más**: el fallo que agota la cuenta no es
		// un 422, es el 423 con su `Retry-After`. Un 0 es un panel que cuenta
		// distinto, y adivinar cuál de las dos cosas quiso decir sería inventar
		// el número que §6 prohíbe inventar.
		if (crudo < 1 || crudo > TOPE) {
			LiveLog.warn("perfiles.intentosFueraDeRango", "valor" to crudo, "tope" to TOPE)
			return null
		}

		return crudo
	}

	private const val CAMPO = "intentosRestantes"

	/**
	 * El tope de §6: cinco intentos antes del bloqueo.
	 *
	 * Un panel que diga más está contando otra cosa, y enseñarlo sería poner una
	 * cifra sin sentido justo en la pantalla donde el abonado decide si sigue
	 * intentando o llama al proveedor.
	 */
	private const val TOPE = 5

	private val lector = Json { ignoreUnknownKeys = true; isLenient = false }
}
