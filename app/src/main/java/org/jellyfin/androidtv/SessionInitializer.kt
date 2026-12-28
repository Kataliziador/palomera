package org.jellyfin.androidtv

import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.startup.AppInitializer
import androidx.startup.Initializer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.auth.model.seReintentaLaSesion
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.di.KoinInitializer
import timber.log.Timber

@Suppress("unused")
class SessionInitializer : Initializer<Unit> {
	override fun create(context: Context) {
		val koin = AppInitializer.getInstance(context)
			.initializeComponent(KoinInitializer::class.java)
			.koin

		val sesiones = koin.get<SessionRepository>()

		// Restore system session
		ProcessLifecycleOwner.get().lifecycleScope.launch(Dispatchers.IO) {
			sesiones.restoreSession(destroyOnly = false)
		}

		// **Y se vuelve a intentar cada vez que la app pasa al frente**, si la
		// anterior se la tumbó el servidor. Medido el 28-dic en la Skyworth:
		// Android levantó este proceso **para un broadcast** de WorkManager a
		// las 10:57:56, con la caja recién reiniciada y el contrato suspendido;
		// la restauración de arriba cayó justo ahí, Jellyfin la rechazó y la
		// app se quedó sin sesión y sin pantalla abierta. El contrato se
		// reactivó a las 11:00:04 y no pasó nada, porque esa línea de arriba es
		// el **único** sitio que restaura y el proceso seguía vivo. El abonado
		// abrió la app a las 11:02 y se encontró la lista de cuentas.
		//
		// Qué se reintenta y qué no lo decide [seReintentaLaSesion], que tiene
		// pruebas: reintentar de más le reabriría la sesión a quien acaba de
		// cerrarla.
		//
		// **Esto no cubre la suspensión con la app delante**: ahí no hay paso al
		// frente que observar, y de eso se encarga la vigilancia del contrato.
		ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
			override fun onStart(owner: LifecycleOwner) {
				val motivo = sesiones.ultimoFallo.value
				if (!seReintentaLaSesion(sesiones.currentSession.value != null, motivo)) return
				Timber.i("Reintentando la sesión al volver al frente (motivo anterior: $motivo)")
				owner.lifecycleScope.launch(Dispatchers.IO) {
					sesiones.restoreSession(destroyOnly = false)
				}
			}
		})
	}

	override fun dependencies() = listOf(KoinInitializer::class.java)
}
