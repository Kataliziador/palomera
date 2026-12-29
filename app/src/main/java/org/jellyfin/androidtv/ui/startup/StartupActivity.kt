package org.jellyfin.androidtv.ui.startup

import android.Manifest
import android.app.SearchManager
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.add
import androidx.fragment.app.commit
import androidx.fragment.app.replace
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.JellyfinApplication
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.repository.SessionRepositoryState
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.databinding.ActivityStartupBinding
import org.jellyfin.androidtv.ui.background.AppBackground
import org.jellyfin.androidtv.ui.browsing.MainActivity
import org.jellyfin.androidtv.ui.itemhandling.ItemLauncher
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.ui.playback.MediaManager
import org.jellyfin.androidtv.ui.startup.fragment.SelectServerFragment
import org.jellyfin.androidtv.ui.startup.fragment.ServerFragment
import kotlinx.coroutines.flow.first
import org.jellyfin.androidtv.BuildConfig
import org.jellyfin.androidtv.auth.model.SessionFailure
import org.jellyfin.androidtv.ui.apertura.ProgresoDeApertura
import org.jellyfin.androidtv.ui.startup.fragment.SplashFragment
import org.jellyfin.livetv.LiveTuning
import org.jellyfin.livetv.config.ACENTO_NEUTRO
import org.jellyfin.livetv.config.Brand
import org.jellyfin.androidtv.ui.apertura.AperturaEnSegundoPlano
import org.jellyfin.livetv.config.CacheDeApertura
import org.jellyfin.livetv.config.MarcaEnDisco
import org.jellyfin.livetv.config.EfectoDeApertura
import org.jellyfin.livetv.config.RegistryRepository
import org.jellyfin.livetv.config.RespuestaProveedor
import org.jellyfin.livetv.config.aperturaQueToca
import org.jellyfin.livetv.config.marcaSiLlegaATiempo
import org.jellyfin.livetv.diagnostics.DevOptions
import java.io.File
import java.net.URI
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jellyfin.androidtv.ui.startup.fragment.StartupToolbarFragment
import org.jellyfin.androidtv.util.applyTheme
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import timber.log.Timber
import java.util.UUID

class StartupActivity : FragmentActivity() {
	companion object {
		const val EXTRA_ITEM_ID = "ItemId"
		const val EXTRA_ITEM_IS_USER_VIEW = "ItemIsUserView"
		const val EXTRA_HIDE_SPLASH = "HideSplash"
	}

	private val startupViewModel: StartupViewModel by viewModel()
	private val api: ApiClient by inject()
	private val mediaManager: MediaManager by inject()
	private val sessionRepository: SessionRepository by inject()
	private val userRepository: UserRepository by inject()
	private val navigationRepository: NavigationRepository by inject()
	private val itemLauncher: ItemLauncher by inject()

	private lateinit var binding: ActivityStartupBinding

	private val networkPermissionsRequester = registerForActivityResult(
		ActivityResultContracts.RequestMultiplePermissions()
	) { grants ->
		val anyRejected = grants.any { !it.value }

		if (anyRejected) {
			// Permission denied, exit the app.
			Toast.makeText(this, R.string.no_network_permissions, Toast.LENGTH_LONG).show()
			finish()
		} else {
			onPermissionsGranted()
		}
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		applyTheme()

		super.onCreate(savedInstanceState)

		binding = ActivityStartupBinding.inflate(layoutInflater)
		binding.background.setContent { AppBackground() }
		binding.screensaver.isVisible = false
		setContentView(binding.root)

		if (!intent.getBooleanExtra(EXTRA_HIDE_SPLASH, false)) {
			showSplash()
			prepararApertura()
		}

		// Ensure basic permissions
		networkPermissionsRequester.launch(arrayOf(Manifest.permission.INTERNET, Manifest.permission.ACCESS_NETWORK_STATE))
	}

	override fun onResume() {
		super.onResume()

		applyTheme()
	}

	private fun onPermissionsGranted() = sessionRepository.state
		.flowWithLifecycle(lifecycle, Lifecycle.State.RESUMED)
		.filter { it == SessionRepositoryState.READY }
		.map { sessionRepository.currentSession.value }
		.distinctUntilChanged()
		.onEach { session ->
			if (session != null) {
				Timber.i("Found a session in the session repository, waiting for the currentUser in the application class.")

				showSplash()

				val currentUser = userRepository.currentUser.first { it != null }
				Timber.i("CurrentUser changed to ${currentUser?.id} while waiting for startup.")

				lifecycleScope.launch {
					openNextActivity()
				}
			} else {
				// Clear audio queue in case left over from last run
				mediaManager.clearAudioQueue()

				val server = startupViewModel.getLastServer()
				if (server != null) showServer(server.id)
				else showServerSelection()
			}
		}.launchIn(lifecycleScope)

	private suspend fun openNextActivity() {
		val itemId = when {
			intent.action == Intent.ACTION_VIEW && intent.data != null -> intent.data.toString()
			else -> intent.getStringExtra(EXTRA_ITEM_ID)
		}?.toUUIDOrNull()
		val itemIsUserView = intent.getBooleanExtra(EXTRA_ITEM_IS_USER_VIEW, false)

		Timber.i("Determining next activity (action=${intent.action}, itemId=$itemId, itemIsUserView=$itemIsUserView)")

		// Start session
		(application as? JellyfinApplication)?.onSessionStart()

		// Create destination
		val destination = when {
			// Search is requested
			intent.action === Intent.ACTION_SEARCH -> Destinations.search(
				query = intent.getStringExtra(SearchManager.QUERY)
			)
			// User view item is requested
			itemId != null && itemIsUserView -> runCatching {
				val item = withContext(Dispatchers.IO) {
					api.userLibraryApi.getItem(itemId = itemId).content
				}
				itemLauncher.getUserViewDestination(item)
			}.onFailure { throwable ->
				Timber.w(throwable, "Failed to retrieve item $itemId from server.")
			}.getOrNull()
			// Other item is requested
			itemId != null -> Destinations.itemDetails(itemId)
			// No destination requested, use default
			else -> null
		}

		navigationRepository.reset(destination, true)

		// **La apertura se espera aquí y en ningún otro sitio.** Es el único
		// punto por el que se sale del arranque, así que es donde la marca del
		// ISP tiene su turno — y donde se garantiza que termina **antes** de
		// los perfiles, nunca encima. `espera()` trae su propio tope: una
		// apertura que no cerrase no puede colgar la caja.
		ProgresoDeApertura.espera()

		val intent = Intent(this, MainActivity::class.java)
		// Clear navigation history
		intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_TASK_ON_HOME)
		Timber.i("Opening next activity $intent")
		startActivity(intent)
		finishAfterTransition()
	}

	// Fragment switching
	private fun showSplash() {
		// Prevent progress bar flashing
		if (supportFragmentManager.findFragmentById(R.id.content_view) is SplashFragment) return

		supportFragmentManager.commit {
			replace<SplashFragment>(R.id.content_view)
		}
	}

	private fun showServer(id: UUID) = supportFragmentManager.commit {
		replace<StartupToolbarFragment>(R.id.content_view)
		add<ServerFragment>(
			R.id.content_view, null, bundleOf(
				ServerFragment.ARG_SERVER_ID to id.toString()
			)
		)
	}

	private fun showServerSelection() = supportFragmentManager.commit {
		replace<StartupToolbarFragment>(R.id.content_view)
		add<SelectServerFragment>(R.id.content_view)
	}

	/**
	 * Cualquier tecla salta la apertura.
	 *
	 * Va aquí y no en un `onKeyDown` de la pantalla porque la apertura se pinta
	 * en un fragmento de Compose sin foco: con el mando en la mano, las teclas
	 * no llegan a nadie más.
	 *
	 * **Y va en `onUserInteraction` y no en `dispatchKeyEvent`**, que fue lo
	 * primero que se escribió: `ComponentActivity.dispatchKeyEvent` está
	 * anotado `@RestrictTo` en androidx.core, así que sobrescribirlo deja tres
	 * errores de Android Lint —vistos en el CI, no leídos—. `Activity` llama a
	 * esto al principio de `dispatchKeyEvent`, antes de repartir nada, así que
	 * se entera de lo mismo; y como no devuelve nada, **no puede comerse la
	 * pulsación** que el abonado quería dar, que era la otra condición.
	 */
	override fun onUserInteraction() {
		super.onUserInteraction()
		ProgresoDeApertura.saltar()
	}

	/**
	 * Resuelve qué apertura toca, sin bloquear el arranque.
	 *
	 * Dos caminos, y el segundo es la decisión de Edgar del 28-dic:
	 *
	 * - **lo guardado manda y no espera a la red.** Si esta caja ya vio la
	 *   marca de su site, se usa tal cual. Es lo que hace que la apertura
	 *   funcione en un arranque sin internet, que no es un caso raro;
	 * - **en la primera apertura se pregunta al registro por la IP pública**,
	 *   con una espera corta, mientras se ve el logo de Palomera. Antes la
	 *   regla era «neutra la primera vez»; ahora se intenta, y si el registro
	 *   no contesta o no reconoce la red, se sigue con Palomera y lo
	 *   descargado sirve para la próxima.
	 *
	 * Nada de esto puede trabar el arranque: todo va en una corrutina aparte y
	 * cualquier fallo deja la apertura en el logo de siempre.
	 */
	private fun prepararApertura() {
		// Primero se cierra la puerta y después se averigua qué enseñar: al
		// revés hay una carrera que se salta la apertura entera.
		//
		// **Y se mira el disco aquí, antes de pintar nada.** Saber si esta caja
		// ya tiene la marca de su ISP es lo único que evita el parpadeo de
		// Palomera: si se averiguara dentro de la corrutina llegaría tarde, que
		// es lo que pasaba —medido el 28-dic en la Skyworth, 308 ms de logo
		// nuestro antes del suyo—. Es un `listFiles` sobre un directorio con
		// tres archivos; lo que tardaba era leer la sesión para saber el host.
		ProgresoDeApertura.prepara(hayMarcaGuardada = CacheDeApertura(this).hayAlguno())

		// **Un 403 corta la apertura.** A un abonado al que le han cortado el
		// servicio no se le hacen esperar dos segundos y medio de marca del
		// proveedor para decirle que está suspendido: está mirando la tele sin
		// saber por qué no entra.
		lifecycleScope.launch {
			sessionRepository.ultimoFallo.first { it == SessionFailure.SUSPENDED }
			ProgresoDeApertura.cortaPorSuspension()
		}
		resolverLaMarca()
	}

	private fun resolverLaMarca() = lifecycleScope.launch {
		runCatching {
			val cache = CacheDeApertura(this@StartupActivity)
			val registro = RegistryRepository(this@StartupActivity)

			val host = withContext(Dispatchers.IO) {
				startupViewModel.getLastServer()?.address?.let { runCatching { URI(it).host }.getOrNull() }
			}
			// **La autorización guardada no sabe de marca**: medido el 29-dic,
			// `registro-<host>.json` sólo lleva `authorized`, `site` y `until`,
			// porque la marca que resolvió la consulta por IP nunca pasó por
			// ahí. Leerla de ahí era leer siempre `null`, y de ahí el logo sin
			// animación. Lo que manda es la ficha que se guardó con el PNG.
			val enDisco = host?.let { withContext(Dispatchers.IO) { cache.marcaDe(it) } }
			// Se busca **por host y no por URL**: la marca que resolvió el
			// selector por IP no quedó guardada en ninguna caché, así que la
			// URL puede no saberse aunque el PNG esté en el disco.
			val yaEnLaCaja = host?.let { withContext(Dispatchers.IO) { cache.guardadoDe(it) } }

			// **El trabajo va por su cuenta y el plazo sólo mira si llega.**
			// Arreglo del 28-dic: antes todo esto iba *dentro* del
			// `withTimeoutOrNull`, y como la petición es `HttpURLConnection`
			// bloqueante, el plazo no podía cancelarla. Se esperaba la red
			// entera —2 940 ms medidos en la caja— y encima se tiraba el
			// resultado, porque al volver ya había vencido. Y la descarga
			// moría con el bloque, así que no quedaba nada en disco y el
			// arranque siguiente repetía lo mismo: la marca no habría salido
			// nunca. Ver [marcaSiLlegaATiempo].
			//
			// El ámbito es el del proceso a propósito: esta actividad se
			// destruye un par de segundos después de navegar, y con ella se
			// llevaría la descarga por delante otra vez.
			val trabajo = AperturaEnSegundoPlano.resuelve {
				val direccion = DevOptions(this@StartupActivity).registryUrlOverride
					?: BuildConfig.REGISTRY_URL.takeIf { it.isNotBlank() }
				val r = registro.proveedor(direccion)
				val porIp = (r as? RespuestaProveedor.Encontrado)?.proveedor ?: return@resuelve null
				val marca = porIp.brand ?: return@resuelve null
				val url = marca.logoAperturaUrl ?: return@resuelve null
				val clave = runCatching { URI(porIp.serverUrl).host }.getOrNull() ?: return@resuelve null
				withContext(Dispatchers.IO) {
					cache.asegura(clave, url)
					// El símbolo y el nombre son opcionales y van detrás del
					// logo a propósito: lo que no llegue deja el efecto
					// aplicándose al logo entero, que se ve peor que lo pedido
					// y muchísimo mejor que no verse.
					cache.asegura(clave, marca.simboloAperturaUrl, CacheDeApertura.Pieza.SIMBOLO)
					cache.asegura(clave, marca.nombreAperturaUrl, CacheDeApertura.Pieza.NOMBRE)
					// **Y cómo animarlo, que es la otra mitad.** Sin esta línea
					// el arranque siguiente —que es el que de verdad usa lo
					// guardado— dibuja el logo plano. Ver [MarcaEnDisco].
					cache.guardaLaMarca(clave, MarcaEnDisco(marca.animacion, marca.accent))
				}
				cache.guardadoDe(clave)?.let { Triple(clave, it, MarcaEnDisco(marca.animacion, marca.accent)) }
			}
			// **Lo guardado manda y no espera a la red**, que es lo que hace
			// que la apertura funcione en un arranque sin internet — y eso no
			// es un caso raro: es el de una caja encendida antes que su router.
			//
			// Pero se pregunta igual, **sin esperar**: es lo que
			// `REGISTRY_SCHEMA.md` promete —«en segundo plano pregunta al
			// registro si cambió y se descarga lo nuevo para el siguiente
			// arranque»— y hasta el 29-dic no lo hacía nadie, porque este
			// `return` se iba antes. Medido ese día en la caja: tenía los tres
			// PNG de la vez anterior y **ninguna ficha**, así que el logo salía
			// quieto y habría salido quieto para siempre. `asegura` no vuelve a
			// bajar lo que ya está, así que esto cuesta una consulta.
			if (yaEnLaCaja != null) {
				empezarApertura(host, yaEnLaCaja, enDisco, cache)
				return@runCatching
			}

			val listo = marcaSiLlegaATiempo(LiveTuning.APERTURA_ESPERA_REGISTRO_MS, trabajo)

			if (listo == null) empezarApertura(null, null, null, cache)
			else empezarApertura(listo.first, listo.second, listo.third, cache)
		}.onFailure {
			Timber.w(it, "No se pudo preparar la apertura; se sigue con la de siempre")
			empezarApertura(null, null, null, CacheDeApertura(this@StartupActivity))
		}
	}

	private suspend fun empezarApertura(
		host: String?,
		logo: File?,
		marca: MarcaEnDisco?,
		cache: CacheDeApertura,
	) {
		val simbolo = host?.let { withContext(Dispatchers.IO) { cache.guardadoDe(it, CacheDeApertura.Pieza.SIMBOLO) } }
		val nombre = host?.let { withContext(Dispatchers.IO) { cache.guardadoDe(it, CacheDeApertura.Pieza.NOMBRE) } }
		ProgresoDeApertura.empieza(
			plan = aperturaQueToca(hayLogoDelIsp = logo != null, suspendido = false),
			logo = logo,
			efecto = marca?.efecto ?: EfectoDeApertura.NINGUNA,
			simbolo = simbolo,
			nombre = nombre,
			acento = marca?.acento ?: ACENTO_NEUTRO,
		)
	}

	override fun onNewIntent(intent: Intent) {
		super.onNewIntent(intent)
		setIntent(intent)
	}
}
