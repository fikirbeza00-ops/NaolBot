package com.example.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import java.lang.ref.WeakReference
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine

class NaolAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Passive monitoring only when user explicitly runs automation
    }

    override fun onInterrupt() {
        emergencyCancelFlag = true
    }

    override fun onDestroy() {
        super.onDestroy()
        _isConnected.value = false
        instanceRef = null
    }

    suspend fun performTap(x: Float, y: Float): Boolean {
        if (emergencyCancelFlag) return false
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchSuspendedGesture(gesture)
    }

    suspend fun performDragAndDrop(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long = 280L
    ): Boolean {
        if (emergencyCancelFlag) return false
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val stroke = GestureDescription.StrokeDescription(
            path,
            0L,
            durationMs.coerceIn(120L, 1200L)
        )
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchSuspendedGesture(gesture)
    }

    private suspend fun dispatchSuspendedGesture(gesture: GestureDescription): Boolean {
        return suspendCancellableCoroutine { cont ->
            val callback = object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(false)
                }
            }
            val accepted = dispatchGesture(gesture, callback, null)
            if (!accepted && cont.isActive) {
                cont.resume(false)
            }
        }
    }

    companion object {
        @Volatile
        private var instanceRef: WeakReference<NaolAccessibilityService>? = null

        @Volatile
        var emergencyCancelFlag: Boolean = false

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        fun current(): NaolAccessibilityService? = instanceRef?.get()

        fun requestEmergencyCancel() {
            emergencyCancelFlag = true
        }

        fun resetCancelFlag() {
            emergencyCancelFlag = false
        }
    }
}
