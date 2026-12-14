package com.aura.launcher

import android.app.Application
import com.aura.launcher.ai.AuraBrain
import com.aura.launcher.control.ControlRouter
import com.aura.launcher.data.AppRepository
import com.aura.launcher.data.AuraPreferences
import com.aura.launcher.data.ContactsHelper
import com.aura.launcher.data.FirebaseSyncManager
import com.aura.launcher.security.AccessControlManager
import com.aura.launcher.update.AutoUpdateManager

class AuraApplication : Application() {

    lateinit var preferences: AuraPreferences
        private set
    lateinit var appRepository: AppRepository
        private set
    lateinit var contactsHelper: ContactsHelper
        private set
    lateinit var controlRouter: ControlRouter
        private set
    lateinit var auraBrain: AuraBrain
        private set
    lateinit var accessControl: AccessControlManager
        private set
    lateinit var autoUpdateManager: AutoUpdateManager
        private set
    lateinit var firebaseSync: FirebaseSyncManager
        private set

    override fun onCreate() {
        super.onCreate()
        com.aura.launcher.ui.theme.HudThemeState.init(this)
        preferences = AuraPreferences(this)
        appRepository = AppRepository(this)
        contactsHelper = ContactsHelper(this)
        controlRouter = ControlRouter(this, appRepository, contactsHelper)
        auraBrain = AuraBrain(
            controlRouter,
            com.aura.launcher.ai.AuraMemory(this),
            scheduler = com.aura.launcher.ai.TaskScheduler(this),
            automations = com.aura.launcher.ai.AutomationRules(this),
            batteryProvider = {
                getSystemService(android.os.BatteryManager::class.java)
                    ?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
            },
            instantSkill = { text, isOwner ->
                com.aura.launcher.ai.InstantSkills.handle(this, text, isOwner)
            },
            isOnline = { com.aura.launcher.voice.Recognizers.isOnline(this) },
            unlockPinProvider = { com.aura.launcher.security.PhoneUnlockVault(this).getPin() }
        )
        firebaseSync = FirebaseSyncManager()
        accessControl = AccessControlManager(this, firebaseSync)
        autoUpdateManager = AutoUpdateManager(this, controlRouter, firebaseSync)
    }
}
