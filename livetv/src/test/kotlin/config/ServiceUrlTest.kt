package org.jellyfin.livetv.config

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe

/**
 * La dirección de Jellyfin la escribe una persona, así que llega como llegue.
 *
 * Estas pruebas existen porque un fallo aquí no se ve: la app se cae a la
 * caché o a la lista de arranque y **parece que funciona**, enseñando los
 * canales de prueba en vez del lineup del ISP. Es el mismo modo de fallo
 * silencioso que ya nos costó horas con el `config.json` congelado.
 */
class ServiceUrlTest : StringSpec({

	fun url(direccion: String?) = ServiceUrl.configDesdeServidor(direccion, 8097, "/config.json")

	"una dirección con puerto cambia de puerto" {
		url("http://192.0.2.10:8096") shouldBe "http://192.0.2.10:8097/config.json"
	}

	"una dirección sin puerto también" {
		url("http://192.0.2.10") shouldBe "http://192.0.2.10:8097/config.json"
	}

	"la barra final no ensucia la URL" {
		url("http://192.0.2.10:8096/") shouldBe "http://192.0.2.10:8097/config.json"
	}

	"el esquema se conserva: un site con TLS no se degrada a http" {
		url("https://tv.isp.mx:8920") shouldBe "https://tv.isp.mx:8097/config.json"
	}

	"Jellyfin bajo una ruta sigue siendo la misma máquina" {
		// Es otro proceso en el mismo host, así que la ruta de Jellyfin no
		// tiene nada que ver con la del servicio de canales.
		url("https://tv.isp.mx/jellyfin") shouldBe "https://tv.isp.mx:8097/config.json"
	}

	"la consulta y el ancla se descartan" {
		url("http://host:8096/web/index.html?foo=1#x") shouldBe "http://host:8097/config.json"
	}

	"las credenciales no se arrastran a la URL del servicio" {
		url("http://usuario:clave@host:8096") shouldBe "http://host:8097/config.json"
	}

	"IPv6 literal conserva los corchetes" {
		url("http://[fd00::1]:8096") shouldBe "http://[fd00::1]:8097/config.json"
	}

	"sin esquema no se adivina" {
		// Asumir http dejaría la sección muerta en un site con TLS, y asumir
		// https la dejaría muerta en todos los demás.
		url("192.0.2.10:8096") shouldBe null
	}

	"una dirección vacía o nula no es un error, es ausencia" {
		url(null) shouldBe null
		url("") shouldBe null
		url("   ") shouldBe null
	}

	"una dirección sin host se rechaza" {
		url("http://") shouldBe null
	}

	"el espacio alrededor no estorba" {
		url("  http://host:8096  ") shouldBe "http://host:8097/config.json"
	}

	// --- el host que se le pregunta al registro ---------------------------
	//
	// Es más tolerante que la derivación de la URL de canales, y tiene que
	// serlo: aquí no hay esquema que adivinar, solo un nombre que comparar.

	"el host del registro baja a minúsculas" {
		ServiceUrl.hostDeServidor("https://RedTV.IspJelly.NET:8096/web") shouldBe "redtv.ispjelly.net"
	}

	"el host del registro quita el punto final del FQDN absoluto" {
		// Lo avisó el proyecto del autorizador: si cada lado normaliza
		// distinto, hay hosts que preguntamos y no encuentra.
		ServiceUrl.hostDeServidor("http://tv.isp.mx./") shouldBe "tv.isp.mx"
	}

	"el host del registro no necesita esquema" {
		ServiceUrl.hostDeServidor("redtv.ispjelly.net:8096") shouldBe "redtv.ispjelly.net"
		ServiceUrl.hostDeServidor("  redtv.ispjelly.net  ") shouldBe "redtv.ispjelly.net"
	}

	"el host del registro descarta credenciales, ruta, consulta y ancla" {
		ServiceUrl.hostDeServidor("https://u:p@tv.isp.mx:8096/jellyfin?x=1#y") shouldBe "tv.isp.mx"
	}

	"un IPv6 conserva los corchetes" {
		ServiceUrl.hostDeServidor("http://[FD00::1]:8096/") shouldBe "[fd00::1]"
	}

	"sin host utilizable devuelve nulo" {
		ServiceUrl.hostDeServidor(null).shouldBeNull()
		ServiceUrl.hostDeServidor("   ").shouldBeNull()
		ServiceUrl.hostDeServidor("http://").shouldBeNull()
	}

	// Las dos normalizaciones —ésta y `normalizar_host` del autorizador—
	// tienen que dar lo mismo o hay sites que se preguntan y no se encuentran.
	// El punto final las separó veintiún días (ver el caso de arriba); estos
	// dos cierran los bordes que quedaban sin cubrir por los dos lados.
	"un corchete vacío no es un host" {
		ServiceUrl.hostDeServidor("http://[]:8096").shouldBeNull()
		ServiceUrl.baseDesdeServidor("http://[]:8096", 8097).shouldBeNull()
	}

	"el punto raíz solo no es un host" {
		ServiceUrl.hostDeServidor(".").shouldBeNull()
		ServiceUrl.hostDeServidor("http://..").shouldBeNull()
	}

	// ---- la base de una URL completa, para que los perfiles sigan al mismo
	//      servicio que la lista de canales ---------------------------------

	"la base de una URL de config es esquema, host y puerto" {
		// **Medido el 22-dic y por eso existe:** en la oficina el `/config.json`
		// lo sirven dos puertos y `/v1/perfiles` sólo uno —el 8095 contesta 401
		// a esa ruta y el 8097, **404**—. Con el puerto de la convención, una
		// caja apuntada a mano al 8095 pedía la lista ahí y los perfiles al
		// 8097, y leía «este site no sirve perfiles» teniéndolos.
		ServiceUrl.baseDeUrl("http://10.0.0.5:8095/config.json") shouldBe "http://10.0.0.5:8095"
	}

	"se conserva el esquema, que un site con TLS no se degrada" {
		ServiceUrl.baseDeUrl("https://tv.miproveedor.mx:8097/config.json") shouldBe
			"https://tv.miproveedor.mx:8097"
	}

	"sin puerto explícito no se inventa ninguno" {
		ServiceUrl.baseDeUrl("https://tv.miproveedor.mx/config.json") shouldBe
			"https://tv.miproveedor.mx"
	}

	"una ruta con varios tramos no se cuela en la base" {
		ServiceUrl.baseDeUrl("http://10.0.0.5:8095/canales/v2/config.json") shouldBe
			"http://10.0.0.5:8095"
	}

	"lo que no es una URL no da base, y no lanza" {
		ServiceUrl.baseDeUrl(null) shouldBe null
		ServiceUrl.baseDeUrl("") shouldBe null
		ServiceUrl.baseDeUrl("   ") shouldBe null
		ServiceUrl.baseDeUrl("10.0.0.5:8095/config.json") shouldBe null
		ServiceUrl.baseDeUrl("no es una url") shouldBe null
	}
})
