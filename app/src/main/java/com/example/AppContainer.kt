package com.example

import android.content.Context
import com.example.core.call.CallEngine
import com.example.core.crypto.CryptoIdentityManager
import com.example.core.network.FileTransferManager
import com.example.core.network.NsdDiscoveryManager
import com.example.core.network.PeerNetworkManager
import com.example.core.util.LocalNotificationHelper
import com.example.data.db.WhatLocalDatabase
import com.example.data.prefs.PreferencesRepository
import com.example.data.repository.WhatLocalRepository

class AppContainer(context: Context) {
    val database = WhatLocalDatabase.getInstance(context)
    val preferences = PreferencesRepository(context)
    val repository = WhatLocalRepository(context, database)
    val cryptoManager = CryptoIdentityManager(context)
    val nsdManager = NsdDiscoveryManager(context)
    val networkManager = PeerNetworkManager(cryptoManager)
    val fileTransferManager = FileTransferManager(context, repository, networkManager)
    val callEngine = CallEngine(context, networkManager, repository)
    val notificationHelper = LocalNotificationHelper(context)
}
