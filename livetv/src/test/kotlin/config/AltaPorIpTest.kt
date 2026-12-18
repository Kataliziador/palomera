package org.jellyfin.livetv.config

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

/**
 * Qué hace la app al arrancar cuando el registro reconoce la red.
 *
 * **Antes preguntaba, y preguntar sobraba.** Si el registro dice que esta red
 * es de un ISP con contrato, la caja ya sabe a qué site ir: pedirle al abonado
 * que confirme el nombre de su propio proveedor es un botón que sólo puede
 * contestarse de una forma. Desde el 18-dic entra sola y las salidas se
 * ofrecen **después**, en la pantalla del código, para quien de verdad las
 * necesite.
 *
 * **Y «no soy de este cliente» tiene que recordarse.** Sin eso, la caja de
 * quien dijo que no vuelve a entrar sola en el mismo site en cuanto se reabre
 * la app, y el abonado queda atrapado en un bucle que él no puede romper.
 */
class AltaPorIpTest : StringSpec({

	val prov = Proveedor(id = "isp-norte", nombre = "ISP Norte", serverUrl = "http://192.168.1.10:8096")

	"con la red reconocida se entra sola" {
		decidirAlta(RespuestaProveedor.Encontrado(prov), rechazados = emptySet()) shouldBe
			AltaDecidida.EntrarEn(prov)
	}

	"si ya dijo que no es de ese proveedor, se le pregunta en vez de entrar" {
		decidirAlta(RespuestaProveedor.Encontrado(prov), rechazados = setOf("isp-norte")) shouldBe
			AltaDecidida.Preguntar(prov)
	}

	"el rechazo es por proveedor, no para siempre" {
		// Si la caja se muda a la red de otro ISP, ese otro sí entra solo.
		val otro = prov.copy(id = "isp-sur", nombre = "ISP Sur")
		decidirAlta(RespuestaProveedor.Encontrado(otro), rechazados = setOf("isp-norte")) shouldBe
			AltaDecidida.EntrarEn(otro)
	}

	"sin proveedor se pide el código" {
		decidirAlta(RespuestaProveedor.Ninguno, rechazados = emptySet()) shouldBe AltaDecidida.PedirCodigo
	}

	"si el registro no contesta también se pide el código" {
		// **No se bloquea nunca**: hay cajas que llegan a la red del ISP y no a
		// internet (CLAUDE.md §6), y para ésas la ruta es el código o la
		// dirección a mano.
		decidirAlta(RespuestaProveedor.NoSeSupo, rechazados = emptySet()) shouldBe AltaDecidida.PedirCodigo
	}

	"demasiados intentos no es un caso especial para el alta" {
		decidirAlta(RespuestaProveedor.DemasiadosIntentos, rechazados = emptySet()) shouldBe
			AltaDecidida.PedirCodigo
	}

	"un rechazo que no viene al caso no estorba" {
		decidirAlta(RespuestaProveedor.Encontrado(prov), rechazados = setOf("otro", "y-otro")) shouldBe
			AltaDecidida.EntrarEn(prov)
	}

	"la caja recuerda en qué proveedor entró sola, para poder ofrecer la salida" {
		// La pantalla de acceso no sabe de dónde salió su dirección. Sin este
		// dato tendría que enseñar «no soy de este cliente» en **todos** los
		// accesos, incluido el de quien escribió la dirección a mano.
		val recordado = ProveedorRecordado(id = "isp-norte", serverUrl = "http://192.168.1.10:8096")
		salidaOfrecida(recordado, servidorActual = "http://192.168.1.10:8096") shouldBe "isp-norte"
	}

	"si el abonado escribió otra dirección, no se le ofrece esa salida" {
		val recordado = ProveedorRecordado(id = "isp-norte", serverUrl = "http://192.168.1.10:8096")
		salidaOfrecida(recordado, servidorActual = "http://otra.cosa:8096") shouldBe null
	}

	"sin alta automática previa no hay salida que ofrecer" {
		salidaOfrecida(null, servidorActual = "http://192.168.1.10:8096") shouldBe null
	}

	"la dirección se compara sin importar la barra final" {
		// `addServer` normaliza, así que lo guardado y lo activo pueden
		// diferir en una barra y seguir siendo el mismo site.
		val recordado = ProveedorRecordado(id = "isp-norte", serverUrl = "http://192.168.1.10:8096/")
		salidaOfrecida(recordado, servidorActual = "http://192.168.1.10:8096") shouldBe "isp-norte"
	}

	"con servidores ya guardados no se salta a ningún site" {
		// El salto automático es para una caja que se estrena. Si el abonado
		// —o el técnico— ya configuró un servidor, resolverle otro por IP
		// sería pisar lo que eligió.
		conviene(decidirAlta(RespuestaProveedor.Encontrado(prov), emptySet()), hayGuardados = true) shouldBe false
	}

	"sin servidores guardados y con la red reconocida, se salta" {
		conviene(decidirAlta(RespuestaProveedor.Encontrado(prov), emptySet()), hayGuardados = false) shouldBe true
	}

	"no se salta a preguntar: eso ya lo hace la pantalla de siempre" {
		// `Preguntar` significa que el abonado rechazó ese proveedor. El salto
		// automático lo devolvería justo adonde dijo que no quería ir.
		conviene(AltaDecidida.Preguntar(prov), hayGuardados = false) shouldBe false
	}

	"ni cuando hay que pedir el código" {
		conviene(AltaDecidida.PedirCodigo, hayGuardados = false) shouldBe false
	}
})
