package com.dpos.qcplantbox

import android.app.Application
import com.dpos.qcplantbox.map.OsmDroidConfigHelper
import com.dpos.qcplantbox.sync.SyncWorker

class QcPlantBoxApp : Application() {
    override fun onCreate() {
        super.onCreate()
        OsmDroidConfigHelper.ensureInitialized(this)
        SyncWorker.enqueue(this)
    }
}
