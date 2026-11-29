package com.minimikrotik.portal

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.view.MotionEvent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    private var touchDownAt = 0L

    private val notifyPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* no-op */ }

    /**
     * أي ضغطة (زر، رابط، تبويب، إعداد...) بتشغّل دائرة التحميل الموحّدة.
     *شرط "الضغطة القصيرة" بيمنع السحب/السكرول من إظهار التحميل.
     */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) {
            touchDownAt = System.currentTimeMillis()
            return super.dispatchTouchEvent(event)
        }
        val result = super.dispatchTouchEvent(event) // الزر ينفّذ إجراءه أولاً.
        // بعد تنفيذ الضغطة نُظهر التحميل — عشان طبقة التحميل ما تبتلعش الضغطة نفسها.
        if (event.action == MotionEvent.ACTION_UP && System.currentTimeMillis() - touchDownAt < 600) {
            PortalUi.touch()
        }
        return result
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PortalConfig.init(this)
        PortalStore.init(this)

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            var themeMode by remember { mutableStateOf(PortalConfig.themeMode) }
            var materialYou by remember { mutableStateOf(PortalConfig.materialYou) }

            MiniHotspotTheme(themeMode = themeMode, dynamicColor = materialYou) {
                Surface(modifier = Modifier.fillMaxSize(), color = androidx.compose.material3.MaterialTheme.colorScheme.background) {
                    PortalApp(
                        onStart = { startPortal() },
                        // زر الإيقاف الوحيد في صفحة الحالة يوقف الخدمة والهوتسبوت مع بعض.
                        onStop = {
                            stopService(Intent(this, PortalService::class.java).setAction(PortalService.ACTION_STOP))
                            NetworkInfo.stopHotspot()
                            PortalController.refresh()
                        },
                        onRestart = {
                            stopService(Intent(this, PortalService::class.java).setAction(PortalService.ACTION_STOP))
                            // خلّي STOP يوصل قبل START عشان الإعدادات الجديدة تتحمل بسعة
                            Handler(Looper.getMainLooper()).postDelayed({ startPortal() }, 700)
                        },
                        themeMode = themeMode,
                        onThemeModeChange = {
                            themeMode = it
                            PortalConfig.themeMode = it
                        },
                        dynamicColor = materialYou,
                        onDynamicColorChange = {
                            materialYou = it
                            PortalConfig.materialYou = it
                        },
                    )
                }
            }
        }
    }

    private fun startPortal() {
        val intent = Intent(this, PortalService::class.java).setAction(PortalService.ACTION_START)
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
    }
}
