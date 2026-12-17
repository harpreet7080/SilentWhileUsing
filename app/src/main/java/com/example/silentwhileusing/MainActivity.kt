package com.example.silentwhileusing

import android.Manifest
import android.app.AlarmManager
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.view.View
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import java.util.Calendar

class MainActivity : AppCompatActivity() {

    private lateinit var dndStatusText: TextView
    private lateinit var grantDndButton: MaterialButton
    private lateinit var alarmPermissionRow: View
    private lateinit var alarmStatusText: TextView
    private lateinit var grantAlarmButton: MaterialButton

    private lateinit var enableSwitch: MaterialSwitch
    private lateinit var delayValueText: TextView
    private lateinit var delaySlider: Slider
    private lateinit var preset5mButton: MaterialButton
    private lateinit var preset10mButton: MaterialButton
    private lateinit var preset15mButton: MaterialButton
    private lateinit var preset30mButton: MaterialButton

    private lateinit var scheduleSwitch: MaterialSwitch
    private lateinit var startTimeButton: MaterialButton
    private lateinit var endTimeButton: MaterialButton
    private lateinit var serviceStatusText: TextView

    private var isUpdatingUi = false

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
        delayValueText = findViewById(R.id.delayValueText)
        delaySlider = findViewById(R.id.delaySlider)
        preset5mButton = findViewById(R.id.preset5mButton)
        preset10mButton = findViewById(R.id.preset10mButton)
        preset15mButton = findViewById(R.id.preset15mButton)
        preset30mButton = findViewById(R.id.preset30mButton)

        scheduleSwitch = findViewById(R.id.scheduleSwitch)
        startTimeButton = findViewById(R.id.startTimeButton)
        endTimeButton = findViewById(R.id.endTimeButton)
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
            if (isUpdatingUi) return@setOnCheckedChangeListener
            if (isChecked) {
                if (!SilenceManager.hasDndAccess(this)) {
                    updateUi()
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

        delaySlider.addOnChangeListener { _, value, fromUser ->
            val minutes = value.toInt()
            delayValueText.text = getString(R.string.delay_label_format, minutes)
            if (fromUser) {
                SilenceManager.setDelayMinutes(this, minutes)
                if (SilenceManager.isServiceEnabled(this)) {
                    ScreenMonitorService.start(this)
                }
                updateStatusText()
            }
        }

        preset5mButton.setOnClickListener { applyDelayPreset(5) }
        preset10mButton.setOnClickListener { applyDelayPreset(10) }
        preset15mButton.setOnClickListener { applyDelayPreset(15) }
        preset30mButton.setOnClickListener { applyDelayPreset(30) }

        scheduleSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingUi) return@setOnCheckedChangeListener
            if (isChecked && !SilenceManager.hasDndAccess(this)) {
                updateUi()
                startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                return@setOnCheckedChangeListener
            }
            SilenceManager.setScheduleEnabled(this, isChecked)
            updateUi()
        }

        startTimeButton.setOnClickListener { showTimePicker(isStart = true) }
        endTimeButton.setOnClickListener { showTimePicker(isStart = false) }
    }

    override fun onResume() {
        super.onResume()
        updateUi()
    }

    private fun applyDelayPreset(minutes: Int) {
        SilenceManager.setDelayMinutes(this, minutes)
        if (SilenceManager.isServiceEnabled(this)) {
            ScreenMonitorService.start(this)
        }
        updateUi()
    }

    private fun showTimePicker(isStart: Boolean) {
        val currentMinutes = if (isStart) {
            SilenceManager.getScheduleStartMinutes(this)
        } else {
            SilenceManager.getScheduleEndMinutes(this)
        }
        val hour = currentMinutes / 60
        val minute = currentMinutes % 60
        val is24Hour = DateFormat.is24HourFormat(this)

        TimePickerDialog(
            this,
            { _, selectedHour, selectedMinute ->
                val picked = selectedHour * 60 + selectedMinute
                val start = if (isStart) picked else SilenceManager.getScheduleStartMinutes(this)
                val end = if (isStart) SilenceManager.getScheduleEndMinutes(this) else picked
                SilenceManager.setScheduleWindow(this, start, end)
                updateUi()
            },
            hour,
            minute,
            is24Hour
        ).show()
    }

    private fun formatMinutesOfDay(minutesOfDay: Int): String {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, minutesOfDay / 60)
            set(Calendar.MINUTE, minutesOfDay % 60)
        }
        return DateFormat.getTimeFormat(this).format(cal.time)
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
        isUpdatingUi = true
        try {
            val dndGranted = SilenceManager.hasDndAccess(this)
            dndStatusText.text = getString(
                if (dndGranted) R.string.granted_text else R.string.missing_text
            )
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

            val delayMin = SilenceManager.getDelayMinutes(this)
            delayValueText.text = getString(R.string.delay_label_format, delayMin)
            delaySlider.value = delayMin.toFloat().coerceIn(1f, 60f)

            enableSwitch.isChecked = SilenceManager.isServiceEnabled(this) && dndGranted
            scheduleSwitch.isChecked = SilenceManager.isScheduleEnabled(this) && dndGranted

            startTimeButton.text = formatMinutesOfDay(SilenceManager.getScheduleStartMinutes(this))
            endTimeButton.text = formatMinutesOfDay(SilenceManager.getScheduleEndMinutes(this))

            updateStatusText()
        } finally {
            isUpdatingUi = false
        }
    }

    private fun updateStatusText() {
        val dndGranted = SilenceManager.hasDndAccess(this)
        val serviceOn = SilenceManager.isServiceEnabled(this) && dndGranted
        val scheduleOn = SilenceManager.isScheduleEnabled(this) && dndGranted
        val scheduleRange = if (scheduleOn) {
            "${formatMinutesOfDay(SilenceManager.getScheduleStartMinutes(this))} - " +
                formatMinutesOfDay(SilenceManager.getScheduleEndMinutes(this))
        } else {
            getString(R.string.status_schedule_off)
        }

        serviceStatusText.text = when {
            serviceOn -> getString(
                R.string.status_active_format,
                SilenceManager.getDelayMinutes(this),
                scheduleRange
            )
            scheduleOn -> getString(R.string.status_schedule_only_format, scheduleRange)
            else -> getString(R.string.status_inactive)
        }
    }
}
