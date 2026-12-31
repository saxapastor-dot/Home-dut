package com.saxa.domoticahub

import android.app.Application
import com.saxa.domoticahub.backup.BackupManager
import com.saxa.domoticahub.control.DemoController
import com.saxa.domoticahub.control.HttpController
import com.saxa.domoticahub.control.MiioController
import com.saxa.domoticahub.control.MqttController
import com.saxa.domoticahub.control.TuyaController
import com.saxa.domoticahub.control.WizController
import com.saxa.domoticahub.data.AppDatabase
import com.saxa.domoticahub.data.Device
import com.saxa.domoticahub.data.HomeRepository
import com.saxa.domoticahub.data.SecretStore
import com.saxa.domoticahub.net.TuyaClient
import com.saxa.domoticahub.net.TuyaCredentials
import com.saxa.domoticahub.net.TuyaRegion
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Contenedor de dependencias de la aplicación. */
class HubApp : Application() {
    val secrets by lazy { SecretStore(this) }
    private val db by lazy { AppDatabase.create(this) }
    private val http by lazy {
        OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build()
    }

    val wiz by lazy { WizController(this) }
    val miio by lazy { MiioController(this) { secretOf(it) } }
    val tuya by lazy {
        TuyaClient(http) {
            TuyaCredentials(
                secrets.get(SecretStore.TUYA_ID),
                secrets.get(SecretStore.TUYA_SECRET),
                runCatching { TuyaRegion.valueOf(secrets.get(SecretStore.TUYA_REGION)) }
                    .getOrDefault(TuyaRegion.EU)
            )
        }
    }

    val repository by lazy {
        HomeRepository(
            db,
            secrets,
            listOf(
                DemoController(),
                wiz,
                miio,
                TuyaController(tuya),
                HttpController(http) { secretOf(it) },
                MqttController { secretOf(it) }
            )
        )
    }
    val backup by lazy { BackupManager(db, secrets) }

    private fun secretOf(device: Device): String = secrets.get(SecretStore.deviceKey(device.id))
}
