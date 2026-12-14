package com.nezyops.bar.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.IBinder
import com.nezyops.bar.core.errors.BARLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class ShellResult(
    val exitCode: Int,
    val output: String
) {
    val success: Boolean get() = exitCode == 0
}

/** Runs one shell command through Shizuku. Implementations must fail honestly, never fake output. */
interface ShellExecutor {
    suspend fun exec(command: String): ShellResult
    fun close() {}
}

/**
 * Real executor: binds BAR's [ShellUserService] through Shizuku and calls it over Binder.
 * The service process lives in the Shizuku `app_process` (shell uid) — that is the whole point
 * of Shizuku, and also why commands are whitelisted by the caller.
 *
 * If binding fails/times out (server down, permission revoked, 32-bit app_process issue on the
 * device, …) this returns exitCode -1 with the reason instead of pretending success.
 */
class ShizukuShellExecutor(
    context: Context,
    private val shizukuManager: ShizukuManager
) : ShellExecutor {

    private val appContext = context.applicationContext

    @Volatile
    private var service: IShellService? = null

    private val userServiceArgs = Shizuku.UserServiceArgs(
        ComponentName(appContext, ShellUserService::class.java)
    )
        .daemon(false)
        .processNameSuffix("shell")
        .debuggable(false)
        .tag("bar-shell")
        .version(SERVICE_VERSION)

    private var connection: ServiceConnection? = null

    private suspend fun bindAndAwait(timeoutMs: Long = 5_000L): IShellService? {
        service?.let { return it }
        return withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val conn = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                        val bound = binder?.let { IShellService.Stub.asInterface(it) }
                        service = bound
                        if (cont.isActive) {
                            if (bound != null) {
                                cont.resume(bound)
                            } else {
                                cont.resumeWithException(IllegalStateException("Shizuku user service binder was null"))
                            }
                        }
                    }

                    override fun onServiceDisconnected(name: ComponentName?) {
                        service = null
                    }
                }
                connection = conn
                try {
                    Shizuku.bindUserService(userServiceArgs, conn)
                } catch (t: Throwable) {
                    if (cont.isActive) cont.resumeWithException(t)
                }
                cont.invokeOnCancellation {
                    try {
                        Shizuku.unbindUserService(userServiceArgs, conn, false)
                    } catch (_: Throwable) {
                    }
                    if (connection === conn) connection = null
                }
            }
        }
    }

    override suspend fun exec(command: String): ShellResult = withContext(Dispatchers.IO) {
        val state = shizukuManager.refresh()
        if (!state.binderAlive) {
            return@withContext ShellResult(-1, "shizuku_server_not_running")
        }
        if (state.permissionState != ShizukuPermissionState.GRANTED) {
            return@withContext ShellResult(-1, "shizuku_permission_not_granted")
        }

        val bound = try {
            bindAndAwait()
        } catch (t: Throwable) {
            BARLog.e("Binding Shizuku shell user-service failed", t)
            null
        } ?: return@withContext ShellResult(-1, "shizuku_user_service_bind_failed")

        try {
            val raw = bound.exec(command)
            parseShellOutput(raw)
        } catch (t: Throwable) {
            // Binder died mid-call: drop the cached service so the next attempt rebinds.
            service = null
            BARLog.e("Shizuku shell exec failed", t)
            ShellResult(-1, "shizuku_exec_failed: ${t.javaClass.simpleName}")
        }
    }

    override fun close() {
        val conn = connection ?: return
        connection = null
        service = null
        try {
            Shizuku.unbindUserService(userServiceArgs, conn, false)
        } catch (_: Throwable) {
        }
    }

    companion object {
        const val SERVICE_VERSION = 1

        /** Pure + unit-tested: "0\nsomething" -> ShellResult(0, "something"). */
        fun parseShellOutput(raw: String): ShellResult {
            val newline = raw.indexOf('\n')
            val firstLine = if (newline >= 0) raw.substring(0, newline).trim() else raw.trim()
            val rest = if (newline >= 0) raw.substring(newline + 1) else ""
            val code = firstLine.toIntOrNull() ?: -1
            return ShellResult(code, rest.trim())
        }
    }
}
