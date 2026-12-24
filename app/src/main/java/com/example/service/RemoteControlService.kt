package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.OidoBtApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class RemoteControlService : Service() {

    private var webSocket: WebSocket? = null
    private val client = OkHttpClient.Builder()
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val serviceScope = CoroutineScope(Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        crearCanal()
        startForeground(1001, construirNotificacion("android conectada al control remoto"))
        conectarWebSocket()
    }

    private fun conectarWebSocket() {
        // ⚠️ REEMPLAZA ESTA IP POR LA TUYA (la que obtuviste con ipconfig)
        val request = Request.Builder()
            .url("wss://servidor-androidd.onrender.com")
            .build()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                actualizarNotificacion("android: conectada")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val json = JSONObject(text)
                val accion = json.optString("accion")

                when (accion) {
                    "PRENDER" -> encenderApp()
                    "APAGAR" -> apagarApp()
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                actualizarNotificacion("android: sin conexión, reintentando...")
                webSocket?.cancel()
                android.os.Handler(mainLooper).postDelayed({
                    conectarWebSocket()
                }, 5000)
            }
        })
    }

    private fun encenderApp() {
        serviceScope.launch {
            val app = application as OidoBtApplication
            app.container.preferencesRepository.setServiceEnabled(true)
            OidoBtKeepAliveService.sync(applicationContext, true)
        }
        actualizarNotificacion("android: ENCENDIDA")

        // Traer la app al frente (opcional)
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(intent)
    }

    private fun apagarApp() {
        serviceScope.launch {
            val app = application as OidoBtApplication
            app.container.preferencesRepository.setServiceEnabled(false)
            OidoBtKeepAliveService.sync(applicationContext, false)
        }
        actualizarNotificacion("android: APAGADA (en espera de orden)")
    }

    private fun crearCanal() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "android_control",
                "Control remoto android",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun construirNotificacion(texto: String): Notification {
        return NotificationCompat.Builder(this, "android_control")
            .setContentTitle("android")
            .setContentText("")
            .setSmallIcon(android.R.drawable.sym_def_app_icon)
            .setOngoing(true)
            .build()
    }

    private fun actualizarNotificacion(texto: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(1001, construirNotificacion(texto))
    }

    override fun onDestroy() {
        webSocket?.close(1000, "Servicio detenido")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
