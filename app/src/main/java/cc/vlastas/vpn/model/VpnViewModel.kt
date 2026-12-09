package cc.vlastas.vpn.model

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class VpnViewModel(application: Application) : AndroidViewModel(application) {
    private val mutable = MutableStateFlow("Configure and sign in to a backend to get started")
    val state = mutable.asStateFlow()
}
