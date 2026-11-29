package com.minimikrotik.portal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * حالة واجهة موحّدة: أي ضغطة على زر/رابط في التطبيق بتظهّر دائرة تحميل وتقفل الشاشة
 * عشان ما يحصلش ضغط مكرر بالغلط.
 */
object PortalUi {
    var busy by mutableStateOf(false)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private const val FEEDBACK_MS = 1000L
    private const val ACTION_TIMEOUT_MS = 15_000L

    /** الإجراء اللي بيستنى نتيجته (true = تشغيل، false = إيقاف)، أو null للضغطة العادية. */
    private var waitingFor: Boolean? = null

    /** ضغطة عادية (كل الأزرار): دائرة تحميل قصيرة. */
    fun touch() {
        if (busy) return
        busy = true
        releaseSoon()
    }

    /**
     * إجراء صريح (تشغيل/إيقاف): دائرة تحميل + قفل مستمر لحد ما حالة الخدمة تتطابق،
     * أو لحد ما المهلة تنتهي (عشان ما يتقفلش التطبيق لو فشل الإجراء).
     */
    fun runUntil(expectedRunning: Boolean, action: () -> Unit) {
        if (busy) return
        busy = true
        waitingFor = expectedRunning
        action()
        scope.launch {
            delay(ACTION_TIMEOUT_MS)
            if (waitingFor == expectedRunning) release()
        }
    }

    /** بتتنادّي من شاشة الحالة كل ما تتغيّر حالة الخدمة. */
    fun sync(running: Boolean) {
        val expected = waitingFor ?: return
        if (running == expected) release()
    }

    fun release() {
        waitingFor = null
        busy = false
    }

    private fun releaseSoon() {
        scope.launch {
            delay(FEEDBACK_MS)
            if (waitingFor == null) busy = false
        }
    }
}
