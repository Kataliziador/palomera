package org.jellyfin.androidtv.ui.perfiles

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.livetv.LiveTvPaleta
import org.jellyfin.livetv.perfiles.ListaDePerfiles
import org.jellyfin.livetv.perfiles.Perfil

/**
 * «¿Quién está viendo?», la pantalla con la que un contrato de varios perfiles
 * elige cuál usa esta tele (`PERFILES_SCHEMA.md`).
 *
 * ## Por qué vive aquí y no en `ui/livetv/`
 *
 * Porque **no es interfaz de TV en vivo**. Un perfil decide también qué
 * bibliotecas de películas y series se ven, así que colocarla en la carpeta de
 * la sección de canales habría sido acomodarla donde no va para que la
 * comprobación a) pasara. Tiene su propia categoría en `CLAUDE.md` §4.7, abierta
 * el 21-dic para esto.
 *
 * ## Qué hace esta pantalla, y qué no
 *
 * **Enseña y elige. No entra.** Entrar a otro perfil pasa por Quick Connect y
 * por un `DeviceId` propio (§4 y §5 del contrato), que es lógica del camino de
 * entrada compartido con el VOD; eso va en su propio trozo y con validación en
 * pantalla. Aquí el `onElegir` es un callback y nada más.
 *
 * ## Las decisiones de forma, y de dónde salen
 *
 * No hay estilo nuevo: fondo, mosaico, tinta y el borde blanco de 2 dp al foco
 * son los de la sección de canales, medidos en `LiveTvPaleta` y validados en
 * pantalla. Una pantalla que se abre antes que todo lo demás y que se viera
 * distinta se leería como otra aplicación.
 *
 * **Círculos y no tarjetas.** Es lo que distingue «esto es una persona» de
 * «esto es un canal» sin una palabra, y lo que hace cualquiera que enseñe
 * perfiles. Las tarjetas rectangulares ya significan canal en esta app.
 *
 * **Sin borde en reposo**, por lo mismo que las tarjetas de canal: cinco
 * recuadros son una rejilla, y la rejilla compite con lo único que hay que ver
 * de un vistazo a tres metros, que es cuál tiene el foco.
 *
 * **El perfil infantil lleva etiqueta, no color.** Un borde de color sobre el
 * avatar es decoración que alguien tiene que aprender; la palabra «Infantil» la
 * lee el titular sin que nadie se la explique, y es él quien tiene que
 * distinguirlos de un vistazo para no meter a su hijo en el perfil equivocado.
 */
@Composable
fun PantallaDePerfiles(
	lista: ListaDePerfiles,
	onElegir: (Perfil) -> Unit,
	modifier: Modifier = Modifier,
	/**
	 * Nulo esconde el botón, y es así para **un perfil infantil**: §7.bis dice
	 * que no administra nada, y la primera defensa es no enseñárselo. La
	 * segunda —la que importa, porque una app vieja no cuenta como control
	 * parental— la pone el panel con su 409.
	 */
	onAdministrar: (() -> Unit)? = null,
	/**
	 * Nulo cuando este perfil no tiene adultos que enseñar (`oculto`), o cuando
	 * los tiene siempre a la vista (`visible`) y no hay nada que desbloquear.
	 */
	onAdultos: (() -> Unit)? = null,
	adultosAbiertos: Boolean = false,
	/**
	 * Se está entrando a un perfil ahora mismo.
	 *
	 * **Es el camino sin PIN, que pagaba la misma espera muda.** Entrar a un
	 * perfil cuesta ~673 ms medidos en la Skyworth el 26-dic sin PIN de por
	 * medio, y en ese rato esta pantalla no se movía. El del teclado lo dice en
	 * su hueco de aviso; éste no tiene teclado, así que lo dice aquí.
	 */
	entrando: Boolean = false,
) {
	Box(
		modifier = modifier
			.fillMaxSize()
			.background(LiveTvPaleta.fondo),
		contentAlignment = Alignment.Center,
	) {
		Column(horizontalAlignment = Alignment.CenterHorizontally) {
			Text(
				text = stringResource(R.string.livetv_perfiles_titulo),
				color = LiveTvPaleta.tinta,
				fontSize = 34.sp,
				fontWeight = FontWeight.SemiBold,
			)

			// El contador de teles sólo si el panel dio **los dos** números.
			// Medio contador no informa de nada (§3 del contrato).
			if (lista.enseñaContadorDeTeles) {
				Spacer(Modifier.height(10.dp))
				Text(
					text = stringResource(
						R.string.livetv_perfiles_teles,
						lista.telesEnUso ?: 0,
						lista.maxTeles ?: 0,
					),
					color = LiveTvPaleta.tintaSutil,
					fontSize = 15.sp,
				)
			}

			// Un hueco fijo, por lo mismo que en el teclado: si apareciera y
			// desapareciera, las fichas saltarían con el foco puesto.
			Box(modifier = Modifier.height(26.dp), contentAlignment = Alignment.Center) {
				if (entrando) {
					Text(
						text = stringResource(R.string.livetv_perfiles_entrando),
						color = LiveTvPaleta.tinta,
						fontSize = 15.sp,
					)
				}
			}

			Spacer(Modifier.height(18.dp))

			// **Al abrirse no hay nada elegido**, medido el 22-dic en el Android
			// TV virtual contra el contrato 2: ninguna de las dos fichas tiene su
			// borde blanco hasta que se pulsa ABAJO **dos veces**, y ACEPTAR antes
			// de eso activa «Inicio» de la barra y se sale de la pantalla.
			//
			// **Lo que no es:** la pantalla no es inoperable — con dos pulsaciones
			// se llega y el borde aparece. Lo escribí así primero y era falso; la
			// captura que lo desmiente es la de dos ABAJO.
			//
			// **Y el defecto no es de aquí**: el propio menú de desarrollador abre
			// igual, sin ninguna fila marcada. O sea que lo que falta es que el
			// contenedor ceda el foco, y hoy esta pantalla vive dentro de él. Por
			// eso este `requestFocus` **no se puede dar por validado**: se pidió,
			// se instaló y el borde seguía sin salir al abrir. Queda porque es lo
			// que va a hacer falta cuando la pantalla tenga su propio anfitrión
			// —que es como la monta el camino de verdad, no el menú—, y porque no
			// empeora nada: si la petición falla, se queda como estaba.
			//
			// `runCatching` porque pedir el foco a un nodo que aún no está en el
			// árbol lanza, y la lista llega de la red.

			val primeraFicha = remember { FocusRequester() }
			LaunchedEffect(lista.perfiles.size) {
				if (lista.perfiles.isNotEmpty()) runCatching { primeraFicha.requestFocus() }
			}

			Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
				lista.perfiles.forEachIndexed { indice, perfil ->
					FichaDePerfil(
						perfil = perfil,
						onClick = { onElegir(perfil) },
						modifier = if (indice == 0) Modifier.focusRequester(primeraFicha) else Modifier,
					)
				}
			}

			if (onAdministrar != null || onAdultos != null) {
				Spacer(Modifier.height(40.dp))
			}
			if (onAdministrar != null) {
				BotonDeFila(
					texto = stringResource(R.string.livetv_perfiles_administrar),
					onClick = onAdministrar,
				)
			}
			if (onAdultos != null) {
				Spacer(Modifier.height(10.dp))
				BotonDeFila(
					texto = stringResource(
						if (adultosAbiertos) R.string.livetv_adultos_bloquear
						else R.string.livetv_adultos_ver
					),
					onClick = onAdultos,
				)
			}
		}
	}
}

@Composable
private fun FichaDePerfil(
	perfil: Perfil,
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val interactions = remember { MutableInteractionSource() }
	val enfocada by interactions.collectIsFocusedAsState()

	Column(
		modifier = modifier
			.width(ANCHO_FICHA)
			.clickable(
				interactionSource = interactions,
				indication = null,
				onClick = onClick,
			),
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		Box(
			modifier = Modifier
				.size(DIAMETRO)
				.scale(if (enfocada) 1.06f else 1f)
				.clip(CircleShape)
				.background(if (enfocada) LiveTvPaleta.elevado else LiveTvPaleta.mosaico)
				.then(
					if (enfocada) {
						Modifier.border(BorderStroke(2.dp, Color.White), CircleShape)
					} else {
						Modifier
					}
				),
			contentAlignment = Alignment.Center,
		) {
			// **La inicial es el plan, no el respaldo** — cambiado el 22-dic por
			// decisión de Edgar, y vale para las cuatro apps. Antes aquí decía
			// que las iniciales eran lo que se veía «hasta que esta pantalla
			// sepa cargar» el avatar del catálogo de 24 (§13).
			//
			// Ya no hay nada que cargar: los avatares de animales se retiran
			// porque la inicial es «más adecuada y simple a la vista», que es
			// exactamente lo que se ve al abrir la app hoy.
			//
			// El campo `avatar` **sigue viajando y se sigue ignorando**: el
			// contrato sólo crece hacia atrás compatible, y los paneles ya
			// tienen valores guardados. Borrarlos sería una migración
			// destructiva para no ganar nada.
			Text(
				text = perfil.iniciales,
				color = LiveTvPaleta.tinta,
				fontSize = 44.sp,
				fontWeight = FontWeight.SemiBold,
			)
		}

		Spacer(Modifier.height(14.dp))

		Text(
			text = perfil.nombre,
			// Sólo el que tiene el foco se lee a plena tinta. Cinco nombres
			// blancos a la vez compiten con el círculo, que es lo que de verdad
			// dice dónde estás.
			color = if (enfocada) LiveTvPaleta.tinta else LiveTvPaleta.tintaApagada,
			fontSize = 19.sp,
			textAlign = TextAlign.Center,
			maxLines = 1,
		)

		if (perfil.infantil) {
			Spacer(Modifier.height(4.dp))
			Text(
				text = stringResource(R.string.livetv_perfiles_infantil),
				color = LiveTvPaleta.tintaSutil,
				fontSize = 13.sp,
			)
		}

		// Un perfil con PIN lo dice **antes** de que lo elijan, no después. Que
		// el teclado aparezca sin aviso convierte un dato en una sorpresa, y a
		// tres metros con un mando la sorpresa cuesta dos pulsaciones de vuelta.
		if (perfil.tienePin) {
			Spacer(Modifier.height(4.dp))
			Text(
				text = stringResource(R.string.livetv_perfiles_con_pin),
				color = LiveTvPaleta.tintaSutil,
				fontSize = 13.sp,
				modifier = Modifier.alpha(if (enfocada) 1f else 0.8f),
			)
		}
	}
}

private val DIAMETRO = 132.dp
private val ANCHO_FICHA = 160.dp
