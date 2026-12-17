package com.example.silentwhileusing

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch

class MainActivity : AppCompatActivity() {

    private lateinit var dndStatusText: TextView
    private lateinit var grantDndButton: MaterialButton
    private lateinit var alarmPermissionRow: View
    private lateinit var alarmStatusText: TextView
    private lateinit var grantAlarmButton: MaterialButton
    private lateinit var enableSwitch: MaterialSwitch
    private lateinit var serviceStatusText: TextView

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
            updateUi()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        dndStatusText = findViewById(R.id.dndStatusText)
        grantDndButton = findViewById(R.id.grantDndButton)
        alarmPermissionRow = findViewById(R.id.alarmPermissionRow)
        alarmStatusText = findViewById(R.id.alarmStatusText)
        grantAlarmButton = findViewById(R.id.grantAlarmButton)
        enableSwitch = findViewById(R.id.enableSwitch)
        serviceStatusText = findViewById(R.id.serviceStatusText)

        grantDndButton.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        }

        grantAlarmButton.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
            }
        }

        enableSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                if (!SilenceManager.hasDndAccess(this)) {
                    enableSwitch.isChecked = false
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                    return@setOnCheckedChangeListener
                }
                requestPostNotificationsIfNeeded()
                SilenceManager.setServiceEnabled(this, true)
                ScreenMonitorService.start(this)
            } else {
                SilenceManager.setServiceEnabled(this, false)
                ScreenMonitorService.stop(this)
            }
            updateUi()
        }
    }

    override fun onResume() {
        super.onResume()
        updateUi()
    }

    private fun requestPostNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun updateUi() {
        val dndGranted = SilenceManager.hasDndAccess(this)
        dndStatusText.text = getString(if (dndGranted) R.string.granted_text else R.string.missing_text)
        grantDndButton.isEnabled = !dndGranted

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmPermissionRow.visibility = View.VISIBLE
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val alarmGranted = am.canScheduleExactAlarms()
            alarmStatusText.text = getString(
                if (alarmGranted) R.string.granted_text else R.string.missing_text
            )
            grantAlarmButton.isEnabled = !alarmGranted
        } else {
            alarmPermissionRow.visibility = View.GONE
        }

        val enabled = SilenceManager.isServiceEnabled(this) && dndGranted
        if (enableSwitch.isChecked != enabled) {
            enableSwitch.isChecked = enabled
        }
        serviceStatusText.text = getString(
            if (enabled) R.string.status_active else R.string.status_inactive
        )
    }
}
