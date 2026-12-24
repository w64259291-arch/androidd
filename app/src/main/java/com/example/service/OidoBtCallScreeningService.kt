package com.example.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallScreeningService
import androidx.core.content.ContextCompat
import com.example.OidoBtApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class OidoBtCallScreeningService : CallScreeningService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onScreenCall(callDetails: Call.Details) {
        respondToCall(callDetails, CallResponse.Builder().build())

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            callDetails.callDirection != Call.Details.DIRECTION_INCOMING
        ) {
            return
        }

        val app = application as? OidoBtApplication ?: return
        val phoneNumber = callDetails.handle?.schemeSpecificPart?.trim().orEmpty()
        val displayName = callDetails.callerDisplayName?.trim().orEmpty()
        val now = System.currentTimeMillis()

        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "android::CallScreeningWakeLock",
        ).apply {
            setReferenceCounted(false)
            acquire(30_000L)
        }

        serviceScope.launch {
            try {
                val settings = app.container.preferencesRepository.getCurrentSettings()
                if (settings.serviceEnabled) {
                    OidoBtKeepAliveService.sync(this@OidoBtCallScreeningService, serviceEnabled = true)
                }

                val contactName = resolveContactName(phoneNumber)
                val resolvedCaller = contactName
                    ?: displayName.takeIf { it.isNotBlank() }
                    ?: phoneNumber.takeIf { it.isNotBlank() }
                    ?: "Número desconocido"

                val parsed = WhatsAppNotificationParser.parseRawCall(
                    packageName = TELECOM_PACKAGE,
                    rawCaller = resolvedCaller,
                    rawBody = "Llamada entrante",
                    postTime = now,
                    allowAmbiguousCallingText = true,
                ) ?: return@launch

                if (app.container.pendingUnreadQueue.isMessageHandled(parsed.dedupKey)) {
                    return@launch
                }

                app.container.messageProcessor.process(
                    parsed = parsed,
                    sbnKey = "$CALL_KEY_PREFIX${now / 15_000L}",
                    arrivedAtMs = now,
                    allowPendingQueue = false,
                    sbnPostTimeMs = now,
                )
            } finally {
                if (wakeLock.isHeld) {
                    wakeLock.release()
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    private fun resolveContactName(phoneNumber: String): String? {
        if (phoneNumber.isBlank()) return null
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.READ_CONTACTS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }
        return runCatching {
            val lookupUri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(phoneNumber),
            )
            contentResolver.query(
                lookupUri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(0)?.trim()?.takeIf { it.isNotBlank() }
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    companion object {
        const val CALL_KEY_PREFIX = "call_screening_"
        private const val TELECOM_PACKAGE = "com.android.server.telecom"
    }
}
