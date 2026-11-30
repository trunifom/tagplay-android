package com.tagplay.nfc

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.os.Build
import com.tagplay.domain.error.DomainResult
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode

/**
 * Controls the runtime-toggleable NfcBackgroundLaunchAlias component and checks
 * Android 16 (API 36+) tag intent permission status via NfcAdapter.isTagIntentAllowed().
 */
class NfcBackgroundLaunchManager(
    private val context: Context,
    private val adapterProvider: () -> NfcAdapter? = { NfcAdapter.getDefaultAdapter(context) },
    private val sdkIntProvider: () -> Int = { Build.VERSION.SDK_INT },
    private val tagIntentAllowedProvider: (NfcAdapter) -> Boolean = { adapter ->
        if (Build.VERSION.SDK_INT >= API_ANDROID_16) {
            adapter.isTagIntentAllowed()
        } else {
            true
        }
    },
) {
    private val aliasComponent: ComponentName
        get() = ComponentName(context.packageName, ALIAS_CLASS_NAME)

    fun isAliasEnabled(): Boolean {
        val state = context.packageManager.getComponentEnabledSetting(aliasComponent)
        return state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
            state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
    }

    fun setAliasEnabled(enabled: Boolean): DomainResult<Boolean> =
        try {
            val newState =
                if (enabled) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                }
            context.packageManager.setComponentEnabledSetting(
                aliasComponent,
                newState,
                PackageManager.DONT_KILL_APP,
            )
            Result.Ok(enabled)
        } catch (ex: SecurityException) {
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_NFC_PERMISSION_DENIED, ex.message))
        } catch (ex: IllegalArgumentException) {
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_NFC_UNSUPPORTED, ex.message))
        }

    fun checkTagIntentAllowance(): DomainResult<NfcTagIntentStatus> {
        if (sdkIntProvider() < API_ANDROID_16) {
            return Result.Ok(NfcTagIntentStatus.NOT_APPLICABLE)
        }
        val adapter =
            adapterProvider()
                ?: return Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_NFC_UNSUPPORTED, "No NFC adapter"))

        return try {
            val allowed = tagIntentAllowedProvider(adapter)
            if (allowed) {
                Result.Ok(NfcTagIntentStatus.ALLOWED)
            } else {
                Result.Err(
                    TagPlayError.of(
                        TagPlayErrorCode.ERR_NFC_INTENT_BLOCKED_OS,
                        "Android 16+ OS setting blocks background NFC tag intents for TagPlay",
                    ),
                )
            }
        } catch (ex: SecurityException) {
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_NFC_PERMISSION_DENIED, ex.message))
        }
    }

    fun createTagIntentPreferenceSettingsIntent(): Intent =
        Intent(ACTION_CHANGE_TAG_INTENT_PREFERENCE).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    companion object {
        const val API_ANDROID_16 = 36
        const val ALIAS_CLASS_NAME = "com.tagplay.NfcBackgroundLaunchAlias"
        const val ACTION_CHANGE_TAG_INTENT_PREFERENCE = "android.nfc.action.CHANGE_TAG_INTENT_PREFERENCE"
    }
}
