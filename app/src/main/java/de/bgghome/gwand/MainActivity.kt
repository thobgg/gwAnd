package de.bgghome.gwand

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import de.bgghome.gwand.ui.GwRoot
import de.bgghome.gwand.ui.GwViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: GwViewModel by viewModels {
        viewModelFactory { initializer { GwViewModel((application as GwApp).plattform) } }
    }

    private val erlaubnis = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    private val qrScan = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringExtra(QrScanActivity.ERGEBNIS)?.let(viewModel::verbindenLink)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        (application as GwApp).berechtigungAnfragen = {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                erlaubnis.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        (application as GwApp).qrStarten = { qrScan.launch(Intent(this, QrScanActivity::class.java)) }
        de.bgghome.webtrees.nativ.Sprache.anwenden()
        enableEdgeToEdge()
        // Handy quer (wie im Hauptbildschirm: Hoehe unter 480 dp): Statusleiste ausblenden, ein Wisch vom Rand holt sie
        // kurz zurueck (Immersive Mode nach den Android-Richtlinien). Die Activity entsteht beim Drehen neu.
        val steuerung = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
        if (resources.configuration.screenHeightDp < 480) {
            steuerung.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            steuerung.hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        } else {
            steuerung.show(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        }
        if (savedInstanceState == null) { geteilterText(intent); anmeldeRuecksprung(intent) }
        setContent { de.bgghome.webtrees.nativ.Sprache.Umgebung { GwRoot(viewModel) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        geteilterText(intent)
        anmeldeRuecksprung(intent)
    }

    /** App Links auf gwand.bgg-home.de: Ruecksprung der Anmeldung (/oidc/complete) oder Verbinden per QR-Code (/connect). */
    private fun anmeldeRuecksprung(intent: Intent?) {
        val daten = intent?.data ?: return
        if (intent.action != Intent.ACTION_VIEW || daten.host !in GwViewModel.APP_HOSTS) return
        // QR-Code aus Gramps Desktop (api4gramps-desktop): gwand.bgg-home.de/connect#url=…&code=…
        if (daten.path?.startsWith("/connect") == true) viewModel.verbindenLink(daten.toString())
        else viewModel.oidcAppRuecksprung(daten.toString())
        // Nicht noch einmal auswerten (z. B. nach dem Drehen)
        intent.data = null
        intent.action = null
    }

    /** Text aus dem Teilen-Menue einer anderen App: ein Link auf eine Person des eigenen Servers oeffnet ihr Profil. */
    private fun geteilterText(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND || intent.type != "text/plain") return
        viewModel.linkOeffnen(intent.getStringExtra(Intent.EXTRA_TEXT))
        intent.removeExtra(Intent.EXTRA_TEXT)
        intent.action = null
    }

}
