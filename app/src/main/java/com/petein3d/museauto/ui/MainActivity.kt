package com.petein3d.museauto.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import com.petein3d.museauto.R
import com.petein3d.museauto.accessibility.MuseAccessibilityService
import com.petein3d.museauto.core.AudioRouter
import com.petein3d.museauto.core.AvatarStore
import com.petein3d.museauto.core.MuseConfig
import com.petein3d.museauto.core.MuseController
import com.petein3d.museauto.core.MuseSnapshot
import com.petein3d.museauto.core.MuseState
import com.petein3d.museauto.media.MuseMediaService
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var ivAvatar: ImageView
    private lateinit var tvStatusLine: TextView
    private lateinit var tvHealthMatrix: TextView
    private lateinit var btnTalkToggle: MaterialButton
    private lateinit var btnMuteToggle: MaterialButton
    private lateinit var switchAutoSco: MaterialSwitch
    private lateinit var etVoiceLabels: TextInputEditText
    private lateinit var etHangupLabels: TextInputEditText
    private lateinit var tvNodeDump: TextView
    private lateinit var tvEventLog: TextView

    private val pickAvatarLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                val saved = AvatarStore.saveCustomAvatar(this, uri)
                if (saved) {
                    ivAvatar.setImageBitmap(AvatarStore.loadAvatarBitmap(this))
                    MuseMediaService.refreshArtwork(this)
                    toast("Custom Muse avatar updated")
                } else {
                    toast("Could not decode selected image")
                }
            }
        }

    private val requestPermsLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            val granted = results.filterValues { it }.keys.joinToString(", ")
            val denied = results.filterValues { !it }.keys.joinToString(", ")
            if (granted.isNotEmpty()) MuseState.log("Granted permissions: $granted")
            if (denied.isNotEmpty()) MuseState.log("Denied permissions: $denied")
            toast(if (denied.isEmpty()) "Permissions granted" else "Some permissions denied")
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bindViews()
        setupListeners()
        loadInitialConfig()

        // Start media service after first frame so service initialization never blocks launch.
        window.decorView.post {
            MuseMediaService.ensureStarted(this)
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                MuseState.snapshot.collectLatest { snap ->
                    renderSnapshot(snap)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        MuseState.refreshPackageStatus(this)
        MuseState.update {
            it.copy(
                accessibilityConnected = MuseAccessibilityService.isConnected(),
                micMuted = AudioRouter.isMicMuted(this)
            )
        }
        AudioRouter.inspectCurrentRoute(this)
    }

    private fun bindViews() {
        ivAvatar = findViewById(R.id.ivAvatar)
        tvStatusLine = findViewById(R.id.tvStatusLine)
        tvHealthMatrix = findViewById(R.id.tvHealthMatrix)
        btnTalkToggle = findViewById(R.id.btnTalkToggle)
        btnMuteToggle = findViewById(R.id.btnMuteToggle)
        switchAutoSco = findViewById(R.id.switchAutoSco)
        etVoiceLabels = findViewById(R.id.etVoiceLabels)
        etHangupLabels = findViewById(R.id.etHangupLabels)
        tvNodeDump = findViewById(R.id.tvNodeDump)
        tvEventLog = findViewById(R.id.tvEventLog)
    }

    private fun loadInitialConfig() {
        ivAvatar.setImageBitmap(AvatarStore.loadAvatarBitmap(this))
        switchAutoSco.isChecked = MuseConfig.isAutoRouteScoEnabled(this)
        etVoiceLabels.setText(MuseConfig.getCustomVoiceLabelsRaw(this))
        etHangupLabels.setText(MuseConfig.getCustomHangupLabelsRaw(this))
    }

    private fun setupListeners() {
        findViewById<MaterialButton>(R.id.btnPickAvatar).setOnClickListener {
            pickAvatarLauncher.launch(arrayOf("image/*"))
        }

        findViewById<MaterialButton>(R.id.btnResetAvatar).setOnClickListener {
            AvatarStore.clearCustomAvatar(this)
            ivAvatar.setImageBitmap(AvatarStore.loadAvatarBitmap(this))
            MuseMediaService.refreshArtwork(this)
            toast("Reset to default emblem")
        }

        btnTalkToggle.setOnClickListener {
            MuseController.toggleVoiceMode(this)
        }

        btnMuteToggle.setOnClickListener {
            MuseController.toggleMicMute(this)
        }

        findViewById<MaterialButton>(R.id.btnRouteSco).setOnClickListener {
            val msg = MuseController.refreshCarAudioRoute(this)
            toast(msg)
        }

        findViewById<MaterialButton>(R.id.btnHangUp).setOnClickListener {
            MuseController.endVoiceMode(this)
        }

        switchAutoSco.setOnCheckedChangeListener { _, isChecked ->
            MuseConfig.setAutoRouteScoEnabled(this, isChecked)
            MuseState.log("Auto Bluetooth SCO routing: ${if (isChecked) "ON" else "OFF"}")
        }

        findViewById<MaterialButton>(R.id.btnEnableAccessibility).setOnClickListener {
            runCatching {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }.onFailure {
                toast("Open Settings → Accessibility manually")
            }
        }

        findViewById<MaterialButton>(R.id.btnOpenAppInfo).setOnClickListener {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
            startActivity(intent)
        }

        findViewById<MaterialButton>(R.id.btnRequestPerms).setOnClickListener {
            val perms = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    add(Manifest.permission.BLUETOOTH_CONNECT)
                }
            }
            if (perms.isEmpty()) {
                toast("No runtime permissions needed on this Android version")
            } else {
                requestPermsLauncher.launch(perms.toTypedArray())
            }
        }

        findViewById<MaterialButton>(R.id.btnSaveLabels).setOnClickListener {
            MuseConfig.setCustomVoiceLabels(this, etVoiceLabels.text?.toString().orEmpty())
            MuseConfig.setCustomHangupLabels(this, etHangupLabels.text?.toString().orEmpty())
            MuseState.setStatus("Saved custom Muse button match labels")
            toast("Custom labels saved")
        }

        findViewById<MaterialButton>(R.id.btnCaptureNodes).setOnClickListener {
            if (!MuseAccessibilityService.isConnected()) {
                toast("Enable Muse Auto Accessibility service first")
                return@setOnClickListener
            }
            MuseState.update { it.copy(captureNextMuseDump = true) }
            MuseState.setStatus("Armed UI capture — opening Meta Muse…")
            MuseController.openMuseOnly(this)
        }

        findViewById<MaterialButton>(R.id.btnClearLog).setOnClickListener {
            MuseState.clearLog()
        }
    }

    private fun renderSnapshot(snap: MuseSnapshot) {
        tvStatusLine.text = snap.statusLine
        btnTalkToggle.text = if (snap.voiceActive) "Hang Up Muse" else "Talk to Muse"
        btnMuteToggle.text = if (snap.micMuted) "Unmute Mic" else "Mute Mic"

        val ok = "● OK"
        val off = "○ OFF"
        tvHealthMatrix.text = buildString {
            appendLine("Meta Muse app    : ${if (snap.museInstalled) ok else "✕ NOT INSTALLED"}")
            appendLine("Accessibility    : ${if (snap.accessibilityConnected) ok else off}")
            appendLine("Auto Media Svc   : ${if (snap.mediaServiceRunning) ok else off}")
            appendLine("Car Hub Screen   : ${if (snap.carConnected) "● CONNECTED" else "○ STANDBY"}")
            appendLine("Voice Session    : ${if (snap.voiceActive) "● LIVE" else "○ IDLE"}")
            appendLine("Microphone       : ${if (snap.micMuted) "● MUTED" else "● LIVE"}")
            append("Audio Route      : ${snap.audioRouteLabel}")
        }

        if (snap.lastNodeDump.isNotBlank()) {
            tvNodeDump.text = snap.lastNodeDump
        }

        tvEventLog.text = if (snap.eventLog.isEmpty()) {
            "No events logged yet."
        } else {
            snap.eventLog.asReversed().joinToString("\n")
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
