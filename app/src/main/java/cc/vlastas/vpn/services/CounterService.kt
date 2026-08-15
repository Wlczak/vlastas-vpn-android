package cc.vlastas.vpn.services

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder

class CounterService : Service() {

    private var count = 0

    // This inner class is the bridge: it gives callers
    // a direct reference to the service instance itself
    inner class LocalBinder : Binder() {
        fun getService(): CounterService = this@CounterService
    }

    private val binder = LocalBinder()

    override fun onBind(intent: Intent?): IBinder = binder

    fun increment(): Int {
        count++
        return count
    }

    fun getCount(): Int = count
}