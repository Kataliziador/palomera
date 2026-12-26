package org.jellyfin.androidtv.ui.perfiles

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.ui.livetv.LiveTvCatalog
import org.jellyfin.livetv.perfiles.AccesoAPerfiles
import org.jellyfin.livetv.perfiles.CambioDePin
import org.jellyfin.livetv.perfiles.ControlParental
import org.jellyfin.livetv.perfiles.CuerpoDeEdicion
import org.jellyfin.livetv.perfiles.ListaDePerfiles
import org.jellyfin.livetv.perfiles.MotivoDelPanel
import org.jellyfin.livetv.perfiles.Perfil
import org.jellyfin.livetv.perfiles.RespuestaDelPanel
import org.jellyfin.livetv.perfiles.TramiteDePin
import org.jellyfin.livetv.diagnostics.LiveLog

/**
 * «Administrar perfiles» de principio a fin: la lista, la ficha, los dos PIN y
 * el aviso de borrado.
 *
 * ## Dónde está la lógica, y dónde no
 *
 * Las reglas viven en el módulo y tienen pruebas: [CuerpoDeEdicion] arma lo que
 * se manda, [TramiteDePin] lleva los pasos del PIN y [ControlParental] dice
 * cuándo hace falta el del principal. Aquí sólo quedan la navegación entre
 * pantallas y las llamadas al panel.
 *
 * **No es reparto decorativo.** Equivocarse en cualquiera de las tres cuesta
 * caro y en silencio: un cuerpo de edición de más cambia algo que nadie tocó,
 * un paso de PIN de menos gasta un intento del abonado, y un control parental
 * mal decidido deja a un peque entrando al perfil del titular. Las tres se
 * ejercitan sin panel y sin tele, y **son las mismas que leen Roku y las smart
 * TV**.
 *
 * ## Los tres defectos que esta pantalla no puede repetir
 *
 * Los encontró Edgar probando Samsung, y están escritos aquí porque es donde se
 * vuelven a cometer:
 *
 * 1. **el nombre se ve mientras se escribe** — lo resuelve [PantallaDeEdicion];
 * 2. **un PIN actual equivocado vuelve a pedir el actual, no cierra el trámite
 *    ni gasta el paso siguiente** — es el 422 de [TramiteDePin.respuesta], y es
 *    la razón de que el trámite sea un objeto y no tres pantallas seguidas;
 * 3. **el aviso de borrado nombra al perfil** — lo resuelve [PantallaDeAviso].
 */
@Composable
fun AdministracionDePerfiles(
	onSalir: () -> Unit,
) {
	val context = LocalContext.current
	val alcance = rememberCoroutineScope()
	val catalogo = remember(context) { LiveTvCatalog.of(context) }

	var lista by remember { mutableStateOf<ListaDePerfiles?>(null) }
	var paso by remember { mutableStateOf<PasoDeAdministracion>(PasoDeAdministracion.Lista) }
	var mensaje by remember { mutableStateOf<String?>(null) }
	var esperando by remember { mutableStateOf(false) }

	suspend fun recargar() {
		val r = catalogo.cargarPerfiles()
		if (r.lista == null) onSalir() else lista = r.lista
	}

	LaunchedEffect(Unit) { recargar() }

	/**
	 * Lo que se hace con una respuesta del panel que no es un PIN.
	 *
	 * **Un fallo nunca deja la pantalla igual que estaba.** Es el defecto que ya
	 * costó una tarde con el 409 del cupo: sin aviso, el abonado pulsa otra vez
	 * creyendo que no le hizo caso el mando.
	 */
	suspend fun tras(r: RespuestaDelPanel, alVolver: PasoDeAdministracion) {
		esperando = false
		if (r.acceso == AccesoAPerfiles.OK) {
			mensaje = null
			recargar()
			paso = alVolver
		} else {
			mensaje = textoDelFalloDeAdministracion(context, r.acceso, r.motivo)
			LiveLog.warn(
				"perfiles.administrar",
				"acceso" to r.acceso.name,
				"codigo" to r.codigo,
				"motivo" to r.motivo?.name,
			)
		}
	}

	/**
	 * **ATRÁS vuelve un paso, no cierra la app.**
	 *
	 * Medido el 23-dic en el Android TV virtual: sin esto, ATRÁS desde la ficha
	 * de un perfil salía al lanzador de la tele. En una caja eso no es un
	 * inconveniente, es perder el sitio: el abonado vuelve a abrir la app, pasa
	 * otra vez por «¿Quién está viendo?» y no sabe si lo que estaba cambiando se
	 * guardó.
	 *
	 * El camino es el mismo que el de ir hacia dentro, al revés: del aviso de
	 * borrado a la ficha, de la ficha a la lista, y de la lista fuera.
	 */
	BackHandler {
		mensaje = null
		paso = when (val p = paso) {
			PasoDeAdministracion.Lista -> {
				onSalir()
				PasoDeAdministracion.Lista
			}
			PasoDeAdministracion.Crear -> PasoDeAdministracion.Lista
			is PasoDeAdministracion.Editar -> PasoDeAdministracion.Lista
			is PasoDeAdministracion.Borrar -> PasoDeAdministracion.Editar(p.perfil)
			is PasoDeAdministracion.AntesElPin -> PasoDeAdministracion.Crear
			// Un trámite de PIN a medias se abandona entero: dejar el paso a
			// medias guardado haría que volver a entrar pidiera «el PIN nuevo»
			// sin haber pedido el actual.
			is PasoDeAdministracion.PinDePerfil -> PasoDeAdministracion.Editar(p.perfil)
			is PasoDeAdministracion.PinDeAdultos -> PasoDeAdministracion.Lista
		}
	}

	val actual = lista
	if (actual == null) return

	when (val p = paso) {
		PasoDeAdministracion.Lista -> {
			// **El control parental abierto se avisa, no se bloquea.** El
			// contrato aplica la regla a lo que cambia, no a lo que ya existe,
			// porque romper una lista que ya estaba mal dejaría a esa casa sin
			// poder ver nada. El de la oficina es justo uno así.
			val principal = actual.perfiles.firstOrNull { it.principal }
			val parentalAbierto = ControlParental.faltaElPinDelPrincipal(actual.perfiles)

			PantallaDeAdministrar(
			lista = actual,
			nombreDelPrincipal = principal?.nombre,
			onCerrarParental = if (parentalAbierto && principal != null) {
				{
					mensaje = null
					paso = PasoDeAdministracion.PinDePerfil(
						perfil = principal,
						tramite = TramiteDePin.empieza(yaTienePin = principal.tienePin),
					)
				}
			} else {
				null
			},
			onEditar = { perfil ->
				mensaje = null
				paso = PasoDeAdministracion.Editar(perfil)
			},
			onCrear = {
				mensaje = null
				// **Antes de crear un infantil, el PIN del principal.** Un
				// control parental que cualquiera apaga sin saber nada no
				// protege de nada: el peque vuelve a esta pantalla y entra al
				// perfil del titular. La regla es de [ControlParental] y la
				// decisión de enseñar la puerta es de aquí.
				paso = PasoDeAdministracion.Crear
			},
			onPinDeAdultos = {
				mensaje = null
				paso = PasoDeAdministracion.PinDeAdultos(TramiteDePin.empieza(yaTienePin = false))
			},
			)
		}

		is PasoDeAdministracion.Editar -> PantallaDeEdicion(
			nombreInicial = p.perfil.nombre,
			infantilInicial = p.perfil.infantil,
			esNuevo = false,
			tienePin = p.perfil.tienePin,
			sePuedeBorrar = !p.perfil.principal,
			// El principal no puede volverse infantil: dejaría el contrato sin
			// nadie que pueda administrarlo.
			sePuedeCambiarInfantil = !p.perfil.principal,
			mensaje = mensaje,
			esperando = esperando,
			onGuardar = { nombre, infantil ->
				esperando = true
				alcance.launch {
					val cuerpo = CuerpoDeEdicion.de(
						nombre = nombre.takeIf { it.trim() != p.perfil.nombre },
						infantil = infantil.takeIf { it != p.perfil.infantil },
					)
					tras(catalogo.editarPerfil(p.perfil.id, cuerpo), PasoDeAdministracion.Lista)
				}
			},
			onPonerPin = {
				mensaje = null
				paso = PasoDeAdministracion.PinDePerfil(
					perfil = p.perfil,
					tramite = TramiteDePin.empieza(yaTienePin = p.perfil.tienePin),
				)
			},
			onQuitarPin = {
				mensaje = null
				// Quitar siempre pide el actual: «el que se puede quitar sin
				// saberlo no es un PIN» (§6 del contrato).
				paso = PasoDeAdministracion.PinDePerfil(
					perfil = p.perfil,
					tramite = TramiteDePin.empieza(yaTienePin = true).copy(quitando = true),
				)
			},
			onBorrar = {
				mensaje = null
				paso = PasoDeAdministracion.Borrar(p.perfil)
			},
		)

		PasoDeAdministracion.Crear -> PantallaDeEdicion(
			nombreInicial = "",
			infantilInicial = false,
			esNuevo = true,
			tienePin = false,
			sePuedeBorrar = false,
			sePuedeCambiarInfantil = true,
			mensaje = mensaje,
			esperando = esperando,
			onGuardar = { nombre, infantil ->
				if (nombre.isBlank()) {
					mensaje = context.getString(R.string.livetv_perfiles_falta_nombre)
				} else if (infantil && ControlParental.crearInfantilPideElPin(actual.perfiles)) {
					paso = PasoDeAdministracion.AntesElPin(nombre)
				} else {
					esperando = true
					alcance.launch {
						tras(catalogo.crearPerfil(nombre, infantil), PasoDeAdministracion.Lista)
					}
				}
			},
			onPonerPin = {},
			onQuitarPin = {},
			onBorrar = {},
		)

		is PasoDeAdministracion.AntesElPin -> PantallaDeAviso(
			titulo = stringResource(R.string.livetv_perfiles_antes_el_pin_titulo),
			cuerpo = stringResource(R.string.livetv_perfiles_antes_el_pin_aviso),
			textoDeSeguir = stringResource(R.string.livetv_perfiles_antes_el_pin_boton),
			textoDeVolver = stringResource(R.string.livetv_perfiles_cancelar),
			onVolver = { paso = PasoDeAdministracion.Crear },
			onSeguir = {
				val principal = actual.perfiles.firstOrNull { it.principal }
				paso = if (principal == null) {
					PasoDeAdministracion.Lista
				} else {
					PasoDeAdministracion.PinDePerfil(
						perfil = principal,
						tramite = TramiteDePin.empieza(yaTienePin = principal.tienePin),
						// Al acabar, volver a crear el infantil que se quedó a
						// medias en vez de soltar al abonado en la lista.
						despues = PasoDeAdministracion.Crear,
					)
				}
			},
		)

		is PasoDeAdministracion.Borrar -> PantallaDeAviso(
			titulo = stringResource(R.string.livetv_perfiles_borrar_titulo, p.perfil.nombre),
			cuerpo = stringResource(R.string.livetv_perfiles_borrar_aviso),
			textoDeSeguir = stringResource(R.string.livetv_perfiles_borrar_si, p.perfil.nombre),
			textoDeVolver = stringResource(R.string.livetv_perfiles_cancelar),
			destructivo = true,
			onVolver = { paso = PasoDeAdministracion.Editar(p.perfil) },
			onSeguir = {
				esperando = true
				alcance.launch {
					tras(catalogo.borrarPerfil(p.perfil.id), PasoDeAdministracion.Lista)
				}
			},
		)

		is PasoDeAdministracion.PinDePerfil -> TramiteEnPantalla(
			tramite = p.tramite,
			titulo = stringResource(R.string.livetv_pin_titulo_perfil, p.perfil.nombre),
			onTramite = { paso = p.copy(tramite = it) },
			onEnviar = { t ->
				val cambio = when {
					t.quitando -> CambioDePin.Quita(actual = t.actual.orEmpty())
					t.actual != null -> CambioDePin.Cambia(nuevo = t.nuevo.orEmpty(), actual = t.actual!!)
					else -> CambioDePin.Pone(nuevo = t.nuevo.orEmpty())
				}
				catalogo.editarPerfil(p.perfil.id, CuerpoDeEdicion.de(pin = cambio))
			},
			onHecho = {
				alcance.launch {
					recargar()
					paso = p.despues ?: PasoDeAdministracion.Lista
				}
			},
			onCerrado = { paso = p.despues ?: PasoDeAdministracion.Lista },
		)

		is PasoDeAdministracion.PinDeAdultos -> TramiteEnPantalla(
			tramite = p.tramite,
			titulo = stringResource(R.string.livetv_pin_titulo_adultos),
			onTramite = { paso = p.copy(tramite = it) },
			// **Se empieza pidiendo el nuevo, no el actual**, porque el contrato
			// no dice si ya hay uno: `ListaDePerfiles` no trae ese dato. Si lo
			// había, el panel contesta 422 y [TramiteDePin.respuesta] manda sola
			// a pedir el actual. Adivinarlo sería inventarse un paso.
			onEnviar = { t -> catalogo.pinDeAdultos(nuevo = t.nuevo, actual = t.actual) },
			onHecho = {
				Toast.makeText(context, R.string.livetv_perfiles_pin_guardado, Toast.LENGTH_SHORT).show()
				paso = PasoDeAdministracion.Lista
			},
			onCerrado = { paso = PasoDeAdministracion.Lista },
		)
	}
}

/** Dónde está el abonado dentro de «Administrar perfiles». */
sealed interface PasoDeAdministracion {
	data object Lista : PasoDeAdministracion
	data object Crear : PasoDeAdministracion
	data class Editar(val perfil: Perfil) : PasoDeAdministracion
	data class Borrar(val perfil: Perfil) : PasoDeAdministracion
	/** El PIN del principal que hace falta antes de crear el infantil `nombre`. */
	data class AntesElPin(val nombre: String) : PasoDeAdministracion
	data class PinDePerfil(
		val perfil: Perfil,
		val tramite: TramiteDePin.Tramite,
		val despues: PasoDeAdministracion? = null,
	) : PasoDeAdministracion
	data class PinDeAdultos(val tramite: TramiteDePin.Tramite) : PasoDeAdministracion
}

/**
 * Qué se le dice al abonado cuando el panel no deja hacer el cambio.
 *
 * **El motivo manda sobre el código**, porque los siete 409 de §7.bis piden lo
 * mismo de la app —decir qué pasó y no tocar nada— y lo único que los
 * distingue es qué tiene que arreglar quien está delante. Con un mensaje único,
 * «tu plan no admite más perfiles» y «ese nombre no sirve» se parecerían, y
 * ninguna de las dos se arregla como la otra.
 *
 * Un motivo que esta versión no conozca cae en el genérico, que es lo que §10
 * pide: un panel más nuevo no puede dejar la pantalla muda.
 */
private fun textoDelFalloDeAdministracion(
	context: Context,
	acceso: AccesoAPerfiles,
	motivo: MotivoDelPanel?,
): String = context.getString(
	when (motivo) {
		MotivoDelPanel.LIMITE_DE_PERFILES -> R.string.livetv_perfiles_m_limite
		MotivoDelPanel.NO_SE_BORRA_EL_PRINCIPAL -> R.string.livetv_perfiles_m_no_borra_principal
		MotivoDelPanel.EL_PRINCIPAL_NO_ES_INFANTIL -> R.string.livetv_perfiles_m_principal_no_infantil
		MotivoDelPanel.SOLO_EL_PRINCIPAL_ADMINISTRA -> R.string.livetv_perfiles_m_solo_principal
		MotivoDelPanel.NOMBRE_NO_VALIDO -> R.string.livetv_perfiles_m_nombre
		MotivoDelPanel.AVATAR_DESCONOCIDO -> R.string.livetv_perfiles_m_avatar
		MotivoDelPanel.EL_PRINCIPAL_NECESITA_PIN -> R.string.livetv_perfiles_m_necesita_pin
		MotivoDelPanel.EL_INFANTIL_NO_LLEVA_PIN -> R.string.livetv_perfiles_m_infantil_sin_pin
		null -> when (acceso) {
			AccesoAPerfiles.NO_PERMITIDO -> R.string.livetv_perfiles_m_no_permitido
			else -> R.string.livetv_perfiles_no_se_guardo
		}
	}
)
