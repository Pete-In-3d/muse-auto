package com.petein3d.museauto.ui

import android.Manifest
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import com.petein3d.museauto.R
import com.petein3d.museauto.accessibility.MuseAccessibilityService
import com.petein3d.museauto.core.AiAgent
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
    private lateinit var btnSelectMuse: MaterialButton
    private lateinit var btnSelectAntigravity: MaterialButton
    private lateinit var btnSelectClaude: MaterialButton
    private lateinit var btnSelectGemini: MaterialButton
    private lateinit var btnTalkToggle: MaterialButton
    private lateinit var btnMuteToggle: MaterialButton
    private lateinit var switchAutoSco: MaterialSwitch
    private lateinit var tvMatcherHeader: TextView
    private lateinit var etVoiceLabels: TextInputEditText
    private lateinit var etHangupLabels: TextInputEditText
    private lateinit var tvNodeDump: TextView
    private lateinit var tvEventLog: TextView

    private var lastLoadedLabelAgent: AiAgent? = null

    private val pickAvatarLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                val saved = AvatarStore.saveCustomAvatar(this, uri)
                if (saved) {
                    ivAvatar.setImageBitmap(
                        AvatarStore.loadAvatarBitmap(this, MuseState.snapshot.value.selectedAgent)
                    )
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
        btnSelectMuse = findViewById(R.id.btnSelectMuse)
        btnSelectAntigravity = findViewById(R.id.btnSelectAntigravity)
        btnSelectClaude = findViewById(R.id.btnSelectClaude)
        btnSelectGemini = findViewById(R.id.btnSelectGemini)
        btnTalkToggle = findViewById(R.id.btnTalkToggle)
        btnMuteToggle = findViewById(R.id.btnMuteToggle)
        switchAutoSco = findViewById(R.id.switchAutoSco)
        tvMatcherHeader = findViewById(R.id.tvMatcherHeader)
        etVoiceLabels = findViewById(R.id.etVoiceLabels)
        etHangupLabels = findViewById(R.id.etHangupLabels)
        tvNodeDump = findViewById(R.id.tvNodeDump)
        tvEventLog = findViewById(R.id.tvEventLog)
    }

    private fun loadInitialConfig() {
        val selected = MuseConfig.getSelectedAgent(this)
        MuseState.update { it.copy(selectedAgent = selected) }
        switchAutoSco.isChecked = MuseConfig.isAutoRouteScoEnabled(this)
        loadLabelsForAgent(selected)
    }

    private fun loadLabelsForAgent(agent: AiAgent) {
        lastLoadedLabelAgent = agent
        ivAvatar.setImageBitmap(AvatarStore.loadAvatarBitmap(this, agent))
        tvMatcherHeader.text = "UI MATCHER & NODE INSPECTOR (${agent.displayName.uppercase()})"
        etVoiceLabels.setText(MuseConfig.getCustomVoiceLabelsRaw(this, agent))
        etHangupLabels.setText(MuseConfig.getCustomHangupLabelsRaw(this, agent))
    }

    private fun setupListeners() {
        btnSelectMuse.setOnClickListener { MuseController.selectAgent(this, AiAgent.MUSE) }
        btnSelectAntigravity.setOnClickListener { MuseController.selectAgent(this, AiAgent.ANTIGRAVITY) }
        btnSelectClaude.setOnClickListener { MuseController.selectAgent(this, AiAgent.CLAUDE) }
        btnSelectGemini.setOnClickListener { MuseController.selectAgent(this, AiAgent.GEMINI) }

        findViewById<MaterialButton>(R.id.btnPickAvatar).setOnClickListener {
            pickAvatarLauncher.launch(arrayOf("image/*"))
        }

        findViewById<MaterialButton>(R.id.btnResetAvatar).setOnClickListener {
            AvatarStore.clearCustomAvatar(this)
            ivAvatar.setImageBitmap(
                AvatarStore.loadAvatarBitmap(this, MuseState.snapshot.value.selectedAgent)
            )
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
            val agent = MuseState.snapshot.value.selectedAgent
            MuseConfig.setCustomVoiceLabels(this, agent, etVoiceLabels.text?.toString().orEmpty())
            MuseConfig.setCustomHangupLabels(this, agent, etHangupLabels.text?.toString().orEmpty())
            MuseState.setStatus("Saved custom button labels for ${agent.displayName}")
            toast("Saved labels for ${agent.shortName}")
        }

        findViewById<MaterialButton>(R.id.btnCaptureNodes).setOnClickListener {
            val agent = MuseState.snapshot.value.selectedAgent
            if (!MuseAccessibilityService.isConnected()) {
                toast("Enable Muse Auto Accessibility service first")
                return@setOnClickListener
            }
            MuseState.update { it.copy(captureTargetAgent = agent) }
            MuseState.setStatus("Armed UI capture — opening ${agent.displayName}…")
            MuseController.openAgentOnly(this, agent)
        }

        findViewById<MaterialButton>(R.id.btnClearLog).setOnClickListener {
            MuseState.clearLog()
        }
    }

    private fun renderSnapshot(snap: MuseSnapshot) {
        val selected = snap.selectedAgent
        if (lastLoadedLabelAgent != selected) {
            loadLabelsForAgent(selected)
        }

        tvStatusLine.text = snap.statusLine

        val isSelectedLive = snap.activeVoiceAgent == selected
        btnTalkToggle.text = if (isSelectedLive) "Hang Up ${selected.shortName}" else "Talk to ${selected.shortName}"
        btnMuteToggle.text = if (snap.micMuted) "Unmute Mic" else "Mute Mic"

        styleAgentButton(btnSelectMuse, selected == AiAgent.MUSE, snap.isInstalled(AiAgent.MUSE))
        styleAgentButton(btnSelectAntigravity, selected == AiAgent.ANTIGRAVITY, snap.isInstalled(AiAgent.ANTIGRAVITY))
        styleAgentButton(btnSelectClaude, selected == AiAgent.CLAUDE, snap.isInstalled(AiAgent.CLAUDE))
        styleAgentButton(btnSelectGemini, selected == AiAgent.GEMINI, snap.isInstalled(AiAgent.GEMINI))

        val ok = "● INSTALLED"
        val miss = "○ NOT INSTALLED"
        tvHealthMatrix.text = buildString {
            appendLine("Meta Muse        : ${if (snap.isInstalled(AiAgent.MUSE)) ok else miss}")
            appendLine("Antigravity      : ${if (snap.isInstalled(AiAgent.ANTIGRAVITY)) ok else miss}")
            appendLine("Claude           : ${if (snap.isInstalled(AiAgent.CLAUDE)) ok else miss}")
            appendLine("Gemini           : ${if (snap.isInstalled(AiAgent.GEMINI)) ok else miss}")
            appendLine("Accessibility    : ${if (snap.accessibilityConnected) "● CONNECTED" else "○ OFF"}")
            appendLine("Auto Media Svc   : ${if (snap.mediaServiceRunning) "● READY" else "○ OFF"}")
            appendLine("Car Hub Screen   : ${if (snap.carConnected) "● CONNECTED" else "○ STANDBY"}")
            appendLine("Active Voice     : ${snap.activeVoiceAgent?.displayName ?: "○ IDLE"}")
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

    private fun styleAgentButton(button: MaterialButton, isSelected: Boolean, isInstalled: Boolean) {
        val primary = ContextCompat.getColor(this, R.color.muse_primary)
        val surfaceElevated = ContextCompat.getColor(this, R.color.muse_surface_elevated)
        val textWhite = ContextCompat.getColor(this, R.color.muse_text)
        val textMuted = ContextCompat.getColor(this, R.color.muse_text_muted)

        if (isSelected) {
            button.backgroundTintList = ColorStateList.valueOf(primary)
            button.setTextColor(textWhite)
        } else {
            button.backgroundTintList = ColorStateList.valueOf(surfaceElevated)
            button.setTextColor(if (isInstalled) textWhite else textMuted)
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
