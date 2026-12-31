package com.trazo.android.data.repo

import android.content.Context
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** What the store this app was installed from has to offer. */
fun interface StoreUpdates {
    /** The version code the store would update to, or null when there is none or the store cannot be asked. */
    suspend fun availableVersionCode(): Int?
}

/**
 * Google Play, asked about this user: a release still in review or meant for another track is not offered. An app that was not
 * installed from Play gets an error here, which is expected and reads as "nothing to offer".
 */
class PlayStoreUpdates(context: Context) : StoreUpdates {
    private val context = context.applicationContext

    override suspend fun availableVersionCode(): Int? = suspendCancellableCoroutine { answer ->
        AppUpdateManagerFactory.create(context).appUpdateInfo
            .addOnSuccessListener { info ->
                answer.resume(info.availableVersionCode().takeIf { info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE })
            }
            .addOnFailureListener { answer.resume(null) }
    }
}
