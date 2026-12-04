package com.dvlvnt.pikap

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : ComponentActivity() {
    private lateinit var engine: Engine

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        engine = Engine(this)
        val prefs = getSharedPreferences("pikap", MODE_PRIVATE)
        val scale = SCALES.find { it.id == prefs.getString("scale", "penta") } ?: SCALES[0]
        engine.build(scale)
        setContent { PikapApp(engine, scale, prefs.getInt("oct", 0)) { s, o -> prefs.edit().putString("scale", s).putInt("oct", o).apply() } }
    }

    override fun onDestroy() { engine.release(); super.onDestroy() }
}
