package org.jellyfin.androidtv.ui.browsing

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import org.jellyfin.livetv.LiveTuning
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.databinding.ActivityMainBinding
import org.jellyfin.androidtv.integration.LeanbackChannelWorker
import org.jellyfin.androidtv.ui.InteractionTrackerViewModel
import org.jellyfin.androidtv.ui.background.AppBackground
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.ui.navigation.NavigationAction
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.ui.livetv.LiveTvSuspension
import org.jellyfin.androidtv.ui.livetv.MovimientoPorSuspension
import org.jellyfin.androidtv.ui.livetv.movimientoPorSuspension
import org.jellyfin.androidtv.ui.livetv.PantallaSuspendido
import org.jellyfin.androidtv.ui.screensaver.InAppScreensaver
import org.jellyfin.androidtv.ui.startup.StartupActivity
import org.jellyfin.androidtv.util.applyTheme
import org.jellyfin.androidtv.util.isMediaSessionKeyEvent
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import timber.log.Timber

class MainActivity : FragmentActivity() {
	private val navigationRepository by inject<NavigationRepository>()
	private val sessionRepository by inject<SessionRepository>()
	private val userRepository by inject<UserRepository>()
	private val interactionTrackerViewModel by viewModel<InteractionTrackerViewModel>()
	private val workManager by inject<WorkManager>()

	private lateinit var binding: ActivityMainBinding

	private val backPressedCallback = object : OnBackPressedCallback(false) {
		override fun handleOnBackPressed() {
			if (navigationRepository.canGoBack) navigationRepository.goBack()
		}
	}

	/**
	 * Con el contrato suspendido, ATRÁS cierra la app.
	 *
	 * Es lo único que queda por hacer en esa pantalla, y encerrar a alguien
	 * dentro de una aplicación que le dice que llame por teléfono sería
	 * gratuito.
	 *
	 * **Por qué por aquí y no mirando la tecla.** El primer intento lo resolvía
	 * dentro de [tragaPorSuspension], comparando con `KEYCODE_BACK`. Funciona,
	 * pero deja fuera el gesto de atrás —que no es una tecla— y Android Lint lo
	 * marca por eso (`GestureBackNavigation`): en una caja no hay gesto, en el
	 * teléfono de `movil/` sí, y los dos comparten esta decisión. Registrado
	 * **después** de [backPressedCallback], así que mientras está encendido
	 * gana él y la navegación de debajo no se mueve.
	 */
	private val cerrarPorSuspension = object : OnBackPressedCallback(false) {
		override fun handleOnBackPressed() {
			finish()
		}
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		applyTheme()

		super.onCreate(savedInstanceState)

		if (!validateAuthentication()) return

		interactionTrackerViewModel.keepScreenOn.flowWithLifecycle(lifecycle, Lifecycle.State.RESUMED)
			.onEach { keepScreenOn ->
				if (keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
				else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
			}.launchIn(lifecycleScope)

		onBackPressedDispatcher.addCallback(this, backPressedCallback)
		onBackPressedDispatcher.addCallback(this, cerrarPorSuspension)
		if (savedInstanceState == null && navigationRepository.canGoBack) navigationRepository.reset(clearHistory = true)

		navigationRepository.currentAction
			.flowWithLifecycle(lifecycle, Lifecycle.State.STARTED)
			.onEach { action ->
				handleNavigationAction(action)
				backPressedCallback.isEnabled = navigationRepository.canGoBack
				interactionTrackerViewModel.notifyInteraction(canCancel = false, userInitiated = false)
			}.launchIn(lifecycleScope)

		binding = ActivityMainBinding.inflate(layoutInflater)
		binding.background.setContent { AppBackground() }
		binding.screensaver.setContent { InAppScreensaver() }
		binding.suspension.setContent { AvisoDeContratoSuspendido() }
		setContentView(binding.root)

		// **La vigilancia del contrato vive aquí desde el 25-dic, y antes vivía
		// sólo dentro de la sección de canales.** Medido ese día por
		// Panel-Abonados en el Android TV virtual: con una película puesta, un
		// abonado suspendido la terminaba; la app sólo se enteraba al volver a
		// abrirse. La causa estaba en el código y no en el servidor —
		// `restoreSession` se llama en el arranque y nada más—, así que lo que
		// faltaba no era una comprobación nueva sino sacarla de `ui/livetv/`.
		//
		// Esta actividad hospeda **todo**, reproducción de VOD incluida: no hay
		// una actividad aparte para el reproductor. Por eso es el único sitio
		// desde el que una comprobación cubre lo que el abonado está viendo,
		// sea un canal o una película.
		//
		// El bucle despierta cada quince segundos pero **no pregunta cada quince
		// segundos**: quien decide es `comprobarSiHaceFalta`, que se guarda las
		// tres cadencias. El latido es sólo la resolución con la que se nota
		// que venció un plazo, y tiene que ser más fino que el plazo más corto
		// —hay una prueba que lo fija— o el plazo de un minuto tardaría dos.
		lifecycleScope.launch {
			while (true) {
				LiveTvSuspension.of(this@MainActivity).comprobarSiHaceFalta()
				delay(LiveTuning.VIGILAR_SUSPENSION_LATIDO_MS)
			}
		}

		// **Y tapar el vídeo no es cerrar la app: hay que pararlo.**
		// Medido el 26-dic en el Android TV virtual, y no se veía en la
		// captura — el aviso cubría la imagen y el `AudioTrack` de la app
		// seguía en `state:started`, o sea que el abonado suspendido seguía
		// **oyendo** la película. Una pantalla que dice «servicio suspendido»
		// con la banda sonora de fondo no dice nada.
		//
		// Se para volviendo al principio de la navegación, que es lo que
		// destruye el fragmento del reproductor y con él su reproductor. **No
		// se toca el camino del VOD** (§4.3): esto usa la misma llamada que
		// esta actividad ya hace al crearse, no entra en `PlaybackController`
		// ni en `VideoManager`.
		var estuvoSuspendido = false
		LiveTvSuspension.of(this).suspendido
			.flowWithLifecycle(lifecycle, Lifecycle.State.CREATED)
			.onEach { suspendido ->
				cerrarPorSuspension.isEnabled = suspendido

				when (movimientoPorSuspension(suspendido, estuvoSuspendido)) {
					MovimientoPorSuspension.AL_AVISO -> {
						estuvoSuspendido = true
						navigationRepository.reset(Destinations.suspension, clearHistory = true)
					}

					MovimientoPorSuspension.DE_VUELTA -> {
					// **Y la vuelta hay que hacerla, no esperarla.** Quitar el
					// aviso dejaría al abonado mirando la pantalla en blanco de
					// arriba, que no lleva a ningún sitio: el reproductor ya se
					// soltó y debajo no queda nada. Medido el 26-dic contra el
					// sitio de prueba: el contrato se reactiva, la vigilancia lo
					// ve al minuto —`decision=ABRIR` en la traza— y la pantalla
					// se quedaba igual.
					//
					// Ahora se vuelve al inicio, que a estas alturas ya contesta
					// 200 porque el contrato está vivo otra vez. El `else if`
					// mira que **hubo** suspensión: sin él, el primer valor del
					// flujo —`false` al arrancar— mandaría al inicio a cualquiera
					// que abriese la app en otra pantalla.
						estuvoSuspendido = false
						navigationRepository.reset(Destinations.home, clearHistory = true)
					}

					MovimientoPorSuspension.QUIETO -> Unit
				}
			}.launchIn(lifecycleScope)
	}

	override fun onResume() {
		super.onResume()

		if (!validateAuthentication()) return

		applyTheme()

		interactionTrackerViewModel.activityPaused = false
	}

	private fun validateAuthentication(): Boolean {
		if (sessionRepository.currentSession.value == null || userRepository.currentUser.value == null) {
			Timber.w("Activity ${this::class.qualifiedName} started without a session, bouncing to StartupActivity")
			startActivity(Intent(this, StartupActivity::class.java))
			finish()
			return false
		}

		return true
	}

	override fun onPause() {
		super.onPause()

		interactionTrackerViewModel.activityPaused = true
	}

	override fun onStop() {
		super.onStop()

		workManager.enqueue(OneTimeWorkRequestBuilder<LeanbackChannelWorker>().build())

		lifecycleScope.launch(Dispatchers.IO) {
			Timber.i("MainActivity stopped")
			sessionRepository.restoreSession(destroyOnly = true)
		}
	}

	private fun handleNavigationAction(action: NavigationAction) {
		interactionTrackerViewModel.notifyInteraction(canCancel = true, userInitiated = false)

		when (action) {
			is NavigationAction.NavigateFragment -> binding.contentView.navigate(action)
			NavigationAction.GoBack -> binding.contentView.goBack()

			NavigationAction.Nothing -> Unit
		}
	}

	// Forward key events to fragments
	private fun Fragment.onKeyEvent(keyCode: Int, event: KeyEvent?): Boolean {
		var result = childFragmentManager.fragments.any { it.onKeyEvent(keyCode, event) }
		if (!result && this is View.OnKeyListener) result = onKey(currentFocus, keyCode, event)
		return result
	}

	private fun onKeyEvent(keyCode: Int, event: KeyEvent?): Boolean {
		// Ignore the key event that closes the screensaver
		if (interactionTrackerViewModel.visible.value) {
			interactionTrackerViewModel.notifyInteraction(canCancel = event?.action == KeyEvent.ACTION_UP, userInitiated = true)
			return true
		}

		return supportFragmentManager.fragments
			.any { it.onKeyEvent(keyCode, event) }
	}

	override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean =
		onKeyEvent(keyCode, event) || super.onKeyDown(keyCode, event)

	override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean =
		onKeyEvent(keyCode, event) || super.onKeyUp(keyCode, event)

	override fun onKeyLongPress(keyCode: Int, event: KeyEvent?): Boolean =
		onKeyEvent(keyCode, event) || super.onKeyUp(keyCode, event)

	override fun onUserInteraction() {
		super.onUserInteraction()

		interactionTrackerViewModel.notifyInteraction(false, userInitiated = true)
	}

	/**
	 * Con el contrato suspendido no se navega por debajo del aviso.
	 *
	 * **Medido el 26-dic en el Android TV virtual**, y el primer intento no lo
	 * conseguía: el aviso vive en un `ComposeView` que no tiene el foco, así
	 * que las teclas iban al catálogo de debajo y éste abrió su menú de
	 * contexto encima del aviso. Un abonado suspendido podía seguir eligiendo
	 * película. Se ataja aquí, que es por donde pasan todas y no depende de
	 * dónde esté el foco — el mismo sitio donde ya se atajan las del
	 * salvapantallas.
	 *
	 * **ATRÁS sí pasa**, y lo recoge [cerrarPorSuspension], que cierra la app.
	 *
	 * Se nombra la tecla **para dejarla pasar, no para actuar sobre ella**: si
	 * esta función se tragase todas, `dispatchKeyEvent` consumiría también
	 * ATRÁS y el despachador —que es quien atiende además el gesto— no llegaría
	 * a enterarse. De ahí el `@Suppress`: lo que la comprobación quiere es que
	 * atrás se maneje por el despachador, y así se maneja.
	 */
	@Suppress("GestureBackNavigation")
	private fun tragaPorSuspension(event: KeyEvent): Boolean {
		if (!LiveTvSuspension.of(this).suspendido.value) return false
		return event.keyCode != KeyEvent.KEYCODE_BACK
	}

	@Suppress("RestrictedApi") // False positive
	override fun dispatchKeyEvent(event: KeyEvent): Boolean {
		if (tragaPorSuspension(event)) return true

		// Ignore the key event that closes the screensaver
		if (!event.isMediaSessionKeyEvent() && interactionTrackerViewModel.visible.value) {
			interactionTrackerViewModel.notifyInteraction(canCancel = event.action == KeyEvent.ACTION_UP, userInitiated = true)
			return true
		}

		@Suppress("RestrictedApi") // False positive
		return super.dispatchKeyEvent(event)
	}

	@Suppress("RestrictedApi") // False positive
	override fun dispatchKeyShortcutEvent(event: KeyEvent): Boolean {
		if (tragaPorSuspension(event)) return true

		// Ignore the key event that closes the screensaver
		if (!event.isMediaSessionKeyEvent() && interactionTrackerViewModel.visible.value) {
			interactionTrackerViewModel.notifyInteraction(canCancel = event.action == KeyEvent.ACTION_UP, userInitiated = true)
			return true
		}

		@Suppress("RestrictedApi") // False positive
		return super.dispatchKeyShortcutEvent(event)
	}

	override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
		// El dedo también: la misma app corre en teléfonos.
		if (LiveTvSuspension.of(this).suspendido.value) return true

		// Ignore the touch event that closes the screensaver
		if (interactionTrackerViewModel.visible.value) {
			interactionTrackerViewModel.notifyInteraction(canCancel = true, userInitiated = true)
			return true
		}

		return super.dispatchTouchEvent(ev)
	}
}

/**
 * La pantalla de contrato suspendido, encima de todo lo demás.
 *
 * **Por qué tapa en vez de navegar:** navegar deja debajo el reproductor vivo,
 * con su audio y su superficie de vídeo, y el abonado seguiría oyendo lo que
 * ya no debería ver. Esta capa es el último hijo del layout, así que cubre
 * también el vídeo, y mientras el contrato esté vivo —que es siempre— no pinta
 * absolutamente nada.
 *
 * **Se traga las teclas**, porque una pantalla que explica algo y deja al mando
 * seguir navegando por debajo no explica nada.
 *
 * **Y se quita sola.** No hay botón de salir ni hace falta reiniciar: el
 * vigilante sigue preguntando al mismo ritmo, y en cuanto el proveedor
 * reactiva, la siguiente respuesta buena borra esta capa. Eso es lo que
 * mantiene los 9 segundos que ya estaban medidos.
 */
@androidx.compose.runtime.Composable
private fun AvisoDeContratoSuspendido() {
	val contexto = androidx.compose.ui.platform.LocalContext.current
	val vigilante = androidx.compose.runtime.remember { LiveTvSuspension.of(contexto) }
	val suspendido by vigilante.suspendido.collectAsState()
	if (!suspendido) return

	// **Aquí no se tragan las teclas, y el primer intento lo hacía mal.**
	// Medido el 26-dic en el Android TV virtual: con `.focusable()` y un
	// `onPreviewKeyEvent` en este composable, el catálogo de debajo seguía
	// recibiendo la cruceta y abrió su menú de contexto **encima** del aviso.
	// La razón es que esta capa es un `ComposeView` aparte que no tiene el
	// foco —lo tiene el fragmento de abajo—, así que sus teclas no pasan por
	// aquí nunca. Quien las ataja es `dispatchKeyEvent`, más arriba.
	PantallaSuspendido(
		// Sin pie: la frase de siempre dice que el VOD sigue en Inicio, y con
		// la app entera cerrada eso ya no es verdad.
		pie = null,
	)
}
