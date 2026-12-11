package com.omnishare.di

import android.content.Context
import com.omnishare.core.storage.TransferFileStorage
import com.omnishare.data.database.OmniShareDatabase
import com.omnishare.data.repository.TransferManifestRepository
import com.omnishare.transport.wifidirect.WifiDirectTransport

/**
 * Lightweight application-scoped container sharing active transport, storage,
 * and Room manifest repository across OmniShare screens.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val wifiDirectTransport: WifiDirectTransport = WifiDirectTransport(appContext)
    val fileStorage: TransferFileStorage = TransferFileStorage(appContext)
    val database: OmniShareDatabase = OmniShareDatabase.getInstance(appContext)
    val manifestRepository: TransferManifestRepository = TransferManifestRepository(
        database.transferManifestDao()
    )
}
