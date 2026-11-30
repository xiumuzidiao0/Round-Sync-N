package ca.pkay.rcloneexplorer.Activities

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.MenuItem
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.appcompat.widget.Toolbar
import androidx.fragment.app.Fragment
import ca.pkay.rcloneexplorer.BuildConfig
import ca.pkay.rcloneexplorer.Database.DatabaseHandler
import ca.pkay.rcloneexplorer.FilePicker
import ca.pkay.rcloneexplorer.Fragments.FolderSelectorCallback
import ca.pkay.rcloneexplorer.Fragments.RemoteFolderPickerFragment
import ca.pkay.rcloneexplorer.Items.Filter
import ca.pkay.rcloneexplorer.Items.RemoteItem
import ca.pkay.rcloneexplorer.Items.SyncDirectionObject
import ca.pkay.rcloneexplorer.Items.Task
import ca.pkay.rcloneexplorer.R
import ca.pkay.rcloneexplorer.Rclone
import ca.pkay.rcloneexplorer.Services.EventTriggerCoordinator
import ca.pkay.rcloneexplorer.SpinnerAdapters.FilterSpinnerAdapter
import ca.pkay.rcloneexplorer.util.ActivityHelper
import ca.pkay.rcloneexplorer.util.BackupDirValidationError
import ca.pkay.rcloneexplorer.util.BisyncStateHelper
import ca.pkay.rcloneexplorer.util.SyncCommandBuilder
import com.google.android.material.floatingactionbutton.FloatingActionButton
import es.dmoral.toasty.Toasty
import java.io.UnsupportedEncodingException
import java.net.URLDecoder

class TaskActivity : AppCompatActivity(), FolderSelectorCallback{


    private lateinit var rcloneInstance: Rclone
    private lateinit var dbHandler: DatabaseHandler

    private lateinit var syncDescription: TextView
    private lateinit var remotePath: EditText
    private lateinit var localPath: EditText
    private lateinit var remoteDropdown: Spinner
    private lateinit var sourceRemoteDropdown: Spinner
    private lateinit var labelLocalView: TextView
    private lateinit var btnSourceModeLocal: Button
    private lateinit var btnSourceModeRemote: Button
    private lateinit var syncDirection: Spinner
    private lateinit var fab: FloatingActionButton

    private lateinit var switchWifi: Switch
    private lateinit var switchMD5sum: Switch

    private lateinit var unidirectionalOptionsContainer: LinearLayout
    private lateinit var bisyncOptionsContainer: LinearLayout
    private lateinit var overwriteModeSpinner: Spinner
    private lateinit var conflictResolveSpinner: Spinner
    private lateinit var conflictLoserSpinner: Spinner
    private lateinit var transfersSpinner: Spinner
    private lateinit var bwLimitField: EditText
    private lateinit var bwLimitPresetButton: Button
    private lateinit var switchDryRun: Switch
    private lateinit var backupDirField: EditText


    private lateinit var filterDropdown: Spinner
    private lateinit var createNewFilterButton: Button
    private lateinit var switchDeleteExcluded: Switch


    private lateinit var onFailDropdown: Spinner
    private lateinit var onSuccessDropdown: Spinner


    private lateinit var filterOptionsButton: ImageButton


    private var existingTask: Task? = null
    private var prefillTitle: String? = null
    private var prefillLocalPath: String? = null
    private var prefillRemoteName: String? = null
    private var prefillRemotePath: String? = null
    private var prefillDirection: Int? = null
    private var prefillWifiOnly: Boolean? = null
    private var remotePathHolder = ""
    private var sourceRemotePathHolder = ""
    private var sourceIsRemote = false
    private var sourceRemoteInitialized = false
    private var activeRemotePickerTarget = PICKER_TARGET_REMOTE
    private var selectedFilter: Filter? = null



    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQUEST_CODE_FP_LOCAL -> {
                if (data != null) {
                    localPath.setText(data.getStringExtra(FilePicker.FILE_PICKER_RESULT))
                }
                localPath.clearFocus()
            }
            REQUEST_CODE_FP_REMOTE -> if (data != null) {
                var path = data.data.toString()
                try {
                    path = URLDecoder.decode(path, "UTF-8")
                } catch (e: UnsupportedEncodingException) {
                }

                // Todo: check if this provider is still valid; search other occurences
                Log.e("TaskActivity provider", "recieved path: $path")
                val provider = "content://${BuildConfig.VCP_AUTHORITY}/tree/rclone/remotes/"
                if (path.startsWith(provider)) {
                    val parts = path.substring(provider.length).split(":").toTypedArray()
                    remotePath.setText(parts[1])
                    var i = 0
                    for (remote in remoteItems) {
                        if (remote == parts[0]) {
                            remoteDropdown.setSelection(i)
                        }
                        i++
                    }
                } else {
                    Toasty.error(this, "This Remote is not a RCX-Remote.").show()
                }
            }
            REQUEST_CODE_FILTER -> if (data != null) {
                val filterId = data.getLongExtra(FilterActivity.SAVED_FILTER_ID_EXTRA, -1)
                if(filterId >= 0) {
                    selectFilter(filterId)
                }
            }
        }
        fab.visibility = View.VISIBLE
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ActivityHelper.applyTheme(this)
        setContentView(R.layout.activity_task)
        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        val actionBar = supportActionBar
        actionBar?.setDisplayHomeAsUpEnabled(true)

        remotePath = findViewById(R.id.task_remote_path_textfield)
        localPath = findViewById(R.id.task_local_path_textfield)
        remoteDropdown = findViewById(R.id.task_remote_spinner)
        sourceRemoteDropdown = findViewById(R.id.task_source_remote_spinner)
        labelLocalView = findViewById(R.id.label_local)
        btnSourceModeLocal = findViewById(R.id.btn_source_mode_local)
        btnSourceModeRemote = findViewById(R.id.btn_source_mode_remote)
        syncDirection = findViewById(R.id.task_direction_spinner)
        syncDescription = findViewById(R.id.descriptionSyncDirection)
        filterDropdown = findViewById(R.id.task_filter_spinner)
        switchDeleteExcluded = findViewById(R.id.task_exclude_delete_toggle)
        onFailDropdown = findViewById(R.id.task_onFail_spinner)
        onSuccessDropdown = findViewById(R.id.task_onSuccess_spinner)
        fab = findViewById(R.id.saveButton)
        switchWifi = findViewById(R.id.task_wifionly)
        switchMD5sum = findViewById(R.id.task_md5sum)
        unidirectionalOptionsContainer = findViewById(R.id.task_unidirectional_options_container)
        bisyncOptionsContainer = findViewById(R.id.task_bisync_options_container)
        overwriteModeSpinner = findViewById(R.id.task_overwrite_mode_spinner)
        conflictResolveSpinner = findViewById(R.id.task_conflict_resolve_spinner)
        conflictLoserSpinner = findViewById(R.id.task_conflict_loser_spinner)
        transfersSpinner = findViewById(R.id.task_transfers_spinner)
        bwLimitField = findViewById(R.id.task_bw_limit_textfield)
        bwLimitPresetButton = findViewById(R.id.task_bw_limit_preset_button)
        switchDryRun = findViewById(R.id.task_dry_run_switch)
        backupDirField = findViewById(R.id.task_backup_dir_textfield)

        rcloneInstance = Rclone(this)
        dbHandler = DatabaseHandler(this)
        val extras = intent.extras
        val taskId: Long
        if (extras != null) {
            taskId = extras.getLong(ID_EXTRA)
            if (taskId != 0L) {
                existingTask = dbHandler.getTask(taskId)
                if (existingTask == null) {
                    Toasty.error(
                        this,
                        this.resources.getString(R.string.taskactivity_task_not_found)
                    ).show()
                    finish()
                }
            } else {
                prefillTitle = extras.getString(EXTRA_PREFILL_TITLE)
                prefillLocalPath = extras.getString(EXTRA_PREFILL_LOCAL_PATH)
                prefillRemoteName = extras.getString(EXTRA_PREFILL_REMOTE_NAME)
                prefillRemotePath = extras.getString(EXTRA_PREFILL_REMOTE_PATH)
                if (extras.containsKey(EXTRA_PREFILL_DIRECTION)) {
                    prefillDirection = extras.getInt(EXTRA_PREFILL_DIRECTION)
                }
                if (extras.containsKey(EXTRA_PREFILL_WIFI_ONLY)) {
                    prefillWifiOnly = extras.getBoolean(EXTRA_PREFILL_WIFI_ONLY)
                }
            }
        }
        val fab = findViewById<FloatingActionButton>(R.id.saveButton)
        fab.setOnClickListener {
            //Todo fix error when no remotes are available
            if (existingTask == null) {
                saveTask()
            } else {
                persistTaskChanges()
            }
        }

        filterOptionsButton = findViewById(R.id.task_edit_filter_options_button)
        filterOptionsButton.setOnClickListener {
            val filter = if(filterDropdown.selectedItemPosition > 0 && filterDropdown.selectedItemPosition < filterDropdown.count) filterItems[filterDropdown.selectedItemPosition - 1] else null
            showFilterMenu(filterOptionsButton, filter)
        }
        createNewFilterButton = findViewById(R.id.task_edit_filter_add_button)
        createNewFilterButton.setOnClickListener {
            openFilterActivity()
        }

        findViewById<TextView>(R.id.task_title_textfield).text = existingTask?.title ?: prefillTitle ?: ""
        switchWifi.isChecked = existingTask?.wifionly ?: prefillWifiOnly ?: false
        switchMD5sum.isChecked = existingTask?.md5sum ?: false
        switchDeleteExcluded.isChecked = existingTask?.deleteExcluded ?: false
        prepareAdvancedPolicyControls()
        prepareSyncDirectionDropdown()
        prepareLocal()
        prepareRemote()
        prepareFilterDropdown()
        prepareOnFailDropdown()
        prepareOnSuccessDropdown()
    }

    private val remoteItems: Array<String?>
        get() {
            val remotes = arrayOfNulls<String>(rcloneInstance.remotes.size)
            for (i in rcloneInstance.remotes.indices) {
                remotes[i] = rcloneInstance.remotes[i].name
            }
            return remotes
        }

    private val taskListWithNone: ArrayList<TaskNameIdPair>
        get() {
            val tasks = dbHandler.allTasks
            val list = ArrayList<TaskNameIdPair>()
            list.add(TaskNameIdPair(-1, getString(R.string.task_followup_none)))
            tasks.forEach{
                list.add(TaskNameIdPair(it.id, it.title))
            }
            return list
        }



    private val filterItems: List<Filter>
        get() {
            return dbHandler.allFilters
        }


    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun persistTaskChanges() {
        val oldTask = existingTask ?: return
        val updatedTask = getTaskValues(oldTask.id)
        if (updatedTask != null) {
            val endpointsChanged = oldTask.localPath != updatedTask.localPath ||
                oldTask.remotePath != updatedTask.remotePath ||
                oldTask.remoteId != updatedTask.remoteId ||
                SyncDirectionObject.isBidirectional(oldTask.direction) != SyncDirectionObject.isBidirectional(updatedTask.direction)
            if (endpointsChanged) {
                BisyncStateHelper.clearTaskState(this, updatedTask.id)
            }
            dbHandler.updateTask(updatedTask)
            EventTriggerCoordinator.syncEventTriggers(this)
            finish()
        }
    }

    private fun saveTask() {
        val newTask = getTaskValues(0)
        if (newTask != null) {
            dbHandler.createTask(newTask)
            finish()
        }
    }

    private fun getTaskValues(id: Long): Task? {
        val taskToPopulate = Task(id)
        taskToPopulate.title = findViewById<EditText>(R.id.task_title_textfield).text.toString()
        val remotename = remoteDropdown.selectedItem?.toString() ?: ""
        if (remotename.isEmpty()) {
            Toasty.error(
                this.applicationContext,
                getString(R.string.task_data_validation_error_no_remote_path),
                Toast.LENGTH_SHORT,
                true
            ).show()
            return null
        }
        taskToPopulate.remoteId = remotename
        var direction = SyncDirectionObject.directionFromSpinnerPosition(syncDirection.selectedItemPosition)
        if (existingTask?.direction == SyncDirectionObject.SYNC_BIDIRECTIONAL_INITIAL &&
            direction == SyncDirectionObject.SYNC_BIDIRECTIONAL
        ) {
            direction = SyncDirectionObject.SYNC_BIDIRECTIONAL_INITIAL
        }
        for (ri in rcloneInstance.remotes) {
            if (ri.name == taskToPopulate.remoteId) {
                taskToPopulate.remoteType = ri.type
            }
        }
        taskToPopulate.remotePath = remotePath.text.toString().trim()
        taskToPopulate.direction = direction

        taskToPopulate.wifionly = switchWifi.isChecked
        taskToPopulate.md5sum = switchMD5sum.isChecked
        taskToPopulate.deleteExcluded = switchDeleteExcluded.isChecked
        taskToPopulate.overwriteMode = overwriteModeSpinner.selectedItemPosition.coerceIn(0, 2)
        taskToPopulate.conflictResolve = Task.CONFLICT_RESOLVE_VALUES.getOrElse(conflictResolveSpinner.selectedItemPosition) {
            Task.CONFLICT_RESOLVE_NONE
        }
        taskToPopulate.conflictLoser = Task.CONFLICT_LOSER_VALUES.getOrElse(conflictLoserSpinner.selectedItemPosition) {
            Task.CONFLICT_LOSER_NUM
        }
        taskToPopulate.transfers = Task.TRANSFER_PRESETS.getOrElse(transfersSpinner.selectedItemPosition) {
            Task.TASK_TRANSFERS_DEFAULT
        }
        val rawBwLimit = bwLimitField.text.toString()
        if (!SyncCommandBuilder.isValidBwLimit(rawBwLimit)) {
            Toasty.error(
                this.applicationContext,
                getString(R.string.task_bw_limit_invalid),
                Toast.LENGTH_LONG,
                true
            ).show()
            return null
        }
        taskToPopulate.bwLimit = SyncCommandBuilder.normalizeBwLimit(rawBwLimit)
        taskToPopulate.dryRun = switchDryRun.isChecked
        taskToPopulate.backupDir = backupDirField.text.toString().trim()
        taskToPopulate.filterId = if(filterDropdown.selectedItemPosition == 0 || filterDropdown.selectedItemPosition == -1) null else filterItems[filterDropdown.selectedItemPosition - 1].id
        taskToPopulate.onFailFollowup = (onFailDropdown.selectedItem as TaskNameIdPair).id
        taskToPopulate.onSuccessFollowup = (onSuccessDropdown.selectedItem as TaskNameIdPair).id

        existingTask?.let { old ->
            taskToPopulate.lastRunTime = old.lastRunTime
            taskToPopulate.lastRunStatus = old.lastRunStatus
            taskToPopulate.lastRunTransferred = old.lastRunTransferred
            taskToPopulate.lastRunBytes = old.lastRunBytes
            taskToPopulate.lastRunDurationMs = old.lastRunDurationMs
        }

        if (sourceIsRemote) {
            val srcRemote = sourceRemoteDropdown.selectedItem?.toString() ?: ""
            val rawInner = localPath.text.toString().trim()
            if (srcRemote.isEmpty() || rawInner.isEmpty()) {
                Toasty.error(
                    this.applicationContext,
                    getString(R.string.task_data_validation_error_no_local_path),
                    Toast.LENGTH_SHORT,
                    true
                ).show()
                return null
            }
            val srcItem = rcloneInstance.getRemoteItemFromName(srcRemote)
            val srcLocalPrefix = if (srcItem != null && srcItem.isRemoteType(RemoteItem.LOCAL)) {
                Rclone.getLocalRemotePathPrefix(srcItem, this) + "/"
            } else {
                ""
            }
            val cleanInner = if (rawInner == "//$srcRemote") "" else rawInner
            taskToPopulate.localPath = "$srcRemote:$srcLocalPrefix$cleanInner"
        } else {
            taskToPopulate.localPath = localPath.text.toString().trim()
        }

        // Verify if data is completed
        if (taskToPopulate.localPath.isEmpty()) {
            Toasty.error(
                this.applicationContext,
                getString(R.string.task_data_validation_error_no_local_path),
                Toast.LENGTH_SHORT,
                true
            ).show()
            return null
        }
        if (taskToPopulate.remotePath.isEmpty()) {
            Toasty.error(
                this.applicationContext,
                getString(R.string.task_data_validation_error_no_remote_path),
                Toast.LENGTH_SHORT,
                true
            ).show()
            return null
        }

        val selectedRemoteItem = rcloneInstance.getRemoteItemFromName(remotename)
        val localRemotePath = if (selectedRemoteItem != null && selectedRemoteItem.isRemoteType(RemoteItem.LOCAL)) {
            Rclone.getLocalRemotePathPrefix(selectedRemoteItem, this) + "/"
        } else {
            ""
        }
        val remotePathStr = taskToPopulate.remotePath
        val remoteSection = if (remotePathStr == "//$remotename") {
            "$remotename:$localRemotePath"
        } else {
            "$remotename:$localRemotePath$remotePathStr"
        }
        if (taskToPopulate.localPath == remoteSection) {
            Toasty.error(
                this.applicationContext,
                getString(R.string.dual_pane_quick_backup_same_folder),
                Toast.LENGTH_LONG,
                true
            ).show()
            return null
        }
        val backupError = SyncCommandBuilder.validateBackupDir(
            direction = direction,
            remoteName = remotename,
            localRemotePath = localRemotePath,
            remoteSection = remoteSection,
            localPath = taskToPopulate.localPath,
            rawBackupDir = taskToPopulate.backupDir
        )
        if (backupError != null) {
            val msgRes = when (backupError) {
                BackupDirValidationError.REMOTE_SPEC_NOT_ALLOWED_FOR_LOCAL_DEST -> R.string.task_backup_dir_error_remote_for_local
                BackupDirValidationError.UNRESOLVABLE_LOCAL_PATH -> R.string.task_backup_dir_error_invalid_local
                BackupDirValidationError.OVERLAPS_SYNC_FOLDER -> R.string.task_backup_dir_error_overlap
            }
            Toasty.error(this.applicationContext, getString(msgRes), Toast.LENGTH_LONG, true).show()
            return null
        }

        return taskToPopulate
    }

    private fun startRemotePicker(remote: RemoteItem, initialPath: String) {
        val fragment: Fragment = RemoteFolderPickerFragment.newInstance(remote, this, initialPath)
        val transaction = supportFragmentManager.beginTransaction()
        transaction.replace(R.id.create_task_layout, fragment, "FILE_EXPLORER_FRAGMENT_TAG")
        transaction.addToBackStack("FILE_EXPLORER_FRAGMENT_TAG")
        transaction.commit()
        fab.visibility = View.GONE
    }

    override fun selectFolder(path: String) {
        if (activeRemotePickerTarget == PICKER_SOURCE_REMOTE) {
            sourceRemotePathHolder = path
            localPath.setText(path)
        } else {
            remotePathHolder = path
            remotePath.setText(remotePathHolder)
        }
        fab.visibility = View.VISIBLE
    }

    private fun selectFilter(filterId: Long) {
        prepareFilterDropdown()

        for ((i, filter) in filterItems.withIndex()) {
            if (filter.id == filterId) {
                filterDropdown.setSelection(i + 1)
            }
        }
    }

    private fun switchSourceMode(remoteMode: Boolean, clearMismatchPath: Boolean) {
        localPath.clearFocus()
        if (remoteMode && remoteItems.isEmpty()) {
            Toasty.error(this, getString(R.string.task_data_validation_error_no_remote_path), Toast.LENGTH_SHORT, true).show()
            sourceIsRemote = false
            sourceRemoteDropdown.visibility = View.GONE
            labelLocalView.setText(R.string.task_edit_label_local)
            localPath.setHint(R.string.task_edit_hint_local)
            btnSourceModeLocal.alpha = 1.0f
            btnSourceModeRemote.alpha = 0.55f
            return
        }
        sourceIsRemote = remoteMode
        if (remoteMode) {
            sourceRemoteDropdown.visibility = View.VISIBLE
            labelLocalView.setText(R.string.task_edit_label_source_remote)
            localPath.setHint(R.string.task_edit_hint_remote)
            btnSourceModeLocal.alpha = 0.55f
            btnSourceModeRemote.alpha = 1.0f
            if (clearMismatchPath && SyncCommandBuilder.isExplicitLocalAbsolutePath(localPath.text.toString())) {
                localPath.setText("")
            }
        } else {
            sourceRemoteDropdown.visibility = View.GONE
            labelLocalView.setText(R.string.task_edit_label_local)
            localPath.setHint(R.string.task_edit_hint_local)
            btnSourceModeLocal.alpha = 1.0f
            btnSourceModeRemote.alpha = 0.55f
            if (clearMismatchPath && !SyncCommandBuilder.isExplicitLocalAbsolutePath(localPath.text.toString())) {
                localPath.setText("")
            }
        }
    }

    private fun prepareLocal() {
        val rawInitial = existingTask?.localPath ?: prefillLocalPath ?: ""
        val availableRemotes = remoteItems
        sourceRemoteDropdown.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, availableRemotes)

        val isInitialRemote = rawInitial.contains(":")
        val initialSourceRemote = if (isInitialRemote) rawInitial.substringBefore(":") else null
        sourceRemotePathHolder = if (isInitialRemote) {
            rawInitial.substringAfter(":").ifEmpty { "//$initialSourceRemote" }
        } else {
            ""
        }

        if (initialSourceRemote != null) {
            for ((i, remote) in availableRemotes.withIndex()) {
                if (remote == initialSourceRemote) {
                    sourceRemoteDropdown.setSelection(i)
                }
            }
        }

        sourceRemoteDropdown.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parentView: AdapterView<*>?, selectedItemView: View?, position: Int, id: Long) {
                val chosen = sourceRemoteDropdown.selectedItem?.toString() ?: return
                if (!sourceRemoteInitialized) {
                    sourceRemoteInitialized = true
                    if (initialSourceRemote == chosen && sourceRemotePathHolder.isNotEmpty()) {
                        localPath.setText(sourceRemotePathHolder)
                    }
                    return
                }
                if (sourceIsRemote) {
                    localPath.setText("")
                }
            }

            override fun onNothingSelected(parentView: AdapterView<*>?) {}
        }

        if (isInitialRemote) {
            localPath.setText(sourceRemotePathHolder)
            switchSourceMode(remoteMode = true, clearMismatchPath = false)
        } else {
            localPath.setText(rawInitial)
            switchSourceMode(remoteMode = false, clearMismatchPath = false)
        }

        btnSourceModeLocal.setOnClickListener {
            switchSourceMode(remoteMode = false, clearMismatchPath = true)
        }
        btnSourceModeRemote.setOnClickListener {
            switchSourceMode(remoteMode = true, clearMismatchPath = true)
        }

        localPath.onFocusChangeListener =
            View.OnFocusChangeListener { _: View?, hasFocus: Boolean ->
                if (!hasFocus) {
                    return@OnFocusChangeListener
                }
                if (sourceIsRemote) {
                    val selectedRemoteName = sourceRemoteDropdown.selectedItem?.toString()
                    if (!selectedRemoteName.isNullOrEmpty()) {
                        val remoteItem = rcloneInstance.getRemoteItemFromName(selectedRemoteName)
                        if (remoteItem != null) {
                            activeRemotePickerTarget = PICKER_SOURCE_REMOTE
                            startRemotePicker(remoteItem, "/")
                        }
                    }
                    localPath.clearFocus()
                } else {
                    val intent = Intent(this.applicationContext, FilePicker::class.java)
                    intent.putExtra(FilePicker.FILE_PICKER_PICK_DESTINATION_TYPE, true)
                    startActivityForResult(intent, REQUEST_CODE_FP_LOCAL)
                }
            }
    }

    private fun prepareRemote() {

        val initialRemoteId = existingTask?.remoteId ?: prefillRemoteName
        remotePathHolder = existingTask?.remotePath ?: prefillRemotePath ?: ""
        remoteDropdown.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, remoteItems)

        if (!initialRemoteId.isNullOrEmpty()) {
            for ((i, remote) in remoteItems.withIndex()) {
                if (remote == initialRemoteId) {
                    remoteDropdown.setSelection(i)
                }
            }
        }

        remoteDropdown.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parentView: AdapterView<*>?, selectedItemView: View?, position: Int, id: Long) {
                remotePath.setText("")
                val remotename = remoteDropdown.selectedItem?.toString() ?: return
                if (initialRemoteId == remotename) {
                    remotePath.setText(remotePathHolder)
                }

            }

            override fun onNothingSelected(parentView: AdapterView<*>?) {}
        }

        // Todo: This will break if the remote changed, but the path did not.
        //       Catch this issue by forcing the path to be emtpy
        remotePath.onFocusChangeListener = View.OnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                return@OnFocusChangeListener
            }
            val selectedRemoteName = remoteDropdown.selectedItem?.toString()
            if (!selectedRemoteName.isNullOrEmpty()) {
                val remoteItem = rcloneInstance.getRemoteItemFromName(selectedRemoteName)
                if (remoteItem != null) {
                    activeRemotePickerTarget = PICKER_TARGET_REMOTE
                    startRemotePicker(remoteItem, "/")
                }
            }
            remotePath.clearFocus()
        }
    }

    private fun prepareOnFailDropdown() {
        onFailDropdown.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, taskListWithNone)
        var i = 0
        var found = 0
        taskListWithNone.forEach{
            if(it.id == (existingTask?.onFailFollowup ?: -1)) {
                found = i
            }
            i++
        }
        onFailDropdown.setSelection(found)

        onFailDropdown.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parentView: AdapterView<*>?, selectedItemView: View, position: Int, id: Long) {
                val pair = parentView?.selectedItem as TaskNameIdPair
                existingTask?.onFailFollowup = pair.id
            }

            override fun onNothingSelected(parentView: AdapterView<*>?) {}
        }
    }

    private fun prepareOnSuccessDropdown() {
        onSuccessDropdown.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, taskListWithNone)
        var i = 0
        var found = 0
        taskListWithNone.forEach{
            if(it.id == (existingTask?.onSuccessFollowup ?: -1)) {
                found = i
            }
            i++
        }
        onSuccessDropdown.setSelection(found)


        onSuccessDropdown.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parentView: AdapterView<*>?, selectedItemView: View, position: Int, id: Long) {
                val pair = parentView?.selectedItem as TaskNameIdPair
                existingTask?.onSuccessFollowup = pair.id
            }

            override fun onNothingSelected(parentView: AdapterView<*>?) {}
        }
    }



    private fun prepareFilterDropdown() {
        val filterList = filterItems.toMutableList()

        if(filterList.isEmpty()) {
            createNewFilterButton.visibility = View.VISIBLE
            filterDropdown.visibility = View.INVISIBLE
        }
        else {
            val titles = mutableListOf<String?>().apply {
                add(getString(R.string.task_edit_filter_nofilter))
                addAll(filterList.map { it.title })
            }

            val adapter = FilterSpinnerAdapter(this, android.R.layout.simple_spinner_dropdown_item, titles)
            filterDropdown.adapter = adapter
            createNewFilterButton.visibility = View.INVISIBLE
            filterDropdown.visibility = View.VISIBLE

            if (existingTask != null) {
                for ((i, filter) in filterList.withIndex()) {
                    if (filter.id == existingTask!!.filterId) {
                        filterDropdown.setSelection(i + 1)
                    }
                }
            }

            filterDropdown.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parentView: AdapterView<*>?, selectedItemView: View, position: Int, id: Long) {
                    selectedFilter = if (position > 0 && position < titles.size) filterItems[position - 1] else null
                }
                override fun onNothingSelected(parentView: AdapterView<*>?) {}
            }
        }
    }

    private fun showFilterMenu(view: View, filter: Filter?) {
        val popupMenu = PopupMenu(this, view)
        popupMenu.menuInflater.inflate(R.menu.filter_item_menu, popupMenu.menu)
        val menu = popupMenu.menu
        for (i in 0 until menu.size()) {
            val menuItem = menu.getItem(i)
            if (menuItem.itemId == R.id.action_edit_filter ||
                    menuItem.itemId == R.id.action_delete_filter) {
                menuItem.isVisible = filter != null
            }
        }
        popupMenu.setOnMenuItemClickListener { item: MenuItem ->
            when (item.itemId) {
                R.id.action_create_new_filter -> {
                    openFilterActivity()
                }
                R.id.action_edit_filter -> {
                    openFilterActivity(filter)
                }
                R.id.action_delete_filter -> {
                    dbHandler.deleteFilter(filter!!.id)
                    filterDropdown.setSelection(0)
                    prepareFilterDropdown()
                }
                else -> return@setOnMenuItemClickListener false
            }
            true
        }
        popupMenu.show()
    }
    private fun openFilterActivity(filter: Filter? = null) {
        val intent = Intent(this, FilterActivity::class.java)
        if(filter != null) {
            intent.putExtra(FilterActivity.ID_EXTRA, filter.id)
        }
        startActivityForResult(intent, REQUEST_CODE_FILTER)
    }

    private fun prepareAdvancedPolicyControls() {
        val overwritePos = (existingTask?.overwriteMode ?: Task.OVERWRITE_DEFAULT).coerceIn(0, 2)
        overwriteModeSpinner.setSelection(overwritePos)

        val resolveIdx = Task.CONFLICT_RESOLVE_VALUES
            .indexOf(existingTask?.conflictResolve ?: Task.CONFLICT_RESOLVE_NONE)
            .coerceAtLeast(0)
        conflictResolveSpinner.setSelection(resolveIdx)

        val loserIdx = Task.CONFLICT_LOSER_VALUES
            .indexOf(existingTask?.conflictLoser ?: Task.CONFLICT_LOSER_NUM)
            .coerceAtLeast(0)
        conflictLoserSpinner.setSelection(loserIdx)

        val transferIdx = Task.TRANSFER_PRESETS
            .indexOf(existingTask?.transfers ?: Task.TASK_TRANSFERS_DEFAULT)
            .coerceAtLeast(0)
        transfersSpinner.setSelection(transferIdx)

        bwLimitField.setText(existingTask?.bwLimit ?: "")
        bwLimitPresetButton.setOnClickListener {
            val labels = arrayOf(
                getString(R.string.task_bw_limit_unlimited),
                "1 MB/s (1M)",
                "2 MB/s (2M)",
                "5 MB/s (5M)",
                "10 MB/s (10M)",
                "20 MB/s (20M)",
                "50 MB/s (50M)"
            )
            val values = arrayOf("", "1M", "2M", "5M", "10M", "20M", "50M")
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog)
                .setTitle(R.string.task_edit_label_bw_limit)
                .setItems(labels) { _, which ->
                    bwLimitField.setText(values[which])
                }
                .show()
        }

        switchDryRun.isChecked = existingTask?.dryRun ?: false
        backupDirField.setText(existingTask?.backupDir ?: "")
    }

    private fun prepareSyncDirectionDropdown() {
        val options = SyncDirectionObject.getOptionsArray(this)
        val directionAdapter =
            ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, options)
        syncDirection.adapter = directionAdapter
        syncDirection.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parentView: AdapterView<*>?,
                selectedItemView: View?,
                position: Int,
                id: Long
            ) {
                val direction = SyncDirectionObject.directionFromSpinnerPosition(position)
                updateSpinnerDescription(direction)
                updatePolicyVisibility(direction)
            }

            override fun onNothingSelected(adapterView: AdapterView<*>?) {}
        }
        val initialDirection = existingTask?.direction ?: prefillDirection ?: SyncDirectionObject.SYNC_LOCAL_TO_REMOTE
        syncDirection.setSelection(SyncDirectionObject.spinnerPositionFromDirection(initialDirection))
        updateSpinnerDescription(initialDirection)
        updatePolicyVisibility(initialDirection)
    }

    private fun updatePolicyVisibility(direction: Int) {
        if (SyncDirectionObject.isBidirectional(direction)) {
            unidirectionalOptionsContainer.visibility = View.GONE
            bisyncOptionsContainer.visibility = View.VISIBLE
            switchDeleteExcluded.visibility = View.GONE
        } else {
            unidirectionalOptionsContainer.visibility = View.VISIBLE
            bisyncOptionsContainer.visibility = View.GONE
            switchDeleteExcluded.visibility = View.VISIBLE
        }
    }

    private fun updateSpinnerDescription(value: Int) {
        var text = getString(R.string.description_sync_direction_sync_toremote)
        when (value) {
            SyncDirectionObject.SYNC_LOCAL_TO_REMOTE -> text =
                getString(R.string.description_sync_direction_sync_toremote)
            SyncDirectionObject.SYNC_REMOTE_TO_LOCAL -> text =
                getString(R.string.description_sync_direction_sync_tolocal)
            SyncDirectionObject.COPY_LOCAL_TO_REMOTE -> text =
                getString(R.string.description_sync_direction_copy_toremote)
            SyncDirectionObject.COPY_REMOTE_TO_LOCAL -> text =
                getString(R.string.description_sync_direction_copy_tolocal)
            SyncDirectionObject.MOVE_LOCAL_TO_REMOTE -> text =
                getString(R.string.description_sync_direction_move_toremote)
            SyncDirectionObject.MOVE_REMOTE_TO_LOCAL -> text =
                getString(R.string.description_sync_direction_move_tolocal)
            SyncDirectionObject.SYNC_BIDIRECTIONAL_INITIAL,
            SyncDirectionObject.SYNC_BIDIRECTIONAL -> text =
                getString(R.string.description_sync_direction_sync_bidirectional)
        }
        syncDescription.text = text
    }

    companion object {
        const val ID_EXTRA = "TASK_EDIT_ID"
        const val EXTRA_PREFILL_TITLE = "TASK_PREFILL_TITLE"
        const val EXTRA_PREFILL_LOCAL_PATH = "TASK_PREFILL_LOCAL_PATH"
        const val EXTRA_PREFILL_REMOTE_NAME = "TASK_PREFILL_REMOTE_NAME"
        const val EXTRA_PREFILL_REMOTE_PATH = "TASK_PREFILL_REMOTE_PATH"
        const val EXTRA_PREFILL_DIRECTION = "TASK_PREFILL_DIRECTION"
        const val EXTRA_PREFILL_WIFI_ONLY = "TASK_PREFILL_WIFI_ONLY"
        const val REQUEST_CODE_FP_LOCAL = 500
        const val REQUEST_CODE_FP_REMOTE = 444
        const val REQUEST_CODE_FILTER = 333
        private const val PICKER_TARGET_REMOTE = 0
        private const val PICKER_SOURCE_REMOTE = 1

    }

    inner class TaskNameIdPair(var id: Long, private var name: String) {
        override fun toString(): String {
            return name
        }
    }
}