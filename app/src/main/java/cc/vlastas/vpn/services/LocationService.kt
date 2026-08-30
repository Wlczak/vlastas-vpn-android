package cc.vlastas.vpn.services

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder

class LocationService : Service(){
    private val binder = LocalBinder()
    override fun onBind(intent: Intent?): IBinder = binder
    inner class LocalBinder : Binder() {
        fun getService(): LocationService = this@LocationService
    }


}