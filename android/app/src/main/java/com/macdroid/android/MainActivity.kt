package com.macdroid.android

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.net.Uri
import android.provider.OpenableColumns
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
    private lateinit var clipboardManager: ClipboardManager
    private var selectedService: MacDroidService? = null
    private var transferHistory = mutableListOf<String>()
    private var lastClipboardChangeId: String? = null
    private var latestMacFilename: String? = null

    private val prefs by lazy { getSharedPreferences("macdroid", Context.MODE_PRIVATE) }
    private val credentialStore by lazy { MacDroidCredentialStore(this) }
    private val deviceId: String
        get() {
            var id = prefs.getString("android_device_id", null)
            if (id == null) {
                id = java.util.UUID.randomUUID().toString()
                prefs.edit().putString("android_device_id", id).apply()
            }
            return id
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        connectionExecutor = Executors.newSingleThreadExecutor()
        clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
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

        content.addView(Button(this).apply {
            text = "Select and upload a file"
            setOnClickListener { openFilePicker() }
        })
        content.addView(Button(this).apply {
            text = "List Mac files"
            setOnClickListener { listMacFiles() }
        })
        content.addView(Button(this).apply {
            text = "Download latest Mac file"
            setOnClickListener { chooseDownloadDestination() }
        })
        content.addView(Button(this).apply {
            text = "Synchronize clipboard"
            setOnClickListener { synchronizeClipboard() }
        })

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
        card.addView(Button(this).apply {
            text = "Pair with this Mac"
            setOnClickListener { requestPairing(service, this) }
        })
        card.addView(Button(this).apply {
            text = getString(R.string.check_pairing_status)
            setOnClickListener { checkPairingStatus(service, this) }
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
        selectedService = service
        button.isEnabled = false
        connectionResultView.text = getString(R.string.connecting_to, service.instanceName)
        connectionResultView.setTextColor(MUTED_COLOR)
        connectionExecutor.execute {
            val result = runCatching { MacDroidHttpClient().checkConnection(service) }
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

    private fun requestPairing(service: MacDroidService, button: Button) {
        button.isEnabled = false
        selectedService = service
        connectionExecutor.execute {
            val result = runCatching {
                val response =
                    MacDroidHttpClient().requestPairing(service, deviceId, Build.MODEL)
                credentialStore.storePendingPairing(
                    requestId = response.getString("request_id"),
                    pollSecret = response.getString("poll_secret"),
                    serviceId = service.id,
                )
                response
            }
            runOnUiThread {
                button.isEnabled = true
                result.fold(
                    onSuccess = {
                        connectionResultView.text = getString(R.string.pairing_status_pending)
                    },
                    onFailure = { error ->
                        connectionResultView.text =
                            "Pairing failed: ${error.message ?: error.javaClass.simpleName}"
                    },
                )
            }
        }
    }

    private fun checkPairingStatus(service: MacDroidService, button: Button) {
        val pending = credentialStore.getPendingPairing()
        if (pending == null) {
            connectionResultView.text = getString(R.string.pairing_request_missing)
            return
        }
        if (pending.serviceId != service.id) {
            connectionResultView.text = getString(R.string.pairing_wrong_device)
            return
        }
        button.isEnabled = false
        connectionExecutor.execute {
            val result = runCatching {
                val client = MacDroidHttpClient()
                val status = client.getPairingStatus(
                    service,
                    pending.requestId,
                    pending.pollSecret,
                )
                if (status.optString("status") == "approved") {
                    val token = status.optString("token")
                    if (token.isNotBlank()) {
                        credentialStore.storePairingToken(token)
                        client.acknowledgePairing(
                            service,
                            pending.requestId,
                            pending.pollSecret,
                        )
                    }
                }
                status
            }
            runOnUiThread {
                button.isEnabled = true
                val status = result.getOrElse { error ->
                    connectionResultView.text =
                        getString(
                            R.string.pairing_status_failed,
                            error.message ?: error.javaClass.simpleName,
                        )
                    return@runOnUiThread
                }
                when (status.optString("status")) {
                    "pending" -> connectionResultView.text =
                        getString(R.string.pairing_status_pending)
                    "approved" -> {
                        val token = status.optString("token")
                        if (token.isNotBlank()) {
                            prefs.edit().putString("paired_device", service.instanceName).apply()
                            credentialStore.clearPendingPairing()
                            connectionResultView.text =
                                getString(R.string.pairing_status_approved)
                        } else if (credentialStore.hasPairingToken()) {
                            credentialStore.clearPendingPairing()
                            connectionResultView.text =
                                getString(R.string.pairing_status_approved)
                        } else {
                            connectionResultView.text =
                                getString(R.string.pairing_status_approved_token_missing)
                        }
                    }
                    "expired" -> {
                        credentialStore.clearPendingPairing()
                        connectionResultView.text =
                            getString(R.string.pairing_status_expired)
                    }
                    "rejected" -> {
                        credentialStore.clearPendingPairing()
                        connectionResultView.text =
                            getString(R.string.pairing_status_rejected)
                    }
                    else -> connectionResultView.text =
                        getString(R.string.pairing_status_unknown)
                }
            }
        }
    }

    private fun openFilePicker() {
        if (selectedService == null || !credentialStore.hasPairingToken()) {
            connectionResultView.text = "Select and pair with a Mac before uploading."
            return
        }
        startActivityForResult(
            Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            },
            REQUEST_UPLOAD_FILE,
        )
    }

    @Deprecated("Deprecated in favor of Activity Result API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        if (requestCode == REQUEST_DOWNLOAD_FILE) {
            val uri = data?.data ?: return
            val service = selectedService ?: return
            val filename = latestMacFilename ?: return
            connectionExecutor.execute {
                val result = runCatching {
                    val token = credentialStore.getPairingToken()
                        ?: throw java.io.IOException("Pair with the Mac before downloading")
                    contentResolver.openOutputStream(uri)?.use { output ->
                        MacDroidHttpClient().downloadFile(
                            service,
                            token,
                            filename,
                            output,
                        ) { received, total ->
                            runOnUiThread {
                                connectionResultView.text =
                                    "Downloading $filename: ${formatBytes(received)}" +
                                        if (total > 0) " / ${formatBytes(total)}" else ""
                            }
                        }
                    } ?: throw java.io.IOException("Unable to create destination")
                }
                runOnUiThread {
                    result.fold(
                        onSuccess = {
                            transferHistory += "Downloaded $filename"
                            connectionResultView.text = "Download complete: $filename"
                        },
                        onFailure = { error ->
                            transferHistory += "Download failed: $filename"
                            connectionResultView.text =
                                "Download failed: ${error.message ?: error.javaClass.simpleName}"
                        },
                    )
                }
            }
            return
        }
        if (requestCode != REQUEST_UPLOAD_FILE) return
        val uri = data?.data ?: return
        val service = selectedService ?: return
        val filename = getFileName(uri)
        connectionExecutor.execute {
            val result = runCatching {
                val token = credentialStore.getPairingToken()
                    ?: throw java.io.IOException("Pair with the Mac before uploading")
                contentResolver.openInputStream(uri)?.use { input ->
                    MacDroidHttpClient().uploadFile(service, token, filename, input) { sent, _ ->
                        runOnUiThread {
                            connectionResultView.text =
                                "Uploading $filename: ${formatBytes(sent)}"
                        }
                    }
                } ?: throw java.io.IOException("Unable to open selected file")
            }
            runOnUiThread {
                result.fold(
                    onSuccess = { response ->
                        val name = response.optString("filename", filename)
                        transferHistory += "Uploaded $name"
                        connectionResultView.text = "Upload complete: $name"
                    },
                    onFailure = { error ->
                        transferHistory += "Upload failed: $filename"
                        connectionResultView.text =
                            "Upload failed: ${error.message ?: error.javaClass.simpleName}"
                    },
                )
            }
        }
    }

    private fun chooseDownloadDestination() {
        val filename = latestMacFilename
        if (filename.isNullOrBlank()) {
            connectionResultView.text = "List Mac files first to select the latest available file."
            return
        }
        startActivityForResult(
            Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_TITLE, filename)
            },
            REQUEST_DOWNLOAD_FILE,
        )
    }

    private fun getFileName(uri: Uri): String {
        var name = uri.lastPathSegment ?: "macdroid-file"
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) name = it.getString(0).ifBlank { name }
        }
        return name
    }

    private fun listMacFiles() {
        val service = selectedService
        if (service == null || !credentialStore.hasPairingToken()) {
            connectionResultView.text = "Select and pair with a Mac first."
            return
        }
        connectionExecutor.execute {
            val result = runCatching {
                val token = credentialStore.getPairingToken()
                    ?: throw java.io.IOException("Pair with the Mac before listing files")
                MacDroidHttpClient().listFiles(service, token)
            }
            runOnUiThread {
                result.fold(
                    onSuccess = { files ->
                        if (files.length() == 0) {
                            connectionResultView.text = "No files are stored on this Mac."
                        } else {
                            latestMacFilename = files.getJSONObject(0).optString("name")
                            val names = (0 until files.length()).joinToString("\n") { index ->
                                val file = files.getJSONObject(index)
                                "${file.optString("name")} (${formatBytes(file.optLong("size"))})"
                            }
                            connectionResultView.text = "Mac files:\n$names"
                        }
                    },
                    onFailure = { error ->
                        connectionResultView.text =
                            "Unable to list files: ${error.message ?: error.javaClass.simpleName}"
                    },
                )
            }
        }
    }

    private fun synchronizeClipboard() {
        val service = selectedService
        if (service == null || !credentialStore.hasPairingToken()) {
            connectionResultView.text = "Select and pair with a Mac first."
            return
        }
        val clipText = clipboardManager.primaryClip
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.text
            ?.toString()
            .orEmpty()
        val client = MacDroidHttpClient()
        val changeId = java.util.UUID.randomUUID().toString()
        connectionExecutor.execute {
            val result = runCatching {
                val token = credentialStore.getPairingToken()
                    ?: throw java.io.IOException("Pair with the Mac before syncing clipboard")
                if (clipText.isNotEmpty()) {
                    client.updateClipboard(service, token, changeId, clipText, deviceId)
                } else {
                    client.getClipboard(service, token)
                }
            }
            runOnUiThread {
                result.fold(
                    onSuccess = { response ->
                        lastClipboardChangeId = response.optString("change_id")
                        val remoteText = response.optString("content")
                        connectionResultView.text =
                            if (remoteText.isNotBlank()) {
                                "Clipboard synchronized: ${remoteText.take(80)}"
                            } else {
                                "Clipboard synchronized (empty)"
                            }
                    },
                    onFailure = { error ->
                        connectionResultView.text =
                            "Clipboard sync failed: ${error.message ?: error.javaClass.simpleName}"
                    },
                )
            }
        }
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB")
        var value = bytes.toDouble()
        var unit = 0
        while (value >= 1024 && unit < units.size - 1) {
            value /= 1024
            unit++
        }
        return String.format(java.util.Locale.US, "%.1f %s", value, units[unit])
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
        const val REQUEST_UPLOAD_FILE = 1001
        const val REQUEST_DOWNLOAD_FILE = 1002
    }
}
