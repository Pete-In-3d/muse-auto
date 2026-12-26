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
 * Driving-safe IoT GridTemplate dashboard for Android Auto.
 * Combines 1-tap Meta Muse voice controls with an extensible smart-home row ready for
 * Philips Hue Bridge tiles in Phase 2.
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
                        val key = "${snap.voiceActive}|${snap.micMuted}|${snap.audioRouteLabel}|${snap.accessibilityConnected}"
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

        // 1. Talk / Hang Up primary tile
        listBuilder.addItem(
            GridItem.Builder()
                .setTitle(if (snap.voiceActive) "Hang Up Muse" else "Talk to Muse")
                .setText(
                    when {
                        snap.voiceActive -> "Voice Active"
                        snap.accessibilityConnected -> "1-Tap Voice Mode"
                        else -> "Opens Muse"
                    }
                )
                .setImage(
                    tintedIcon(
                        if (snap.voiceActive) R.drawable.ic_call_end else R.drawable.ic_mic,
                        if (snap.voiceActive) CarColor.RED else CarColor.GREEN
                    ),
                    GridItem.IMAGE_TYPE_ICON
                )
                .setOnClickListener {
                    val msg = MuseController.toggleVoiceMode(carContext)
                    CarToast.makeText(carContext, msg, CarToast.LENGTH_SHORT).show()
                    invalidate()
                }
                .build()
        )

        // 2. Mute / Unmute Microphone tile
        listBuilder.addItem(
            GridItem.Builder()
                .setTitle(if (snap.micMuted) "Unmute Mic" else "Mute Mic")
                .setText(if (snap.micMuted) "Mic Muted" else "Mic Live")
                .setImage(
                    tintedIcon(
                        if (snap.micMuted) R.drawable.ic_mic_off else R.drawable.ic_mic,
                        if (snap.micMuted) CarColor.YELLOW else CarColor.BLUE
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

        // 3. Fix Car Audio (BT SCO) tile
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

        // 4. Open Meta Muse tile
        listBuilder.addItem(
            GridItem.Builder()
                .setTitle("Open Muse")
                .setText(if (snap.museInstalled) "Launch App" else "Not Installed")
                .setImage(
                    tintedIcon(R.drawable.ic_muse_spark, CarColor.PRIMARY),
                    GridItem.IMAGE_TYPE_ICON
                )
                .setOnClickListener {
                    val ok = MuseController.openMuseOnly(carContext)
                    CarToast.makeText(
                        carContext,
                        if (ok) "Opening Meta Muse" else "Meta Muse not installed",
                        CarToast.LENGTH_SHORT
                    ).show()
                }
                .build()
        )

        // 5+. Extensible Smart Home / Hue Bridge quick-action tiles (up to 6 total items on grid)
        for (quickAction in SmartHomeRegistry.getActions().take(2)) {
            listBuilder.addItem(
                GridItem.Builder()
                    .setTitle(quickAction.title)
                    .setText(quickAction.subtitle)
                    .setImage(
                        tintedIcon(quickAction.iconRes, CarColor.YELLOW),
                        GridItem.IMAGE_TYPE_ICON
                    )
                    .setOnClickListener {
                        val msg = quickAction.onTrigger(carContext)
                        CarToast.makeText(carContext, msg, CarToast.LENGTH_SHORT).show()
                        invalidate()
                    }
                    .build()
            )
        }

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
            actionStripBuilder.addAction(
                Action.Builder()
                    .setTitle("Sync")
                    .setOnClickListener {
                        MuseState.refreshPackageStatus(carContext)
                        invalidate()
                        CarToast.makeText(carContext, "Status synced", CarToast.LENGTH_SHORT).show()
                    }
                    .build()
            )
        }

        return GridTemplate.Builder()
            .setTitle("Muse Auto Hub")
            .setHeaderAction(Action.APP_ICON)
            .setSingleList(listBuilder.build())
            .setActionStrip(actionStripBuilder.build())
            .build()
    }

    private fun tintedIcon(@DrawableRes resId: Int, color: CarColor): CarIcon {
        val compat = IconCompat.createWithResource(carContext, resId)
        return CarIcon.Builder(compat)
            .setTint(color)
            .build()
    }
}
