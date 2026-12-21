package io.github.clash_verge_rev.clash_verge_rev

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.util.Log
import androidx.activity.result.ActivityResult
import androidx.core.content.ContextCompat
import app.tauri.annotation.ActivityCallback
import app.tauri.annotation.Command
import app.tauri.annotation.InvokeArg
import app.tauri.annotation.TauriPlugin
import app.tauri.plugin.Invoke
import app.tauri.plugin.JSObject
import app.tauri.plugin.Plugin
import lib.Lib
import java.io.File
import java.util.concurrent.Executors

internal object ClashCoreExecutor {
    val executor = Executors.newSingleThreadExecutor()

    @Volatile
    var lastNonTunConfigPath: String? = null
}

@InvokeArg
class ConfigPathArgs {
    lateinit var configPath: String
}

@InvokeArg
class DestDirArgs {
    lateinit var destDir: String
}

/**
 * The Kotlin counterpart of the `clash-vpn` Rust plugin.
 *
 * Bridges both the in-process mihomo core (`startCore` / `stopCore`) and the Android VpnService
 * tunnel (`start` / `stop` / `isRunning`), plus runtime notification permission handling and
 * one-time extraction of bundled geo databases.
 */
@TauriPlugin
class ClashVpnPlugin(private val app: Activity) : Plugin(app) {
    companion object {
        private const val TAG = "ClashVpnPlugin"
        private val GEO_ASSETS = arrayOf("Country.mmdb", "geoip.dat", "geosite.dat")
    }

    private var pendingConfigPath: String? = null
    private var notificationPermissionRequested: Boolean = false

    @Command
    fun start(invoke: Invoke) {
        val args = try {
            invoke.parseArgs(ConfigPathArgs::class.java)
        } catch (error: Exception) {
            invoke.reject("invalid start arguments: ${error.message}")
            return
        }

        // Android 13+ requires runtime POST_NOTIFICATIONS permission for foreground VPN status
        // notifications to be visible. Request it once when starting VPN, and proceed regardless
        // of whether the user grants or denies it so VPN connectivity is never blocked.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                app,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            val wryActivity = app as? WryActivity
            if (!granted && !notificationPermissionRequested && wryActivity != null) {
                notificationPermissionRequested = true
                app.runOnUiThread {
                    wryActivity.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) { _ ->
                        app.runOnUiThread {
                            proceedWithVpnConsent(invoke, args.configPath)
                        }
                    }
                }
                return
            }
        }

        proceedWithVpnConsent(invoke, args.configPath)
    }

    private fun proceedWithVpnConsent(invoke: Invoke, configPath: String) {
        val consent = VpnService.prepare(app)
        if (consent != null) {
            pendingConfigPath = configPath
            startActivityForResult(invoke, consent, "onVpnConsentResult")
            return
        }
        launchService(invoke, configPath)
    }

    @Command
    fun stop(invoke: Invoke) {
        ClashCoreExecutor.executor.execute {
            try {
                ClashVpnService.markStopped()
                try {
                    Lib.stopService()
                } catch (error: Exception) {
                    Log.w(TAG, "ignoring stopService error during VPN stop: ${error.message}")
                }
                app.runOnUiThread {
                    try {
                        ClashVpnService.clearNotificationAndNotifyStopped(app)
                        app.stopService(Intent(app, ClashVpnService::class.java))
                    } catch (error: Exception) {
                        Log.w(TAG, "ignoring stopService intent error: ${error.message}")
                    }
                }
                invoke.resolve(JSObject().put("ok", true))
            } catch (error: Exception) {
                Log.e(TAG, "failed to stop VPN service", error)
                invoke.reject("failed to stop VPN service: ${error.message}")
            }
        }
    }

    @Command
    fun startCore(invoke: Invoke) {
        val args = try {
            invoke.parseArgs(ConfigPathArgs::class.java)
        } catch (error: Exception) {
            invoke.reject("invalid startCore arguments: ${error.message}")
            return
        }

        ClashCoreExecutor.executor.execute {
            try {
                val configFile = File(args.configPath)
                if (!configFile.exists()) {
                    invoke.reject("runtime config not found: ${args.configPath}")
                    return@execute
                }
                val homeDir = configFile.parentFile?.absolutePath ?: app.filesDir.absolutePath
                val nonTunCopy = File(homeDir, "clash-verge-nontun.yaml")
                configFile.copyTo(nonTunCopy, overwrite = true)
                ClashCoreExecutor.lastNonTunConfigPath = nonTunCopy.absolutePath
                Lib.setHomeDir(homeDir)
                Lib.setEmbedMode(true)
                Lib.startService(configFile.absolutePath)
                invoke.resolve(JSObject().put("ok", true))
            } catch (error: Exception) {
                Log.e(TAG, "failed to start in-process mihomo core", error)
                invoke.reject("failed to start in-process mihomo core: ${error.message}")
            }
        }
    }

    @Command
    fun stopCore(invoke: Invoke) {
        ClashCoreExecutor.executor.execute {
            try {
                Lib.stopService()
                invoke.resolve(JSObject().put("ok", true))
            } catch (error: Exception) {
                Log.e(TAG, "failed to stop in-process mihomo core", error)
                invoke.reject("failed to stop in-process mihomo core: ${error.message}")
            }
        }
    }

    @Command
    fun isRunning(invoke: Invoke) {
        invoke.resolve(JSObject().put("running", ClashVpnService.isRunning))
    }

    @Command
    fun extractGeoAssets(invoke: Invoke) {
        val args = try {
            invoke.parseArgs(DestDirArgs::class.java)
        } catch (error: Exception) {
            invoke.reject("invalid extractGeoAssets arguments: ${error.message}")
            return
        }

        ClashCoreExecutor.executor.execute {
            try {
                val destDir = File(args.destDir)
                if (!destDir.exists()) {
                    destDir.mkdirs()
                }
                val assetManager = app.assets
                val available = assetManager.list("geo")?.toSet() ?: emptySet()
                for (name in GEO_ASSETS) {
                    if (name !in available) continue
                    val target = File(destDir, name)
                    if (target.exists() && target.length() > 0L) continue
                    assetManager.open("geo/$name").use { input ->
                        target.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    Log.i(TAG, "extracted geo asset $name (${target.length()} bytes)")
                }
                invoke.resolve(JSObject().put("ok", true))
            } catch (error: Exception) {
                Log.e(TAG, "failed to extract geo assets", error)
                invoke.reject("failed to extract geo assets: ${error.message}")
            }
        }
    }

    @ActivityCallback
    fun onVpnConsentResult(invoke: Invoke, result: ActivityResult) {
        val configPath = pendingConfigPath
        pendingConfigPath = null
        if (result.resultCode == Activity.RESULT_OK && configPath != null) {
            launchService(invoke, configPath)
        } else {
            invoke.reject("the user denied the VPN permission")
        }
    }

    private fun launchService(invoke: Invoke, configPath: String) {
        try {
            val intent = Intent(app, ClashVpnService::class.java).apply {
                action = ClashVpnService.ACTION_START
                putExtra(ClashVpnService.EXTRA_CONFIG_PATH, configPath)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                app.startForegroundService(intent)
            } else {
                app.startService(intent)
            }
            invoke.resolve(JSObject().put("ok", true))
        } catch (error: Exception) {
            Log.e(TAG, "failed to start foreground VPN service", error)
            invoke.reject("failed to start foreground VPN service: ${error.message}")
        }
    }
}
