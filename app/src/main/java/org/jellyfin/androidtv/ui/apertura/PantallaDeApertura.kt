package org.jellyfin.androidtv.ui.apertura

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.graphics.drawable.toBitmap
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.livetv.LiveTuning
import org.jellyfin.livetv.config.Apertura
import org.jellyfin.livetv.config.EfectoDeApertura
import org.jellyfin.livetv.config.ACENTO_NEUTRO
import org.jellyfin.livetv.config.LoQueSePinta
import org.jellyfin.livetv.config.efectoQueToca
import org.jellyfin.livetv.config.hayFirma
import org.jellyfin.livetv.config.loQueSePinta
import org.jellyfin.livetv.config.tramo
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * La apertura.
 *
 * **Con el ISP reconocido abre su marca, no la nuestra.** Decisión de Edgar del
 * 28-dic, que revisa la que él mismo tomó esa tarde: dentro de la app la marca
 * es la del ISP (`CLAUDE.md` §8), y un logo nuestro delante compite con la de
 * nuestro propio cliente en su propia caja. La app se identifica con una firma
 * pequeña debajo, que es lo que hace un fabricante y no un competidor. Sin ISP
 * reconocido, el logo de Palomera como siempre.
 *
 * **No hay vídeo, y está decidido** (`REGISTRY_SCHEMA.md` §3): los trece
 * efectos los programa la app con el logo y el acento del ISP. Un vídeo abriría
 * un decodificador en el primer segundo del arranque, en cajas que no podemos
 * probar, y en esta pila un decodificador falla con la pantalla en negro y sin
 * decir nada.
 *
 * **Todo cuelga de un solo reloj en milisegundos**, y por eso los tiempos de
 * cada efecto se leen aquí tal como se escribieron —«el nombre a los 900, el
 * brillo de 1450 a 2380»—. Corregir una animación mirando la pantalla es
 * cambiar un número; con animaciones encadenadas habría que recalcular la
 * cadena entera.
 */
@Composable
@Suppress("LongMethod", "CyclomaticComplexMethod")
fun PantallaDeApertura(
	plan: Apertura,
	logoDelIsp: File?,
	hayMarcaGuardada: Boolean,
	simboloDelIsp: File?,
	nombreDelIsp: File?,
	efecto: EfectoDeApertura,
	acento: Color,
	alTerminarElTope: () -> Unit,
) {
	Box(
		modifier = Modifier
			.fillMaxSize()
			.background(colorResource(id = R.color.not_quite_black)),
		contentAlignment = Alignment.Center,
	) {
		val logo = recordarMapa(logoDelIsp)
		val simbolo = recordarMapa(simboloDelIsp) ?: logo
		val nombre = recordarMapa(nombreDelIsp)

		// **La firma sola no sale nunca.** Mientras se resuelve quién es el
		// ISP —y también si su PNG no se pudo decodificar— se pinta la
		// apertura de Palomera de siempre. La regla y su porqué están en
		// [loQueSePinta]: el estado «resolviendo» existía para evitar un
		// parpadeo Palomera → ISP, y el remedio salió peor que la enfermedad.
		// Un parpadeo dura un cuadro; lo que Edgar vio el 28-dic en la caja
		// fueron casi tres segundos de fondo oscuro con una línea gris.
		val que = loQueSePinta(plan, hayLogo = logo != null, hayMarcaGuardada = hayMarcaGuardada)

		// Unos cuadros con el fondo, esperando al logo del ISP que ya está en
		// disco. Lo de antes es la ventana de arranque de Android, del mismo
		// color, así que no se ve nada: ni un parpadeo de Palomera ni un salto.
		if (que == LoQueSePinta.FONDO) return@Box

		// **Palomera se dibuja con el mismo motor que el ISP** desde el 29-dic
		// (ver [efectoQueToca]), y por eso hay que rasterizarla: su logo es un
		// vector y [EfectoDibujado] trabaja con mapas de bits. Si no se pudiera,
		// se pinta quieta como hasta hoy — una apertura sin animación es un
		// detalle, una pantalla en negro no lo es.
		val palomera = recordarVector(R.drawable.app_logo)
		if (que == LoQueSePinta.PALOMERA && palomera == null) {
			LogoDePalomera()
			return@Box
		}
		// **Partida en dos, igual que la marca de un ISP que manda las tres
		// piezas** (decisión de Edgar del 29-dic). Con el logo entero,
		// `destello` giraba la palabra, y a media vuelta «Palomera» se lee al
		// revés. Si alguna de las dos no se pudiera rasterizar, `partido` se
		// apaga solo y vuelve a girar el logo completo.
		val palomeraSimbolo = recordarVector(R.drawable.app_logo_simbolo)
		val palomeraNombre = recordarVector(R.drawable.app_logo_nombre)
		val palomeraPartida = palomeraSimbolo != null && palomeraNombre != null

		val esDelIsp = que == LoQueSePinta.MARCA_DEL_ISP
		val suSimbolo = when {
			esDelIsp -> simbolo
			palomeraPartida -> palomeraSimbolo
			else -> palomera
		}
		val suNombre = if (esDelIsp) nombre else palomeraNombre
		val suLogo = if (esDelIsp) logo else palomera
		// El acento de un ISP no pinta el halo de **nuestro** logo. Pasa cuando
		// su PNG no se pudo decodificar: el plan es del ISP y lo que se ve es
		// Palomera.
		val suAcento = if (esDelIsp) acento else Color(ACENTO_NEUTRO)
		val suEfecto = efectoQueToca(que, efecto)

		var ms by remember { mutableLongStateOf(0L) }
		LaunchedEffect(suEfecto) {
			val cero = withFrameMillis { it }
			while (ms < LiveTuning.APERTURA_MAX_MS) {
				ms = withFrameMillis { it } - cero
			}
			// Para Palomera no cambia nada y da igual llamarlo: su apertura no
			// retiene el arranque —`ProgresoDeApertura.empieza` la da por
			// terminada en cuanto empieza— así que dura lo que tarde la app en
			// estar lista, y la animación se ve en ese hueco. Animarla **no**
			// añade ni un milisegundo al arranque de nadie.
			alTerminarElTope()
		}

		EfectoDibujado(suEfecto, ms, suSimbolo, suNombre, suLogo, suAcento)
		if (hayFirma(que)) Firma(alpha = 0.6f * tramo(ms, FIRMA_DESDE_MS, FIRMA_DESDE_MS + 400))
	}
}

@Composable
@Suppress("LongMethod", "CyclomaticComplexMethod", "LongParameterList")
private fun EfectoDibujado(
	efecto: EfectoDeApertura,
	ms: Long,
	simbolo: ImageBitmap?,
	nombre: ImageBitmap?,
	logo: ImageBitmap?,
	acento: Color,
) {
	// Los efectos que separan símbolo y nombre sólo pueden hacerlo si el
	// registro mandó las dos piezas. Si no, mueven el logo entero: se ve peor
	// que lo pedido y muchísimo mejor que no verse.
	val partido = nombre != null && simbolo !== logo

	when (efecto) {
		EfectoDeApertura.NINGUNA -> Pieza(logo)

		EfectoDeApertura.APARECER -> Pieza(logo, alpha = tramo(ms, 0, 700))

		EfectoDeApertura.ACERCAR -> {
			val t = tramo(ms, 0, 800)
			Pieza(logo, alpha = t, escala = 0.85f + 0.15f * t)
		}

		EfectoDeApertura.DESLIZAR -> {
			val t = tramo(ms, 0, 800)
			Pieza(logo, alpha = t, desplazaX = -260f * (1f - t))
		}

		EfectoDeApertura.PULSO -> {
			val t = tramo(ms, 0, 900)
			val latido = 1f - abs(0.5f - t) * 2f
			Pieza(logo, escala = 1f + 0.08f * latido)
		}

		EfectoDeApertura.DESTELLO -> {
			val entra = tramo(ms, 0, 750)
			val brillo = tramo(ms, 1_450, 2_380)
			Halo(acento, alpha = entra * (1f - tramo(ms, 750, 1_400)) * 0.5f, radio = 0.9f)
			ParSimboloNombre(
				simbolo, nombre, logo, partido,
				alphaSimbolo = entra,
				escalaSimbolo = 0.4f + 0.6f * entra,
				giroSimbolo = 360f * (1f - entra),
				alphaNombre = tramo(ms, 900, 1_500),
				brillo = brillo,
			)
		}

		EfectoDeApertura.REBOTE -> {
			val caida = tramo(ms, 0, 1_200)
			val y = alturaDelRebote(caida)
			val aplaste = 1f + 0.18f * aplasteDelRebote(caida)
			ParSimboloNombre(
				simbolo, nombre, logo, partido,
				alphaSimbolo = if (ms > 0) 1f else 0f,
				desplazaYSimbolo = -y * 420f,
				escalaXSimbolo = aplaste,
				escalaYSimbolo = 2f - aplaste,
				alphaNombre = tramo(ms, 1_240, 1_940),
			)
		}

		EfectoDeApertura.CORTINA -> {
			val franja = tramo(ms, 0, 1_280)
			val t = tramo(ms, 640, 1_280)
			Pieza(logo, alpha = t, escala = 1.22f - 0.22f * t)
			Franjas(acento, franja)
		}

		EfectoDeApertura.IMPACTO -> {
			val golpe = tramo(ms, 0, 650)
			Onda(acento, tramo(ms, 390, 1_300))
			Halo(acento, alpha = (1f - tramo(ms, 390, 1_100)) * 0.45f, radio = 1.1f)
			Pieza(logo, alpha = golpe, escala = 5f - 4f * golpe)
		}

		EfectoDeApertura.PARTICULAS -> {
			Particulas(acento, tramo(ms, 0, 1_150))
			ParSimboloNombre(
				simbolo, nombre, logo, partido,
				alphaSimbolo = tramo(ms, 880, 1_300),
				alphaNombre = tramo(ms, 1_410, 1_900),
			)
		}

		EfectoDeApertura.ORBITA -> {
			Orbita(acento, tramo(ms, 0, 1_300))
			ParSimboloNombre(
				simbolo, nombre, logo, partido,
				alphaSimbolo = tramo(ms, 500, 1_200),
				alphaNombre = tramo(ms, 1_460, 1_950),
			)
		}

		EfectoDeApertura.NEON -> {
			val encendido = parpadeoDeNeon(ms)
			Halo(acento, alpha = encendido * 0.5f, radio = 0.95f)
			Pieza(logo, alpha = encendido)
		}

		EfectoDeApertura.MONEDA -> {
			val giro = tramo(ms, 0, 1_250)
			// `cos` de dos vueltas y media: la escala en X hace de perspectiva
			// sin necesidad de cámara ni de 3D.
			val cara = abs(cos(giro * GIROS_DE_MONEDA * Math.PI).toFloat())
			ParSimboloNombre(
				simbolo, nombre, logo, partido,
				alphaSimbolo = 1f,
				escalaXSimbolo = 0.04f + 0.96f * cara,
				alphaNombre = tramo(ms, 1_380, 1_900),
			)
		}
	}
}

// ---- las piezas ----

@Composable
private fun recordarMapa(archivo: File?): ImageBitmap? = remember(archivo) {
	archivo?.let { runCatching { BitmapFactory.decodeFile(it.absolutePath) }.getOrNull() }
		?.asImageBitmap()
}

@Composable
@Suppress("LongParameterList")
private fun Pieza(
	mapa: ImageBitmap?,
	alpha: Float = 1f,
	escala: Float = 1f,
	escalaX: Float = escala,
	escalaY: Float = escala,
	giro: Float = 0f,
	desplazaX: Float = 0f,
	desplazaY: Float = 0f,
	anchoRelativo: Float = 0.55f,
	brillo: Float = -1f,
) {
	if (mapa == null) return
	Image(
		bitmap = mapa,
		contentDescription = null,
		contentScale = ContentScale.Fit,
		modifier = Modifier
			.fillMaxWidth(anchoRelativo)
			.graphicsLayer {
				this.alpha = alpha
				this.scaleX = escalaX
				this.scaleY = escalaY
				this.rotationZ = giro
				this.translationX = desplazaX
				this.translationY = desplazaY
			}
			.then(
				// El brillo que cruza el logo del efecto «destello»: una banda
				// clara dibujada **encima** y recortada a la silueta.
				if (brillo < 0f) Modifier else Modifier.drawWithContent {
					drawContent()
					val x = size.width * (brillo * 2f - 0.5f)
					drawRect(
						brush = Brush.horizontalGradient(
							0f to Color.Transparent,
							0.5f to Color.White.copy(alpha = 0.55f * (1f - abs(brillo - 0.5f) * 2f)),
							1f to Color.Transparent,
							startX = x - size.width * 0.25f,
							endX = x + size.width * 0.25f,
						),
					)
				}
			),
	)
}

@Composable
@Suppress("LongParameterList")
private fun ParSimboloNombre(
	simbolo: ImageBitmap?,
	nombre: ImageBitmap?,
	logo: ImageBitmap?,
	partido: Boolean,
	alphaSimbolo: Float = 1f,
	alphaNombre: Float = 0f,
	escalaSimbolo: Float = 1f,
	escalaXSimbolo: Float = escalaSimbolo,
	escalaYSimbolo: Float = escalaSimbolo,
	giroSimbolo: Float = 0f,
	desplazaYSimbolo: Float = 0f,
	brillo: Float = -1f,
) {
	if (!partido) {
		// Sin las dos piezas, el efecto se aplica al logo entero.
		Pieza(
			logo, alpha = maxOf(alphaSimbolo, alphaNombre), escalaX = escalaXSimbolo,
			escalaY = escalaYSimbolo, giro = giroSimbolo, desplazaY = desplazaYSimbolo,
			brillo = brillo,
		)
		return
	}
	// **Las dos posiciones se calculan del ancho de la pantalla, no en píxeles
	// fijos**, y eso es lo que arregla el solape que se veía: con un
	// desplazamiento constante, el rombo caía encima del principio del nombre
	// en 1920 y se habría separado de más en 1280. Puestos en fracción, el par
	// queda centrado y con su hueco en cualquier pantalla.
	BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
		val ancho = constraints.maxWidth.toFloat()
		// símbolo 16 % + hueco 2 % + nombre 34 % = 52 %, centrado.
		val xSimbolo = -0.18f * ancho
		val xNombre = 0.09f * ancho
		Pieza(
			simbolo, alpha = alphaSimbolo, escalaX = escalaXSimbolo, escalaY = escalaYSimbolo,
			giro = giroSimbolo,
			// Se corre al ritmo al que el nombre aparece: hasta que el nombre
			// no está, el símbolo manda y se queda en el centro.
			desplazaX = xSimbolo * alphaNombre,
			desplazaY = desplazaYSimbolo,
			anchoRelativo = 0.16f, brillo = brillo,
		)
		Pieza(
			nombre, alpha = alphaNombre, desplazaX = xNombre,
			anchoRelativo = 0.34f, brillo = brillo,
		)
	}
}

@Composable
private fun Halo(acento: Color, alpha: Float, radio: Float) {
	if (alpha <= 0f) return
	Box(
		Modifier
			.fillMaxSize()
			.drawBehind {
				drawCircle(
					brush = Brush.radialGradient(
						0f to acento.copy(alpha = alpha),
						1f to Color.Transparent,
						center = center,
						radius = size.minDimension * radio * 0.5f,
					),
					radius = size.minDimension * radio * 0.5f,
				)
			}
	)
}

@Composable
private fun Onda(acento: Color, t: Float) {
	if (t <= 0f || t >= 1f) return
	Box(
		Modifier
			.fillMaxSize()
			.drawBehind {
				drawCircle(
					color = acento.copy(alpha = 0.55f * (1f - t)),
					radius = size.minDimension * 0.15f + size.minDimension * 0.6f * t,
					style = androidx.compose.ui.graphics.drawscope.Stroke(width = 10f * (1f - t) + 2f),
				)
			}
	)
}

@Composable
private fun Franjas(acento: Color, t: Float) {
	if (t >= 1f) return
	Box(
		Modifier
			.fillMaxSize()
			.drawBehind {
				val ancho = size.width * 0.22f
				val avance = -ancho * 2f + (size.width + ancho * 4f) * t
				// Inclinadas: el desplazamiento en X de arriba y abajo difiere.
				val sesgo = size.height * 0.35f
				listOf(acento to 0f, Color.White to ancho * 0.85f).forEach { (color, retraso) ->
					val x = avance - retraso
					val camino = androidx.compose.ui.graphics.Path().apply {
						moveTo(x + sesgo, 0f)
						lineTo(x + sesgo + ancho, 0f)
						lineTo(x + ancho, size.height)
						lineTo(x, size.height)
						close()
					}
					drawPath(camino, color)
				}
			}
	)
}

@Composable
private fun Particulas(acento: Color, t: Float) {
	if (t >= 1f) return
	Box(
		Modifier
			.fillMaxSize()
			.drawBehind {
				val restante = 1f - t
				repeat(PUNTOS) { i ->
					val angulo = i * (2.0 * Math.PI / PUNTOS)
					val radio = size.minDimension * 0.75f * restante
					val centro = Offset(
						center.x + (cos(angulo) * radio).toFloat(),
						center.y + (sin(angulo) * radio).toFloat(),
					)
					drawCircle(
						color = if (i % 2 == 0) acento else Color.White,
						radius = 3f + 5f * restante,
						center = centro,
						alpha = t.coerceAtMost(0.9f),
					)
				}
			}
	)
}

@Composable
private fun Orbita(acento: Color, t: Float) {
	if (t >= 1f) return
	Box(
		Modifier
			.fillMaxSize()
			.drawBehind {
				val radio = size.minDimension * 0.38f
				listOf(0.0, Math.PI).forEachIndexed { i, fase ->
					val angulo = fase + t * 2.0 * Math.PI * VUELTAS_DE_ORBITA
					drawCircle(
						color = if (i == 0) acento else Color.White,
						radius = 9f,
						center = Offset(
							center.x + (cos(angulo) * radio).toFloat(),
							center.y + (sin(angulo) * radio * 0.35f).toFloat(),
						),
						alpha = 1f - t * 0.3f,
					)
				}
			}
	)
}

@Composable
private fun Firma(alpha: Float) {
	if (alpha <= 0f) return
	Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
		Text(
			text = stringResource(R.string.livetv_apertura_firma),
			color = Color.White.copy(alpha = alpha),
			fontSize = 14.sp,
			textAlign = TextAlign.Center,
			modifier = Modifier.fillMaxWidth().padding(bottom = 48.dp),
		)
	}
}

/**
 * Un vector de la app como mapa de bits, para que [EfectoDibujado] pueda moverlo.
 *
 * El motor de efectos trabaja con mapas de bits porque las piezas de un ISP
 * llegan como PNG; las nuestras son vectores, así que hay que rasterizarlas. Se
 * hace una vez por pantalla.
 *
 * **La proporción sale del propio dibujo**, no de un número escrito aquí: las
 * tres piezas tienen recuadros distintos y escribir sus altos a mano era pedir
 * que una saliera aplastada el día que alguien ajuste un recuadro.
 *
 * El ancho es holgado a propósito: el logo ocupa el 35 % de la pantalla, o sea
 * ~670 px en una caja de 1080p, así que a 1098 no se ve el pixel ni en una de 4K
 * escalando.
 */
@Composable
private fun recordarVector(id: Int): ImageBitmap? {
	val contexto = LocalContext.current
	return remember(contexto, id) {
		runCatching {
			val d = AppCompatResources.getDrawable(contexto, id) ?: return@runCatching null
			val alto = ANCHO_PALOMERA_PX * d.intrinsicHeight / d.intrinsicWidth
			d.toBitmap(width = ANCHO_PALOMERA_PX, height = alto).asImageBitmap()
		}.getOrNull()
	}
}

@Composable
private fun LogoDePalomera() {
	Image(
		painter = painterResource(R.drawable.app_logo),
		contentDescription = stringResource(R.string.app_name),
		contentScale = ContentScale.Fit,
		modifier = Modifier.fillMaxWidth(0.35f),
	)
}

// ---- las curvas, aparte para que se lean ----

/** Altura del rebote: cae y bota dos veces, cada vez menos. */
private fun alturaDelRebote(t: Float): Float {
	if (t >= 1f) return 0f
	val saltos = listOf(0f to 0.55f, 0.55f to 0.82f, 0.82f to 1f)
	val alturas = listOf(1f, 0.28f, 0.09f)
	saltos.forEachIndexed { i, (desde, hasta) ->
		if (t in desde..hasta) {
			val u = (t - desde) / (hasta - desde)
			// Parábola: sale de la altura y llega al suelo.
			return alturas[i] * (if (i == 0) (1f - u) * (1f - u) else 4f * u * (1f - u))
		}
	}
	return 0f
}

/** Cuánto se aplasta al tocar suelo: máximo justo en cada aterrizaje. */
private fun aplasteDelRebote(t: Float): Float {
	val aterrizajes = listOf(0.55f, 0.82f, 1f)
	val cerca = aterrizajes.minOf { abs(t - it) }
	return (1f - (cerca / 0.07f)).coerceIn(0f, 1f)
}

/** El encendido del neón: dos parpadeos como mucho, y luego fijo. */
private fun parpadeoDeNeon(ms: Long): Float = when {
	ms < 150 -> 0f
	ms < 1_300 -> {
		val t = tramo(ms, 150, 1_300)
		// Dos parpadeos al principio que se van calmando hasta quedar fijo.
		val titileo = sin(t * 2.0 * Math.PI * PARPADEOS).toFloat()
		(t + 0.45f * titileo * (1f - t)).coerceIn(0f, 1f)
	}
	else -> 1f
}

private const val PUNTOS = 28
private const val VUELTAS_DE_ORBITA = 1.6
private const val GIROS_DE_MONEDA = 2.5
private const val PARPADEOS = 2.0
private const val FIRMA_DESDE_MS = 1_500L

/** Ancho al que se rasteriza el logo de Palomera. Ver [recordarLogoDePalomera]. */
private const val ANCHO_PALOMERA_PX = 1_098
