package com.petein3d.museauto.car

import androidx.annotation.DrawableRes
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.ItemList
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.petein3d.museauto.R
import com.petein3d.museauto.core.AiAgent
import com.petein3d.museauto.core.MuseController
import com.petein3d.museauto.core.MuseSnapshot
import com.petein3d.museauto.core.MuseState
import com.petein3d.museauto.core.SmartHomeRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Driving-safe IoT GridTemplate dashboard for Android Auto ("AI Auto Hub").
 * Gives 1-tap access to Meta Muse, Google Antigravity, Claude, and Gemini Live,
 * plus Mic Mute, Car Bluetooth SCO fix, and top-strip Hue Bridge quick action.
 */
class MuseDashboardScreen(carContext: CarContext) : Screen(carContext) {

    private val screenScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateJob: Job? = null
    private var lastRenderedKey: String = ""

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                stateJob?.cancel()
                stateJob = screenScope.launch {
                    MuseState.snapshot.collectLatest { snap ->
                        val key = "${snap.selectedAgent}|${snap.activeVoiceAgent}|${snap.micMuted}|${snap.audioRouteLabel}|${snap.installedAgents.size}|${snap.accessibilityConnected}"
                        if (key != lastRenderedKey) {
                            lastRenderedKey = key
                            invalidate()
                        }
                    }
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                stateJob?.cancel()
                stateJob = null
            }

            override fun onDestroy(owner: LifecycleOwner) {
                screenScope.cancel()
            }
        })
    }

    override fun onGetTemplate(): Template {
        val snap: MuseSnapshot = MuseState.snapshot.value
        val listBuilder = ItemList.Builder()

        // Tiles 1–4: One-tap voice launchers for Muse, Antigravity, Claude, and Gemini
        for (agent in AiAgent.entries) {
            val isActive = snap.activeVoiceAgent == agent
            val isSelected = snap.selectedAgent == agent
            val installed = snap.isInstalled(agent)

            val subtitle = when {
                isActive -> "Live · Tap to End"
                !installed -> "Not Installed"
                isSelected -> "Selected · Talk"
                else -> "Tap to Talk"
            }

            val iconRes = if (isActive) R.drawable.ic_call_end else agent.iconRes
            val color = when {
                isActive -> CarColor.RED
                !installed -> CarColor.DEFAULT
                else -> defaultCarColor(agent)
            }

            listBuilder.addItem(
                GridItem.Builder()
                    .setTitle(agent.displayName)
                    .setText(subtitle)
                    .setImage(tintedIcon(iconRes, color), GridItem.IMAGE_TYPE_ICON)
                    .setOnClickListener {
                        val msg = MuseController.toggleVoiceMode(carContext, agent)
                        CarToast.makeText(carContext, msg, CarToast.LENGTH_SHORT).show()
                        invalidate()
                    }
                    .build()
            )
        }

        // Tile 5: Mute / Unmute Microphone
        listBuilder.addItem(
            GridItem.Builder()
                .setTitle(if (snap.micMuted) "Unmute Mic" else "Mute Mic")
                .setText(if (snap.micMuted) "Mic Muted" else "Mic Live")
                .setImage(
                    tintedIcon(
                        if (snap.micMuted) R.drawable.ic_mic_off else R.drawable.ic_mic,
                        if (snap.micMuted) CarColor.YELLOW else CarColor.GREEN
                    ),
                    GridItem.IMAGE_TYPE_ICON
                )
                .setOnClickListener {
                    val muted = MuseController.toggleMicMute(carContext)
                    CarToast.makeText(
                        carContext,
                        if (muted) "Microphone muted" else "Microphone live",
                        CarToast.LENGTH_SHORT
                    ).show()
                    invalidate()
                }
                .build()
        )

        // Tile 6: Car Audio (BT SCO) Fix
        listBuilder.addItem(
            GridItem.Builder()
                .setTitle("Car Audio (SCO)")
                .setText(snap.audioRouteLabel.take(24))
                .setImage(
                    tintedIcon(R.drawable.ic_bluetooth_audio, CarColor.BLUE),
                    GridItem.IMAGE_TYPE_ICON
                )
                .setOnClickListener {
                    val msg = MuseController.refreshCarAudioRoute(carContext)
                    CarToast.makeText(carContext, msg, CarToast.LENGTH_SHORT).show()
                    invalidate()
                }
                .build()
        )

        val actionStripBuilder = ActionStrip.Builder()
        if (snap.voiceActive) {
            actionStripBuilder.addAction(
                Action.Builder()
                    .setTitle("End")
                    .setIcon(tintedIcon(R.drawable.ic_call_end, CarColor.RED))
                    .setOnClickListener {
                        val msg = MuseController.endVoiceMode(carContext)
                        CarToast.makeText(carContext, msg, CarToast.LENGTH_SHORT).show()
                        invalidate()
                    }
                    .build()
            )
        } else {
            val hueAction = SmartHomeRegistry.getActions().firstOrNull()
            if (hueAction != null) {
                actionStripBuilder.addAction(
                    Action.Builder()
                        .setTitle(hueAction.title)
                        .setIcon(tintedIcon(hueAction.iconRes, CarColor.YELLOW))
                        .setOnClickListener {
                            val msg = hueAction.onTrigger(carContext)
                            CarToast.makeText(carContext, msg, CarToast.LENGTH_SHORT).show()
                            invalidate()
                        }
                        .build()
                )
            }
        }

        return GridTemplate.Builder()
            .setTitle("AI Auto Hub")
            .setHeaderAction(Action.APP_ICON)
            .setSingleList(listBuilder.build())
            .setActionStrip(actionStripBuilder.build())
            .build()
    }

    private fun defaultCarColor(agent: AiAgent): CarColor = when (agent) {
        AiAgent.MUSE -> CarColor.BLUE
        AiAgent.ANTIGRAVITY -> CarColor.GREEN
        AiAgent.CLAUDE -> CarColor.YELLOW
        AiAgent.GEMINI -> CarColor.PRIMARY
    }

    private fun tintedIcon(@DrawableRes resId: Int, color: CarColor): CarIcon {
        val compat = IconCompat.createWithResource(carContext, resId)
        return CarIcon.Builder(compat)
            .setTint(color)
            .build()
    }
}
