package com.macdroid.android

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : Activity(), MacDroidNsdDiscovery.Listener {
    private lateinit var discovery: MacDroidNsdDiscovery
    private lateinit var statusView: TextView
    private lateinit var devicesContainer: LinearLayout
    private lateinit var connectionResultView: TextView
    private lateinit var connectionExecutor: ExecutorService

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        connectionExecutor = Executors.newSingleThreadExecutor()
        discovery = MacDroidNsdDiscovery(this, this)
        val contentView = createContentView()
        applySystemBarInsets(contentView)
        setContentView(contentView)
    }

    override fun onStart() {
        super.onStart()
        discovery.start()
    }

    override fun onStop() {
        discovery.stop()
        super.onStop()
    }

    override fun onDestroy() {
        connectionExecutor.shutdownNow()
        super.onDestroy()
    }

    override fun onServicesChanged(services: List<MacDroidService>) {
        devicesContainer.removeAllViews()
        if (services.isEmpty()) {
            devicesContainer.addView(
                textView(
                    text = getString(R.string.no_devices_found),
                    textSizeSp = 15f,
                    color = MUTED_COLOR,
                ),
            )
            return
        }

        services.forEach { service ->
            devicesContainer.addView(createServiceCard(service))
        }
    }

    override fun onStatusChanged(status: String) {
        statusView.text = status
    }

    private fun createContentView(): ScrollView {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(24))
            setBackgroundColor(BACKGROUND_COLOR)
        }
        content.addView(
            textView(
                text = getString(R.string.app_name),
                textSizeSp = 28f,
                color = PRIMARY_COLOR,
                bold = true,
            ),
        )
        content.addView(
            textView(
                text = getString(R.string.app_subtitle),
                textSizeSp = 16f,
                color = MUTED_COLOR,
                topMargin = dp(4),
            ),
        )
        statusView = textView(
            text = getString(R.string.discovery_starting),
            textSizeSp = 14f,
            color = PRIMARY_COLOR,
            topMargin = dp(20),
        )
        content.addView(statusView)

        content.addView(
            textView(
                text = getString(R.string.available_macs),
                textSizeSp = 19f,
                color = TEXT_COLOR,
                bold = true,
                topMargin = dp(24),
            ),
        )
        devicesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        devicesContainer.addView(
            textView(
                text = getString(R.string.no_devices_found),
                textSizeSp = 15f,
                color = MUTED_COLOR,
                topMargin = dp(12),
            ),
        )
        content.addView(devicesContainer)

        connectionResultView = textView(
            text = getString(R.string.connection_prompt),
            textSizeSp = 14f,
            color = MUTED_COLOR,
            topMargin = dp(16),
        )
        content.addView(connectionResultView)

        return ScrollView(this).apply {
            isFillViewport = true
            addView(
                content,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
    }

    private fun createServiceCard(service: MacDroidService): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setBackgroundColor(Color.WHITE)
        }
        card.addView(
            textView(
                text = service.instanceName,
                textSizeSp = 17f,
                color = TEXT_COLOR,
                bold = true,
            ),
        )
        card.addView(
            textView(
                text = getString(
                    R.string.device_details,
                    service.hostName,
                    service.ipAddress,
                    service.port,
                ),
                textSizeSp = 14f,
                color = MUTED_COLOR,
                topMargin = dp(6),
            ),
        )
        card.addView(Button(this).apply {
            text = getString(R.string.test_http_connection)
            setOnClickListener { testConnection(service, this) }
        })
        val cardParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            topMargin = dp(12)
        }
        card.layoutParams = cardParams
        return card
    }

    private fun testConnection(service: MacDroidService, button: Button) {
        button.isEnabled = false
        connectionResultView.text = getString(R.string.connecting_to, service.instanceName)
        connectionResultView.setTextColor(MUTED_COLOR)
        connectionExecutor.execute {
            val result = runCatching {
                MacDroidHttpClient().checkConnection(service)
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                button.isEnabled = true
                val error = result.exceptionOrNull()
                connectionResultView.text = if (error == null) {
                    getString(
                        R.string.connection_success,
                        service.instanceName,
                        service.ipAddress,
                        service.port,
                        result.getOrNull().orEmpty(),
                    )
                } else {
                    getString(
                        R.string.connection_failed,
                        error.message ?: error.javaClass.simpleName,
                    )
                }
                connectionResultView.setTextColor(
                    if (error == null) PRIMARY_COLOR else ERROR_COLOR,
                )
            }
        }
    }

    private fun textView(
        text: String,
        textSizeSp: Float,
        color: Int,
        bold: Boolean = false,
        topMargin: Int = 0,
    ): TextView = TextView(this).apply {
        this.text = text
        textSize = textSizeSp
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.START
        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        params.topMargin = topMargin
        layoutParams = params
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    @Suppress("DEPRECATION")
    private fun applySystemBarInsets(view: View) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        window.setDecorFitsSystemWindows(false)
        val initialLeft = view.paddingLeft
        val initialTop = view.paddingTop
        val initialRight = view.paddingRight
        val initialBottom = view.paddingBottom
        view.setOnApplyWindowInsetsListener { currentView, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsets.Type.systemBars())
            currentView.setPadding(
                initialLeft + insets.left,
                initialTop + insets.top,
                initialRight + insets.right,
                initialBottom + insets.bottom,
            )
            windowInsets
        }
    }

    private companion object {
        const val BACKGROUND_COLOR = 0xFFF5F7F6.toInt()
        const val PRIMARY_COLOR = 0xFF176B57.toInt()
        const val TEXT_COLOR = 0xFF17211E.toInt()
        const val MUTED_COLOR = 0xFF59645F.toInt()
        const val ERROR_COLOR = 0xFFB3261E.toInt()
    }
}
