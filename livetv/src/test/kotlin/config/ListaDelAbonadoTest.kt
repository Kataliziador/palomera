package config

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.livetv.config.MotivoDeRecarga
import org.jellyfin.livetv.config.claveDeLista
import org.jellyfin.livetv.config.porQueRecargar
import org.jellyfin.livetv.config.valeLaListaDeArranque

private const val MINUTO = 60_000L

class ListaDelAbonadoTest : StringSpec({

	// --- Qué obliga a volver a pedir la lista -------------------------------

	"la lista cargada de este mismo sitio y este mismo abonado no se vuelve a pedir" {
		porQueRecargar(
			urlCargada = "http://site/config.json",
			url = "http://site/config.json",
			abonadoCargado = "u1",
			abonado = "u1",
			msDesdeLaCarga = MINUTO,
			intervaloMs = 30 * MINUTO,
		) shouldBe MotivoDeRecarga.NINGUNO
	}

	"cambiar de abonado obliga a pedirla, aunque el servidor sea el mismo y sea reciente" {
		porQueRecargar(
			urlCargada = "http://site/config.json",
			url = "http://site/config.json",
			abonadoCargado = "u1",
			abonado = "u2",
			msDesdeLaCarga = 0,
			intervaloMs = 30 * MINUTO,
		) shouldBe MotivoDeRecarga.ABONADO
	}

	"entrar a un perfil desde una lista común también cambia de abonado" {
		porQueRecargar(
			urlCargada = "http://site/config.json",
			url = "http://site/config.json",
			abonadoCargado = null,
			abonado = "u2",
			msDesdeLaCarga = 0,
			intervaloMs = 30 * MINUTO,
		) shouldBe MotivoDeRecarga.ABONADO
	}

	"salir del perfil a la lista común también cambia de abonado" {
		porQueRecargar(
			urlCargada = "http://site/config.json",
			url = "http://site/config.json",
			abonadoCargado = "u1",
			abonado = null,
			msDesdeLaCarga = 0,
			intervaloMs = 30 * MINUTO,
		) shouldBe MotivoDeRecarga.ABONADO
	}

	"cambiar de servidor manda sobre el abonado: la lista entera es de otro site" {
		porQueRecargar(
			urlCargada = "http://viejo/config.json",
			url = "http://nuevo/config.json",
			abonadoCargado = "u1",
			abonado = "u2",
			msDesdeLaCarga = 0,
			intervaloMs = 30 * MINUTO,
		) shouldBe MotivoDeRecarga.SERVIDOR
	}

	"sin nada cargado se pide por servidor, no por tiempo" {
		porQueRecargar(
			urlCargada = null,
			url = "http://site/config.json",
			abonadoCargado = null,
			abonado = null,
			msDesdeLaCarga = 0,
			intervaloMs = 30 * MINUTO,
		) shouldBe MotivoDeRecarga.SERVIDOR
	}

	"una lista vieja del mismo abonado se refresca por tiempo" {
		porQueRecargar(
			urlCargada = "http://site/config.json",
			url = "http://site/config.json",
			abonadoCargado = "u1",
			abonado = "u1",
			msDesdeLaCarga = 31 * MINUTO,
			intervaloMs = 30 * MINUTO,
		) shouldBe MotivoDeRecarga.TIEMPO
	}

	"justo en el intervalo ya toca" {
		porQueRecargar(
			urlCargada = "http://site/config.json",
			url = "http://site/config.json",
			abonadoCargado = "u1",
			abonado = "u1",
			msDesdeLaCarga = 30 * MINUTO,
			intervaloMs = 30 * MINUTO,
		) shouldBe MotivoDeRecarga.TIEMPO
	}

	// --- Qué se puede enseñar mientras tanto --------------------------------
	//
	// Es lo que de verdad importa: un cambio de abonado no puede dejar a la
	// vista la lista del anterior. Un perfil infantil vería los canales del
	// titular.

	"sólo un refresco por tiempo conserva lo que hay en pantalla" {
		MotivoDeRecarga.TIEMPO.conservaLoQueSeVe shouldBe true
		MotivoDeRecarga.ABONADO.conservaLoQueSeVe shouldBe false
		MotivoDeRecarga.SERVIDOR.conservaLoQueSeVe shouldBe false
	}

	// --- Con qué se rellena un hueco ----------------------------------------

	"sin lista y sin copia, un site sin panel puede caer a la de arranque" {
		valeLaListaDeArranque(abonado = null) shouldBe true
	}

	"con lista por abonado no se cae a la de arranque: no es de ese perfil" {
		valeLaListaDeArranque(abonado = "u1") shouldBe false
	}

	// --- Bajo qué clave se guarda -------------------------------------------

	"sin abonado la clave es la del servidor de siempre, y lo guardado antes se sigue leyendo" {
		claveDeLista("6c4a5bb5", null) shouldBe "6c4a5bb5"
	}

	"con abonado la clave lo incluye, para que dos perfiles no compartan archivo" {
		claveDeLista("6c4a5bb5", "u1") shouldBe "6c4a5bb5.u1"
		claveDeLista("6c4a5bb5", "u2") shouldBe "6c4a5bb5.u2"
	}

	"la clave no puede salirse de su carpeta ni llevar separadores" {
		claveDeLista("manual", "../../etc/passwd") shouldBe "manual.etcpasswd"
		claveDeLista("manual", "u/1") shouldBe "manual.u1"
	}
})
