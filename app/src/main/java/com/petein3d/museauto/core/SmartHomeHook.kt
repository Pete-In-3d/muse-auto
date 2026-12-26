package com.petein3d.museauto.core

import android.content.Context
import androidx.annotation.DrawableRes
import com.petein3d.museauto.R

/**
 * Clean extension point for Phase 2 smart-home integrations (such as Philips Hue Bridge
 * CLIP API v2 scenes, Zigbee plugs, or arrival alerts) inside the Android Auto Car App
 * Library dashboard.
 */
data class CarQuickAction(
    val id: String,
    val title: String,
    val subtitle: String,
    @DrawableRes val iconRes: Int,
    val onTrigger: (Context) -> String
)

object SmartHomeRegistry {
    private val customActions = mutableListOf<CarQuickAction>()

    fun register(action: CarQuickAction) {
        customActions.removeAll { it.id == action.id }
        customActions.add(action)
    }

    fun getActions(): List<CarQuickAction> {
        if (customActions.isNotEmpty()) return customActions.toList()
        return listOf(
            CarQuickAction(
                id = "hue_bridge_placeholder",
                title = "Hue Bridge",
                subtitle = "Ready for Phase 2",
                iconRes = R.drawable.ic_hue_bulb,
                onTrigger = {
                    val msg = "Hue Bridge quick-action slot ready — connect Hue Bridge in Phase 2"
                    MuseState.setStatus(msg)
                    msg
                }
            )
        )
    }
}
