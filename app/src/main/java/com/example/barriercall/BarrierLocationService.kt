package com.example.barriercall

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.concurrent.ConcurrentHashMap

/**
 * Фоновая служба: отслеживает GPS и при подходе к шлагбауму
 * (в пределах triggerMeters) выжидает delaySeconds и звонит.
 * Работает как Foreground Service — с постоянным уведомлением.
 */
class BarrierLocationService : Service(), LocationListener {

    private val handler = Handler(Looper.getMainLooper())
    // потокобезопасные множества (GPS и сеть приходят из разных потоков)
    private val triggered = ConcurrentHashMap.newKeySet<Long>()
    private val countdownPending = ConcurrentHashMap.newKeySet<Long>()

    private val lm by lazy { getSystemService(Context.LOCATION_SERVICE) as LocationManager }
    private val barriers: List<Barrier> get() = BarrierStore.load(this)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForegroundAndNotify()
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            try {
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5_000L, 5f, this)
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 5_000L, 5f, this)
            } catch (e: Exception) {
                Log.w("Barrier", "location updates failed", e)
            }
            // сразу обработать текущую позицию
            for (p in listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)) {
                try {
                    val l = lm.getLastKnownLocation(p) ?: continue
                    onLocationChanged(l)
                } catch (e: Exception) { }
            }
        }
        return START_STICKY
    }

    private fun startForegroundAndNotify() {
        val cm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (cm.getNotificationChannel(CHAN) == null) {
            cm.createNotificationChannel(
                NotificationChannel(CHAN, "Отслеживание шлагбаумов", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notif = androidx.core.app.NotificationCompat.Builder(this, CHAN)
            .setContentTitle("Шлагбаум")
            .setContentText("Отслеживание приближения к шлагбаумам")
            .setSmallIcon(R.drawable.ic_barrier)
            .setOngoing(true)
            .build()
        try {
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                val type = android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                startForeground(NOTIF_ID, notif, type)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        } catch (e: Exception) {
            Log.w("Barrier", "startForeground failed", e)
        }
    }

    override fun onLocationChanged(location: Location) {
        try {
            handleLocation(location)
        } catch (e: Exception) {
            // никогда не даём ошибке убить службу — иначе крашится цикл
            Log.w("Barrier", "location handling failed", e)
        }
    }

    private fun handleLocation(location: Location) {
        val list = barriers
        for (b in list) {
            if (!b.autoEnabled || !b.hasCoords()) continue
            val dist = distanceMeters(
                location.latitude, location.longitude, b.lat, b.lng
            )
            if (dist > b.triggerMeters + EXIT_MARGIN) {
                triggered.remove(b.id)      // покинул зону — снова можно сработать
                countdownPending.remove(b.id)
                continue
            }
            if (triggered.contains(b.id) || countdownPending.contains(b.id)) continue
            if (dist <= b.triggerMeters) {
                countdownPending.add(b.id)
                Log.d("Barrier", "Приблизился к ${b.name}: ${dist.toInt()} м, задержка ${b.delaySeconds}с")
                handler.postDelayed({
                    countdownPending.remove(b.id)
                    // берём актуальную копию шлагбаума (номер мог измениться)
                    val cur = BarrierStore.load(this).firstOrNull { it.id == b.id } ?: return@postDelayed
                    // если за время задержки отошёл от шлагбаума — не звоним
                    try {
                        val l = lastKnownLocation()
                        if (l != null) {
                            val d = distanceMeters(l.latitude, l.longitude, cur.lat, cur.lng)
                            if (d > cur.triggerMeters) {
                                Log.d("Barrier", "Ушёл во время задержки (${d.toInt()} м) — без звонка")
                                return@postDelayed
                            }
                        }
                    } catch (e: Exception) { }
                    triggered.add(cur.id)
                    callBarrier(cur)
                }, b.delaySeconds * 1000L)
            }
        }
    }

    private fun callBarrier(b: Barrier) {
        val telUri = Uri.parse("tel:" + b.dialable())
        // 1. Прямой вызов через TelecomManager — работает даже из фона
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            try {
                val tm = getSystemService(Context.TELECOM_SERVICE) as android.telecom.TelecomManager
                if (android.os.Build.VERSION.SDK_INT >= 23) {
                    tm.placeCall(telUri, android.os.Bundle.EMPTY_BUNDLE)
                    return
                }
            } catch (e: Exception) {
                Log.w("Barrier", "placeCall failed", e)
            }
            // 2. ACTION_CALL (как активность) — с NEW_TASK, т.к. мы не Activity
            try {
                startActivity(
                    Intent(Intent.ACTION_CALL, telUri)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                return
            } catch (e: Exception) {
                Log.w("Barrier", "ACTION_CALL failed", e)
            }
        }
        // 3. Резерв: открыть номер в звонилке
        try {
            startActivity(
                Intent(Intent.ACTION_DIAL, telUri)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            Log.w("Barrier", "ACTION_DIAL failed", e)
        }
    }

    private fun lastKnownLocation(): Location? {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) return null
        var best: Location? = null
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            try {
                val l = lm.getLastKnownLocation(p) ?: continue
                if (best == null || l.accuracy < best.accuracy) best = l
            } catch (e: Exception) { }
        }
        return best
    }

    /** Расстояние по формуле гаверсинусов, метры */
    private fun distanceMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
                Math.sin(dLng / 2) * Math.sin(dLng / 2)
        return r * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
    }

    override fun onBind(intent: Intent?) = null

    override fun onProviderDisabled(p: String) {}
    override fun onProviderEnabled(p: String) {}

    companion object {
        const val ACTION_STOP = "stop"
        const val NOTIF_ID = 1
        const val CHAN = "barrier_auto"
        const val EXIT_MARGIN = 40  // метры после выхода из зоны
        fun start(ctx: Context) {
            val i = Intent(ctx, BarrierLocationService::class.java)
            if (android.os.Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i)
            else ctx.startService(i)
        }
        fun stop(ctx: Context) {
            ctx.startService(
                Intent(ctx, BarrierLocationService::class.java).apply { action = ACTION_STOP }
            )
        }
    }
}
