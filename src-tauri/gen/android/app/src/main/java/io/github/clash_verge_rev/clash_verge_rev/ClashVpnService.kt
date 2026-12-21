package io.github.clash_verge_rev.clash_verge_rev

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.Log
import android.widget.Toast
import lib.Lib
import java.io.File

/**
 * Owns the TUN interface and displays an ongoing status bar notification while VPN is active.
 *
 * The mihomo core runs inside the app through the gomobile bindings and is handed the detached
 * TUN file descriptor, so it does the actual packet handling; this service establishes the
 * interface, excludes our own package to prevent routing loops, and keeps the foreground service
 * alive.
 */
class ClashVpnService : VpnService() {
    companion object {
        private const val TAG = "ClashVpnService"

        const val ACTION_START = "io.github.clash_verge_rev.clash_verge_rev.action.START_VPN"
        const val ACTION_STOP = "io.github.clash_verge_rev.clash_verge_rev.action.STOP_VPN"

        /** Absolute path of the runtime config the core should be started with. */
        const val EXTRA_CONFIG_PATH = "config_path"

        /** The runtime config carries `file-descriptor: 0`; the real fd replaces it here. */
        private const val FD_PLACEHOLDER = "file-descriptor: 0"

        const val TUN_ADDRESS = "172.19.0.1"
        const val TUN_PREFIX_LENGTH = 30
        const val DNS_ADDRESS = "172.19.0.2"
        const val MTU = 9000

        const val NOTIFICATION_ID = 1001
        private const val NOTIFICATION_CHANNEL = "clash-verge-vpn-status"
        private const val REQ_OPEN_APP = 2001
        private const val REQ_STOP_VPN = 2002

        @Volatile
        var isRunning: Boolean = false
            private set

        private val mainHandler = Handler(Looper.getMainLooper())

        fun markStopped() {
            isRunning = false
        }

        fun clearNotificationAndNotifyStopped(context: Context) {
            try {
                val manager = context.getSystemService(NotificationManager::class.java)
                manager?.cancel(NOTIFICATION_ID)
            } catch (error: Exception) {
                Log.w(TAG, "failed to cancel VPN notification: ${error.message}")
            }
            showToast(context, "代理已关闭")
        }

        private fun showToast(context: Context, message: String) {
            val appCtx = context.applicationContext
            mainHandler.post {
                Toast.makeText(appCtx, message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private var tun: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopVpnSession(restartNonTunCore = true)
            return START_NOT_STICKY
        }

        val configPath = intent?.getStringExtra(EXTRA_CONFIG_PATH)
        if (configPath.isNullOrEmpty()) {
            Log.e(TAG, "start without a config path")
            stopSelf()
            return START_NOT_STICKY
        }

        val wasAlreadyRunning = isRunning
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        ClashCoreExecutor.executor.execute {
            try {
                // Stop any running core instance first so the previous TUN fd (if any) is closed cleanly.
                try {
                    Lib.stopService()
                } catch (error: Exception) {
                    Log.w(TAG, "ignoring stopService before restart: ${error.message}")
                }
                tun?.close()
                tun = null

                val descriptor = establishTun()
                if (descriptor == null) {
                    Log.e(TAG, "failed to establish the tun interface")
                    isRunning = false
                    stopForegroundAndCancelNotification()
                    stopSelf()
                    return@execute
                }

                val fd = descriptor.detachFd()
                // Ownership of the fd transfers to mihomo's sing-tun listener.
                tun = null

                val sourceFile = File(configPath)
                val homeDir = sourceFile.parentFile?.absolutePath ?: filesDir.absolutePath
                val patched = patchConfigWithFd(configPath, fd)

                Lib.setHomeDir(homeDir)
                Lib.setEmbedMode(true)
                Lib.startService(patched)
                isRunning = true
                // Refresh notification after core starts to ensure visibility once permission is active.
                getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, buildNotification())
                if (!wasAlreadyRunning) {
                    showToast(this, "代理已开启")
                }
                Log.i(TAG, "mihomo VPN started with tun fd=$fd")
            } catch (error: Exception) {
                Log.e(TAG, "failed to start the mihomo VPN core", error)
                isRunning = false
                tun?.close()
                tun = null
                stopForegroundAndCancelNotification()
                stopSelf()
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        stopVpnInternal(restartNonTunCore = false)
        getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        super.onDestroy()
    }

    override fun onRevoke() {
        stopVpnSession(restartNonTunCore = true)
        super.onRevoke()
    }

    private fun stopVpnSession(restartNonTunCore: Boolean) {
        val wasRunning = isRunning
        stopVpnInternal(restartNonTunCore)
        stopForegroundAndCancelNotification()
        if (wasRunning) {
            showToast(this, "代理已关闭")
        }
        stopSelf()
    }

    private fun stopVpnInternal(restartNonTunCore: Boolean) {
        val wasRunning = isRunning
        isRunning = false
        if (!wasRunning && tun == null) {
            return
        }
        ClashCoreExecutor.executor.execute {
            if (wasRunning) {
                try {
                    Lib.stopService()
                } catch (error: Exception) {
                    Log.e(TAG, "failed to stop the mihomo core", error)
                }
            }
            try {
                tun?.close()
            } catch (_: Exception) {
            }
            tun = null

            if (restartNonTunCore) {
                val nonTunPath = ClashCoreExecutor.lastNonTunConfigPath
                if (!nonTunPath.isNullOrEmpty() && File(nonTunPath).exists()) {
                    try {
                        val homeDir = File(nonTunPath).parentFile?.absolutePath ?: filesDir.absolutePath
                        Lib.setHomeDir(homeDir)
                        Lib.setEmbedMode(true)
                        Lib.startService(nonTunPath)
                        Log.i(TAG, "restarted non-TUN in-process mihomo core after VPN stop")
                    } catch (error: Exception) {
                        Log.w(TAG, "failed to restart non-TUN core after VPN stop: ${error.message}")
                    }
                }
            }
        }
    }

    private fun stopForegroundAndCancelNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL,
                "代理状态通知",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "显示 Clash Verge VPN 代理运行状态"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            manager?.createNotificationChannel(channel)
        }

        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(this, REQ_OPEN_APP, openIntent, pendingFlags)

        val stopIntent = Intent(this, ClashVpnService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(this, REQ_STOP_VPN, stopIntent, pendingFlags)

        val disconnectAction = Notification.Action.Builder(
            null,
            "断开",
            stopPendingIntent
        ).build()

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, NOTIFICATION_CHANNEL)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        builder
            .setSmallIcon(R.drawable.ic_stat_vpn)
            .setContentTitle("Clash Verge · 代理已开启")
            .setContentText("VPN 运行中，点击返回应用管理")
            .setContentIntent(openPendingIntent)
            .addAction(disconnectAction)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_SERVICE)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }

        return builder.build()
    }

    private fun establishTun(): ParcelFileDescriptor? {
        val builder = Builder()
        builder.setSession("Clash Verge")
        builder.setMtu(MTU)
        builder.addAddress(TUN_ADDRESS, TUN_PREFIX_LENGTH)
        builder.addRoute("0.0.0.0", 0)
        // Inside the tunnel, mihomo's tun.dns-hijack intercepts queries sent to this DNS server.
        builder.addDnsServer(DNS_ADDRESS)
        // Exclude our own package so mihomo's outbound proxy/DNS sockets bypass the TUN and never loop.
        try {
            builder.addDisallowedApplication(packageName)
        } catch (error: PackageManager.NameNotFoundException) {
            Log.w(TAG, "could not exclude own package from VPN: ${error.message}")
        }
        return builder.establish()
    }

    private fun patchConfigWithFd(configPath: String, fd: Int): String {
        val source = File(configPath)
        if (!source.exists()) {
            throw IllegalStateException("runtime config not found: $configPath")
        }
        val yaml = source.readText()
        if (!yaml.contains(FD_PLACEHOLDER)) {
            throw IllegalStateException("runtime config has no $FD_PLACEHOLDER placeholder")
        }
        val patched = yaml.replaceFirst(FD_PLACEHOLDER, "file-descriptor: $fd")
        val target = File(source.parentFile, "clash-verge-android.yaml")
        target.writeText(patched)
        return target.absolutePath
    }
}
