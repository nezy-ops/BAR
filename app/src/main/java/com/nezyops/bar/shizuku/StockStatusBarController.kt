package com.nezyops.bar.shizuku

import android.content.Context
import com.nezyops.bar.core.event.BAREvent
import com.nezyops.bar.core.event.BAREventBus
import com.nezyops.bar.core.event.BAREventType
import com.nezyops.bar.data.repo.BARRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

enum class StockBarState {
    UNKNOWN,
    SHOWN,
    HIDDEN_VERIFIED,
    /** Command ran but read-back did not confirm hiding. We never claim success here. */
    HIDING_UNVERIFIED,
    RESTORED_VERIFIED,
    UNSUPPORTED,
    FAILED
}

data class StockBarResult(
    val success: Boolean,
    val state: StockBarState,
    val message: String
)

/**
 * Pure policy_control logic: command templates, whitelist validation and parsing.
 * Everything here is unit-tested without Android or a device.
 */
object PolicyControl {

    const val KEY = "policy_control"
    const val HIDE_VALUE = "immersive.status=*"
    const val GET_COMMAND = "settings get global policy_control"
    const val DELETE_COMMAND = "settings delete global policy_control"
    const val HIDE_COMMAND = "settings put global policy_control immersive.status=*"

    private val SAFE_VALUE_REGEX = Regex("^[a-z0-9_.*=,:-]+$")
    private val PUT_REGEX = Regex("^settings put global policy_control ([a-z0-9_.*=,:-]+)$")

    /** `settings get` prints the literal string "null" when the key is unset. */
    fun parseGetOutput(output: String?): String? {
        val first = output
            ?.lineSequence()
            ?.map { it.trim() }
            ?.firstOrNull { it.isNotEmpty() }
            ?: return null
        return if (first == "null") null else first
    }

    fun isSafePolicyValue(value: String): Boolean =
        value.length in 1..200 &&
            SAFE_VALUE_REGEX.matches(value) &&
            !value.contains("navigation")

    fun buildHideCommand(): String = HIDE_COMMAND

    /** original = null means "the key was unset", restored by deleting the key again. */
    fun buildRestoreCommand(original: String?): String? = when {
        original == null -> DELETE_COMMAND
        isSafePolicyValue(original) -> "settings put global policy_control $original"
        else -> null
    }

    /**
     * The complete allow-list. Anything else — including anything mentioning the
     * navigation bar, pipes, chaining, or other keys — is refused before execution.
     */
    fun isAllowedCommand(command: String): Boolean {
        if (command.contains("navigation")) return false
        if (command == GET_COMMAND || command == DELETE_COMMAND || command == HIDE_COMMAND) return true
        val put = PUT_REGEX.matchEntire(command) ?: return false
        return isSafePolicyValue(put.groupValues[1])
    }

    fun containsStatusHide(policyControl: String?): Boolean =
        policyControl?.contains("immersive.status") == true
}

/**
 * Stock status bar hide/restore, using only verified supported methods:
 *
 * 1. Shizuku must be granted (no root, no destructive commands, navigation bar untouched).
 * 2. The current `policy_control` is read and saved BEFORE any change. If it cannot be
 *    read, nothing is changed.
 * 3. Only the whitelisted command `settings put global policy_control immersive.status=*`
 *    is executed through the Shizuku shell user-service.
 * 4. The result is read back. "Hidden" is reported ONLY when read-back confirms it.
 *    Firmware (e.g. HyperOS on Android 16) may ignore `policy_control` visually even
 *    when the setting sticks — that case surfaces as HIDING_UNVERIFIED/FAILED with the
 *    read-back value, and the saved original lets the user restore regardless.
 * 5. Restore replays the saved original (or deletes the key if it was unset) and is
 *    likewise verified by read-back.
 */
class StockStatusBarController(
    @Suppress("unused") private val context: Context,
    private val shizukuManager: ShizukuManager,
    private val shellExecutor: ShellExecutor,
    private val repository: BARRepository,
    private val bus: BAREventBus
) {

    private val _state = MutableStateFlow(StockBarState.UNKNOWN)
    val state: StateFlow<StockBarState> = _state.asStateFlow()

    suspend fun currentPolicyControl(): String? {
        val result = shellExecutor.exec(PolicyControl.GET_COMMAND)
        if (!result.success) return null
        return PolicyControl.parseGetOutput(result.output)
    }

    suspend fun hideStatusBar(): StockBarResult {
        val shizuku = shizukuManager.refresh()
        if (!shizuku.binderAlive) {
            return finish(
                success = false, state = StockBarState.UNSUPPORTED,
                message = "Shizuku server is not running, so BAR cannot attempt to hide the stock status bar. BAR made no change."
            )
        }
        if (shizuku.permissionState != ShizukuPermissionState.GRANTED) {
            return finish(
                success = false, state = StockBarState.UNSUPPORTED,
                message = "Shizuku permission is not granted. Tap Request Shizuku first. BAR made no change."
            )
        }

        // Already hidden by us? Confirm by read-back, don't just trust the flag.
        // (readOk=false, value=null) = read failed vs (readOk=true, value=null) = key unset.
        val (readOk, current) = readPolicy()
        if (!readOk) {
            return finish(
                success = false, state = StockBarState.FAILED,
                message = "Could not read the current policy_control via Shizuku, so BAR refused to change anything (no restore point)."
            )
        }
        if (PolicyControl.containsStatusHide(current) &&
            repository.preferences.stockBarHidden.first()
        ) {
            return finish(
                success = true, state = StockBarState.HIDDEN_VERIFIED,
                message = "Stock status bar already hidden by BAR (verified: policy_control contains immersive.status)."
            )
        }
        if (PolicyControl.containsStatusHide(current)) {
            return finish(
                success = false, state = StockBarState.FAILED,
                message = "policy_control already hides the status bar, but BAR has no saved original to restore from. BAR made no change; restore manually with: settings delete global policy_control"
            )
        }
        if (current != null && current.contains("navigation")) {
            return finish(
                success = false, state = StockBarState.FAILED,
                message = "Current policy_control mentions the navigation bar ($current). BAR will not touch it."
            )
        }

        // Save the original first. Empty string sentinel = "key was unset".
        repository.preferences.setSavedPolicyControl(current ?: "")
        repository.preferences.setStockBarHidden(false)

        val command = PolicyControl.buildHideCommand()
        if (!PolicyControl.isAllowedCommand(command)) {
            return finish(false, StockBarState.FAILED, "Internal error: hide command failed whitelist validation. Nothing was executed.")
        }

        val executed = shellExecutor.exec(command)
        if (!executed.success) {
            return finish(
                success = false, state = StockBarState.FAILED,
                message = "Shizuku shell refused the hide command (exit ${executed.exitCode}: ${executed.output.take(120)}). Original setting was saved; nothing else changed."
            )
        }

        val (verifyOk, after) = readPolicy()
        return if (verifyOk && PolicyControl.containsStatusHide(after)) {
            repository.preferences.setStockBarHidden(true)
            finish(
                success = true, state = StockBarState.HIDDEN_VERIFIED,
                message = "Hidden and verified by read-back (policy_control=${after}). If the bar still shows, this firmware is ignoring policy_control visually — tap Restore stock bar to undo."
            )
        } else {
            finish(
                success = false, state = StockBarState.HIDING_UNVERIFIED,
                message = "The command ran but read-back did not confirm hiding (policy_control=$after). Not claiming success. Your original setting is saved; tap Restore stock bar to undo."
            )
        }
    }

    suspend fun restoreStatusBar(): StockBarResult {
        val shizuku = shizukuManager.refresh()
        val savedPresent = repository.preferences.savedPolicyControl.first()
        val hiddenFlag = repository.preferences.stockBarHidden.first()

        if (savedPresent == null && !hiddenFlag) {
            return finish(
                success = true, state = StockBarState.SHOWN,
                message = "No saved hide by BAR was found, so there is nothing for BAR to restore. The stock status bar was not changed by BAR."
            )
        }
        if (!shizuku.binderAlive || shizuku.permissionState != ShizukuPermissionState.GRANTED) {
            return finish(
                success = false, state = StockBarState.FAILED,
                message = "Cannot restore without Shizuku (server running + permission granted). Your saved original is kept. Manual fix via a Shizuku shell: settings delete global policy_control"
            )
        }

        // savedPresent == "" means the key was unset before BAR hid it.
        val original: String? = if (savedPresent.isNullOrEmpty()) null else savedPresent
        val command = PolicyControl.buildRestoreCommand(original)
            ?: return finish(
                success = false, state = StockBarState.FAILED,
                message = "Saved original policy_control failed safety validation, so BAR refused to replay it. Saved value kept for inspection."
            )
        if (!PolicyControl.isAllowedCommand(command)) {
            return finish(false, StockBarState.FAILED, "Restore command failed whitelist validation. Nothing was executed.")
        }

        val executed = shellExecutor.exec(command)
        if (!executed.success) {
            return finish(
                success = false, state = StockBarState.FAILED,
                message = "Restore command failed (exit ${executed.exitCode}: ${executed.output.take(120)}). Saved original kept; try again or restore manually."
            )
        }

        val (verifyOk, after) = readPolicy()
        val restored = verifyOk && after == original // both null for "was unset", and the read itself worked
        return if (restored) {
            repository.preferences.clearStockBarState()
            finish(
                success = true, state = StockBarState.RESTORED_VERIFIED,
                message = if (original == null) {
                    "Restored and verified: policy_control deleted (back to unset)."
                } else {
                    "Restored and verified: policy_control is back to its original value."
                }
            )
        } else {
            finish(
                success = false, state = StockBarState.FAILED,
                message = "Restore command ran but read-back differs (now: $after, expected: $original). Not claiming success; saved original kept."
            )
        }
    }

    /** Recompute state from read-back + our saved flags. Used at startup/initial refresh. */
    suspend fun refreshState(): StockBarResult {
        val shizuku = shizukuManager.refresh()
        if (!shizuku.binderAlive || shizuku.permissionState != ShizukuPermissionState.GRANTED) {
            _state.value = StockBarState.UNKNOWN
            return StockBarResult(
                success = false, state = StockBarState.UNKNOWN,
                message = "Stock bar state unknown without Shizuku (hidden=${repository.preferences.stockBarHidden.first()})."
            )
        }
        val (readOk, current) = readPolicy()
        if (!readOk) {
            _state.value = StockBarState.UNKNOWN
            return StockBarResult(
                success = false, state = StockBarState.UNKNOWN,
                message = "Could not read policy_control via Shizuku."
            )
        }
        val ours = repository.preferences.stockBarHidden.first()
        val newState = when {
            current == null && !ours && repository.preferences.savedPolicyControl.first() == null ->
                StockBarState.SHOWN
            PolicyControl.containsStatusHide(current) && ours -> StockBarState.HIDDEN_VERIFIED
            PolicyControl.containsStatusHide(current) -> StockBarState.UNKNOWN
            current == null -> StockBarState.SHOWN
            else -> StockBarState.SHOWN
        }
        _state.value = newState
        return StockBarResult(
            success = newState != StockBarState.UNKNOWN,
            state = newState,
            message = "policy_control=${current ?: "<unset>"}; hiddenByBAR=$ours"
        )
    }

    /**
     * @return (readSucceeded, value) where value=null means the key is unset
     * (or, when readSucceeded=false, that the read failed and value is meaningless).
     */
    private suspend fun readPolicy(): Pair<Boolean, String?> {
        val result = shellExecutor.exec(PolicyControl.GET_COMMAND)
        if (!result.success) return false to null
        return true to PolicyControl.parseGetOutput(result.output)
    }

    private suspend fun finish(success: Boolean, state: StockBarState, message: String): StockBarResult {
        _state.value = state
        bus.publish(
            BAREvent(
                type = BAREventType.CUSTOM,
                source = "StockStatusBarController",
                payload = mapOf(
                    "result" to if (success) "ok" else "failed",
                    "state" to state.name.lowercase(),
                    "detail" to state.name
                )
            )
        )
        return StockBarResult(success, state, message)
    }
}
