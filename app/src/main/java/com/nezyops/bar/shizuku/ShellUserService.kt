package com.nezyops.bar.shizuku

import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Runs inside the Shizuku-spawned `app_process` (shell uid), NOT inside BAR's own process.
 * Shizuku instantiates this class reflectively, so it must stay public with a no-arg constructor.
 *
 * It executes exactly the string it is handed. BAR never hands it user-typed input:
 * [StockStatusBarController] only sends three whitelisted `settings` templates
 * and validates every command before it reaches this service.
 *
 * Return format: first line = exit code, remaining lines = combined output.
 */
class ShellUserService : IShellService.Stub() {

    override fun exec(command: String): String {
        return try {
            val process = ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(true)
                .start()
            // Read before waitFor so a chatty command cannot block on a full pipe.
            val output = process.inputStream.bufferedReader().use { it.readText() }
            val finished = process.waitFor(10, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                "-1\ntimeout"
            } else {
                "${process.exitValue()}\n$output"
            }
        } catch (t: Throwable) {
            "-1\n${t.javaClass.simpleName}: ${t.message ?: "exec failed"}"
        }
    }

    override fun destroy() {
        exitProcess(0)
    }
}
