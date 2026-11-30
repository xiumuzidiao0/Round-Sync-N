package ca.pkay.rcloneexplorer.Activities


import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import ca.pkay.rcloneexplorer.Database.DatabaseHandler
import ca.pkay.rcloneexplorer.FilePicker
import androidx.cardview.widget.CardView
import android.widget.Button
import android.widget.EditText
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TimePicker
import android.os.Build
import android.os.Bundle
import ca.pkay.rcloneexplorer.util.ActivityHelper
import ca.pkay.rcloneexplorer.util.EventTriggerUtils
import ca.pkay.rcloneexplorer.util.WifiConnectivitiyUtil
import ca.pkay.rcloneexplorer.R
import es.dmoral.toasty.Toasty
import com.google.android.material.floatingactionbutton.FloatingActionButton
import android.text.TextWatcher
import android.text.Editable
import android.text.format.DateFormat
import android.view.View
import android.widget.CompoundButton
import android.widget.AdapterView
import android.widget.ArrayAdapter
import androidx.appcompat.widget.Toolbar
import ca.pkay.rcloneexplorer.Items.Task
import ca.pkay.rcloneexplorer.Items.Trigger
import ca.pkay.rcloneexplorer.Services.TriggerService

class TriggerActivity : AppCompatActivity() {

    companion object {
        const val ID_EXTRA = "TRIGGER_EDIT_ID"
        private const val REQUEST_CODE_WATCH_PATH = 501
        private const val REQUEST_CODE_LOCATION_PERM = 502
    }

    private lateinit var mTrigger: Trigger
    private lateinit var dbHandler: DatabaseHandler
    private var mTaskList: List<Task> = ArrayList()

    private lateinit var mCardInterval: CardView
    private lateinit var mCardWeekday: CardView
    private lateinit var mCardTime: CardView
    private lateinit var mCardEventOptions: CardView

    private lateinit var mTitle: EditText
    private lateinit var mEnabled: CheckBox
    private lateinit var mType: Spinner
    private lateinit var mInterval: Spinner

    private lateinit var mWifiSsidContainer: LinearLayout
    private lateinit var mWifiSsidEdit: EditText
    private lateinit var mPickCurrentWifiButton: Button
    private lateinit var mRequireChargingCheckBox: CheckBox
    private lateinit var mWatchPathContainer: LinearLayout
    private lateinit var mWatchPathEdit: EditText
    private lateinit var mClearWatchPathButton: Button
    private lateinit var mDebounceSpinner: Spinner

    private lateinit var mWeekdayMon: CheckBox
    private lateinit var mWeekdayTue: CheckBox
    private lateinit var mWeekdayWed: CheckBox
    private lateinit var mWeekdayThu: CheckBox
    private lateinit var mWeekdayFri: CheckBox
    private lateinit var mWeekdaySat: CheckBox
    private lateinit var mWeekdaySun: CheckBox

    private lateinit var mTargetDropdown: Spinner
    private lateinit var mTimepicker: TimePicker


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ActivityHelper.applyTheme(this)
        setContentView(R.layout.activity_trigger)
        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        val actionBar = supportActionBar
        actionBar?.setDisplayHomeAsUpEnabled(true)


        mCardInterval = findViewById(R.id.intervalCard)
        mCardWeekday = findViewById(R.id.weekdaysCard)
        mCardTime = findViewById(R.id.timeCard)
        mCardEventOptions = findViewById(R.id.eventOptionsCard)
        mTitle = findViewById(R.id.trigger_name_edit)
        mEnabled = findViewById(R.id.cb_is_enabled)
        mType = findViewById(R.id.triggerType)
        mInterval = findViewById(R.id.spinnerIntervals)
        mWifiSsidContainer = findViewById(R.id.trigger_wifi_ssid_container)
        mWifiSsidEdit = findViewById(R.id.trigger_wifi_ssid_edit)
        mPickCurrentWifiButton = findViewById(R.id.trigger_pick_current_wifi_btn)
        mRequireChargingCheckBox = findViewById(R.id.trigger_require_charging_cb)
        mWatchPathContainer = findViewById(R.id.trigger_watch_path_container)
        mWatchPathEdit = findViewById(R.id.trigger_watch_path_edit)
        mClearWatchPathButton = findViewById(R.id.trigger_clear_watch_path_btn)
        mDebounceSpinner = findViewById(R.id.trigger_debounce_spinner)

        mWeekdayMon = findViewById(R.id.trigger_cb_monday)
        mWeekdayTue = findViewById(R.id.trigger_cb_tuesday)
        mWeekdayWed = findViewById(R.id.trigger_cb_wednesday)
        mWeekdayThu = findViewById(R.id.trigger_cb_thursday)
        mWeekdayFri = findViewById(R.id.trigger_cb_friday)
        mWeekdaySat = findViewById(R.id.trigger_cb_saturday)
        mWeekdaySun = findViewById(R.id.trigger_cb_sunday)
        mTimepicker = findViewById(R.id.trigger_time)
        mTargetDropdown = findViewById(R.id.trigger_targets)

        dbHandler = DatabaseHandler(this)
        mTaskList = dbHandler.allTasks

        mTrigger = Trigger(Trigger.TRIGGER_ID_DOESNTEXIST)
        val extras = intent.extras
        if (extras != null) {
            val triggerId = extras.getLong(ID_EXTRA, 0L)
            if (triggerId != 0L) {
                val notNullTrigger = dbHandler.getTrigger(triggerId)
                if (notNullTrigger == null) {
                    Toasty.error(
                        this,
                        this.resources.getString(R.string.triggeractivity_trigger_not_found)
                    ).show()
                    finish()
                    return
                }
                mTrigger = notNullTrigger
            }
        }
        
        val saveButton = findViewById<FloatingActionButton>(R.id.saveButton)
        saveButton.setOnClickListener { saveTrigger() }
        setUpTargetsDropdown()

        mTitle.setText(mTrigger.title)
        mEnabled.isChecked = mTrigger.isEnabled
        mWifiSsidEdit.setText(mTrigger.wifiSsid)
        mRequireChargingCheckBox.isChecked = mTrigger.requireCharging
        mWatchPathEdit.setText(mTrigger.watchPath)
        val debounceIdx = Trigger.DEBOUNCE_PRESETS.indexOf(mTrigger.debounceSeconds).let {
            if (it >= 0) it else 1
        }
        mDebounceSpinner.setSelection(debounceIdx)

        mPickCurrentWifiButton.setOnClickListener { onPickCurrentWifiClicked() }
        mWatchPathEdit.setOnClickListener {
            val pickerIntent = Intent(this.applicationContext, FilePicker::class.java)
            pickerIntent.putExtra(FilePicker.FILE_PICKER_PICK_DESTINATION_TYPE, true)
            startActivityForResult(pickerIntent, REQUEST_CODE_WATCH_PATH)
        }
        mClearWatchPathButton.setOnClickListener {
            mTrigger.watchPath = ""
            mWatchPathEdit.setText("")
        }

        // Todo: use KTX Extensions. https://stackoverflow.com/a/60409004
        mTitle.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable) {}
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
                mTrigger.title = s.toString()
            }
        })

        mEnabled.setOnCheckedChangeListener { _: CompoundButton?, isChecked: Boolean ->
            mTrigger.isEnabled = isChecked
        }

        val initialTriggerType = mTrigger.type.coerceIn(
            Trigger.TRIGGER_TYPE_SCHEDULE,
            Trigger.TRIGGER_TYPE_FILE_CHANGE
        )
        mType.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                mTrigger.type = pos.coerceIn(
                    Trigger.TRIGGER_TYPE_SCHEDULE,
                    Trigger.TRIGGER_TYPE_FILE_CHANGE
                )

                //update ui here, because typechanges also changes displayed items.
                updateUiFromTrigger()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        //restore initial triggerstate here
        mType.setSelection(initialTriggerType)
        mWeekdayMon.setOnCheckedChangeListener { _: CompoundButton?, isChecked: Boolean ->
            mTrigger.setEnabledAtDay(
                Trigger.TRIGGER_DAY_MON, isChecked
            )
        }
        mWeekdayTue.setOnCheckedChangeListener { _: CompoundButton?, isChecked: Boolean ->
            mTrigger.setEnabledAtDay(
                Trigger.TRIGGER_DAY_TUE, isChecked
            )
        }
        mWeekdayWed.setOnCheckedChangeListener { _: CompoundButton?, isChecked: Boolean ->
            mTrigger.setEnabledAtDay(
                Trigger.TRIGGER_DAY_WED, isChecked
            )
        }
        mWeekdayThu.setOnCheckedChangeListener { _: CompoundButton?, isChecked: Boolean ->
            mTrigger.setEnabledAtDay(
                Trigger.TRIGGER_DAY_THU, isChecked
            )
        }
        mWeekdayFri.setOnCheckedChangeListener { _: CompoundButton?, isChecked: Boolean ->
            mTrigger.setEnabledAtDay(
                Trigger.TRIGGER_DAY_FRI, isChecked
            )
        }
        mWeekdaySat.setOnCheckedChangeListener { _: CompoundButton?, isChecked: Boolean ->
            mTrigger.setEnabledAtDay(
                Trigger.TRIGGER_DAY_SAT, isChecked
            )
        }
        mWeekdaySun.setOnCheckedChangeListener { _: CompoundButton?, isChecked: Boolean ->
            mTrigger.setEnabledAtDay(
                Trigger.TRIGGER_DAY_SUN, isChecked
            )
        }
        mTimepicker.setOnTimeChangedListener { _: TimePicker?, hourOfDay: Int, minute: Int ->
            mTrigger.time = hourOfDay * 60 + minute
        }

        mInterval.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                if (mTrigger.type != Trigger.TRIGGER_TYPE_INTERVAL) {
                    return
                }
                when (pos) {
                    0 -> mTrigger.time = 15
                    1 -> mTrigger.time = 30
                    3 -> mTrigger.time = 120
                    2 -> mTrigger.time = 60
                    else -> mTrigger.time = 60
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        mTargetDropdown.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                mTrigger.triggerTarget = mTaskList[pos].id
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        updateUiFromTrigger()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CODE_WATCH_PATH && data != null) {
            val selectedPath = data.getStringExtra(FilePicker.FILE_PICKER_RESULT)?.trim() ?: ""
            if (selectedPath.isNotEmpty()) {
                mTrigger.watchPath = selectedPath
                mWatchPathEdit.setText(selectedPath)
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CODE_LOCATION_PERM) {
            if (grantResults.any { it == PackageManager.PERMISSION_GRANTED }) {
                fillCurrentWifiSsid()
            } else {
                Toasty.error(this, getString(R.string.trigger_wifi_permission_needed)).show()
            }
        }
    }

    private fun onPickCurrentWifiClicked() {
        val hasFine = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasFine) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                REQUEST_CODE_LOCATION_PERM
            )
            return
        }
        fillCurrentWifiSsid()
    }

    private fun fillCurrentWifiSsid() {
        val currentSsid = WifiConnectivitiyUtil.getCurrentWifiSsid(this)
        if (currentSsid.isEmpty()) {
            Toasty.info(this, getString(R.string.trigger_wifi_ssid_unavailable)).show()
            return
        }
        val existing = mWifiSsidEdit.text.toString().trim()
        val existingList = EventTriggerUtils.parseSsidList(existing)
        if (existing.isEmpty()) {
            mWifiSsidEdit.setText(currentSsid)
        } else if (!existingList.contains(currentSsid)) {
            mWifiSsidEdit.setText("${existing.trimEnd(',', '，', ' ')}, $currentSsid")
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    /**
     * Set up Task-Target Dropdown
     */
    private fun setUpTargetsDropdown() {
        val items = arrayOfNulls<String>(this.mTaskList.size)
        for (i in this.mTaskList.indices) {
            items[i] = this.mTaskList[i].title
        }
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, items)
        mTargetDropdown.adapter = adapter
    }

    private fun updateUiFromTrigger() {
        if (DateFormat.is24HourFormat(this)) {
            mTimepicker.setIs24HourView(true)
        }
        mCardInterval.visibility = View.GONE
        mCardWeekday.visibility = View.GONE
        mCardTime.visibility = View.GONE
        mCardEventOptions.visibility = View.GONE

        // seconds if time is schedule, otherwise minutes (as in interval).
        val timeValue = mTrigger.time
        when (mTrigger.type) {
            Trigger.TRIGGER_TYPE_SCHEDULE -> {
                mCardWeekday.visibility = View.VISIBLE
                mCardTime.visibility = View.VISIBLE
                mWeekdayMon.isChecked = mTrigger.isEnabledAtDay(Trigger.TRIGGER_DAY_MON)
                mWeekdayTue.isChecked = mTrigger.isEnabledAtDay(Trigger.TRIGGER_DAY_TUE)
                mWeekdayWed.isChecked = mTrigger.isEnabledAtDay(Trigger.TRIGGER_DAY_WED)
                mWeekdayThu.isChecked = mTrigger.isEnabledAtDay(Trigger.TRIGGER_DAY_THU)
                mWeekdayFri.isChecked = mTrigger.isEnabledAtDay(Trigger.TRIGGER_DAY_FRI)
                mWeekdaySat.isChecked = mTrigger.isEnabledAtDay(Trigger.TRIGGER_DAY_SAT)
                mWeekdaySun.isChecked = mTrigger.isEnabledAtDay(Trigger.TRIGGER_DAY_SUN)
                mTimepicker.hour = (timeValue / 60).coerceIn(0, 23)
                mTimepicker.minute = (timeValue % 60).coerceIn(0, 59)
            }
            Trigger.TRIGGER_TYPE_INTERVAL -> {
                mCardInterval.visibility = View.VISIBLE
                when (timeValue) {
                    15 -> mInterval.setSelection(0)
                    30 -> mInterval.setSelection(1)
                    120 -> mInterval.setSelection(3)
                    60 -> mInterval.setSelection(2)
                    else -> mInterval.setSelection(2)
                }
            }
            Trigger.TRIGGER_TYPE_CHARGING -> {
                mCardEventOptions.visibility = View.VISIBLE
                mWifiSsidContainer.visibility = View.VISIBLE
                mRequireChargingCheckBox.visibility = View.GONE
                mWatchPathContainer.visibility = View.GONE
            }
            Trigger.TRIGGER_TYPE_WIFI_SSID -> {
                mCardEventOptions.visibility = View.VISIBLE
                mWifiSsidContainer.visibility = View.VISIBLE
                mRequireChargingCheckBox.visibility = View.VISIBLE
                mWatchPathContainer.visibility = View.GONE
            }
            Trigger.TRIGGER_TYPE_FILE_CHANGE -> {
                mCardEventOptions.visibility = View.VISIBLE
                mWifiSsidContainer.visibility = View.VISIBLE
                mRequireChargingCheckBox.visibility = View.VISIBLE
                mWatchPathContainer.visibility = View.VISIBLE
            }
        }

        //Todo properly populate the fields
        for (task in mTaskList) {
            if (task.id == mTrigger.triggerTarget) {
                mTargetDropdown.setSelection(mTaskList.indexOf(task))
            }
        }
    }

    private fun checkTaskExistence(): Boolean {
        if (mTaskList.isEmpty()) {
            Toasty.error(this, this.resources.getString(R.string.trigger_save_notasks)).show()
            return false
        }
        return true
    }

    private fun saveTrigger() {
        // check if title is set
        if (mTrigger.title.isBlank()) {
            Toasty.error(this, this.resources.getString(R.string.trigger_save_notitle)).show()
            return
        }

        // check if target task is set
        if (!checkTaskExistence()) {
            return
        }

        mTrigger.wifiSsid = mWifiSsidEdit.text.toString().trim()
        mTrigger.requireCharging = mRequireChargingCheckBox.isChecked
        mTrigger.watchPath = mWatchPathEdit.text.toString().trim()
        mTrigger.debounceSeconds = Trigger.DEBOUNCE_PRESETS.getOrElse(mDebounceSpinner.selectedItemPosition) {
            Trigger.DEFAULT_DEBOUNCE_SECONDS
        }

        if (mTrigger.type == Trigger.TRIGGER_TYPE_WIFI_SSID &&
            EventTriggerUtils.parseSsidList(mTrigger.wifiSsid).isEmpty()
        ) {
            Toasty.error(this, getString(R.string.trigger_wifi_ssid_required)).show()
            return
        }

        if (mTrigger.id == Trigger.TRIGGER_ID_DOESNTEXIST) {
            mTrigger = dbHandler.createTrigger(mTrigger)
        } else {
            dbHandler.updateTrigger(mTrigger)
        }
        TriggerService(this).queueSingleTrigger(mTrigger)
        if (mTrigger.isEnabled &&
            mTrigger.isEventTrigger() &&
            EventTriggerUtils.parseSsidList(mTrigger.wifiSsid).isNotEmpty() &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) {
            Toasty.info(this, getString(R.string.trigger_bg_location_hint), Toasty.LENGTH_LONG).show()
        }
        finish()
    }
}