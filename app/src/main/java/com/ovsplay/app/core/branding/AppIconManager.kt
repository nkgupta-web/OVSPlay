package com.ovsplay.app.core.branding

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.ovsplay.app.ui.theme.AppIconVariant

/**
 * Manages switching between launcher <activity-alias> icon variants without breaking
 * static shortcuts or MainActivity launch behavior.
 */
object AppIconManager {

    private val aliasMap = mapOf(
        AppIconVariant.DEFAULT to "com.ovsplay.app.MainActivityDefault",
        AppIconVariant.BLUE to "com.ovsplay.app.MainActivityBlue",
        AppIconVariant.WHITE to "com.ovsplay.app.MainActivityWhite",
        AppIconVariant.MONOCHROME to "com.ovsplay.app.MainActivityMonochrome"
    )

    fun applyIconVariant(context: Context, variant: AppIconVariant) {
        val pm = context.packageManager
        val targetAlias = aliasMap[variant] ?: return

        // Enable target first so Android always sees at least one active LAUNCHER entry
        runCatching {
            val targetComp = ComponentName(context.packageName, targetAlias)
            if (pm.getComponentEnabledSetting(targetComp) != PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                pm.setComponentEnabledSetting(
                    targetComp,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
        }

        aliasMap.forEach { (otherVariant, aliasClassName) ->
            if (otherVariant != variant) {
                runCatching {
                    val comp = ComponentName(context.packageName, aliasClassName)
                    if (pm.getComponentEnabledSetting(comp) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
                        pm.setComponentEnabledSetting(
                            comp,
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                            PackageManager.DONT_KILL_APP
                        )
                    }
                }
            }
        }
    }
}
