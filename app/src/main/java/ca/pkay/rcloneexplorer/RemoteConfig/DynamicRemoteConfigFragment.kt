package ca.pkay.rcloneexplorer.RemoteConfig

import android.app.ActionBar.LayoutParams
import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.Log
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.CheckBox
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.Filter
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.cardview.widget.CardView
import androidx.core.view.setPadding
import androidx.core.view.size
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ca.pkay.rcloneexplorer.R
import ca.pkay.rcloneexplorer.Rclone
import ca.pkay.rcloneexplorer.Rclone.RCLONE_CONFIG_NAME_KEY
import ca.pkay.rcloneexplorer.rclone.Provider
import ca.pkay.rcloneexplorer.rclone.ProviderOption
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import es.dmoral.toasty.Toasty
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors


class DynamicRemoteConfigFragment(
    private val mProviderTitle: String,
    private val optionMap: HashMap<String, String>?,
    private val mPresetOptions: Map<String, String> = emptyMap(),
    private val mPromotedOptionKeys: Set<String> = emptySet()
) : Fragment() {

    private val TAG = "DynamicRemoteConfigFragment"
    private lateinit var mContext: Context
    private var rclone: Rclone? = null

    private var mFormView: ViewGroup? = null
    private var mTitleLabel: TextView? = null
    private var mAuthView: View? = null
    private var mCancelAuthButton: Button? = null
    private var mFinishButton: FloatingActionButton? = null
    private var mRemoteName: EditText? = null
    private var mProvider: Provider? = null
    private var mShowAdvanced = false
    private var mIsEditTask = false
    private var mOptionMap = hashMapOf<String, String>()
    private val mModifiedKeys = HashSet<String>()
    private var mPasswordKeys = emptySet<String>()
    private val mOptionInputs = LinkedHashMap<String, EditText>()
    private val mOptionCheckboxes = LinkedHashMap<String, CheckBox>()
    private var mAuthTask: ConfigCreate? = null
    private var mUseOauth = false
    private var mOptionFilter = ""
    private var mIsSaving = false
    private var mIsTestingConnection = false
    private var mPendingKeyFileOption: String? = null
    private val mMainHandler = Handler(Looper.getMainLooper())
    private var mSaveExecutor: ExecutorService? = null

    private val mKeyFilePickerLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            val targetOption = mPendingKeyFileOption
            mPendingKeyFileOption = null
            if (uri != null && targetOption != null) {
                importSelectedSftpKeyFile(uri, targetOption)
            }
        }

    constructor(providerTitle: String) : this(providerTitle, null, emptyMap(), emptySet())

    companion object {
        fun newWithPreset(
            backendProviderName: String,
            presetOptions: Map<String, String> = emptyMap(),
            promotedOptionKeys: Set<String> = emptySet()
        ): DynamicRemoteConfigFragment {
            return DynamicRemoteConfigFragment(
                mProviderTitle = backendProviderName,
                optionMap = null,
                mPresetOptions = presetOptions,
                mPromotedOptionKeys = promotedOptionKeys
            )
        }

        fun newForEdit(
            backendProviderName: String,
            existingConfig: HashMap<String, String>,
            promotedOptionKeys: Set<String> = emptySet()
        ): DynamicRemoteConfigFragment {
            return DynamicRemoteConfigFragment(
                mProviderTitle = backendProviderName,
                optionMap = existingConfig,
                mPresetOptions = emptyMap(),
                mPromotedOptionKeys = promotedOptionKeys
            )
        }
    }

    init {
        if (optionMap != null) {
            // we assume that if the option-map is passed, we are editing.
            this.mIsEditTask = true
            mOptionMap = optionMap
        } else if (mPresetOptions.isNotEmpty()) {
            mOptionMap.putAll(mPresetOptions)
            mModifiedKeys.addAll(mPresetOptions.keys)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (context == null) {
            return
        }
        setHasOptionsMenu(true)
        mContext = context as Context
        mSaveExecutor = Executors.newSingleThreadExecutor()

        rclone = Rclone(this.context)
        mProvider = rclone!!.getProvider(mProviderTitle)
        if(mProvider == null) {
            Log.e(this::class.java.simpleName, "Unknown Provider: $mProviderTitle")
            Toast.makeText(this.mContext, R.string.dynamic_config_unknown_error, Toast.LENGTH_LONG).show()
            requireActivity().finish()
            return
        }
        mPasswordKeys = mProvider?.options?.filter { it.isPassword }?.map { it.name }?.toSet() ?: emptySet()

        this.mUseOauth = when (mProvider?.name) {
            "box",
            "dropbox",
            "pcloud",
            "yandex",
            "drive",
            "google photos",
            "onedrive"
            -> true
            else -> false
        }

    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.remote_config_form, container, false)
        mFormView = view.findViewById(R.id.form_content)
        mTitleLabel = view.findViewById(R.id.labelTitle)
        mAuthView = view.findViewById(R.id.auth_screen)

        mRemoteName = view.findViewById(R.id.remote_name)
        mCancelAuthButton = view.findViewById(R.id.cancel_auth)

        mFinishButton = view.findViewById(R.id.finish)

        if(mUseOauth) {
            (mFinishButton as FloatingActionButton).contentDescription = getString(R.string.next)
        }

        if (mProvider != null) {
            setUpForm()
        }
        mFinishButton?.setOnClickListener { setUpRemote() }
        mCancelAuthButton?.setOnClickListener {
            mAuthTask?.cancel()
            requireActivity().finish()
        }

        return view
    }

    override fun onDestroyView() {
        super.onDestroyView()
        mMainHandler.removeCallbacksAndMessages(null)
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        super.onCreateOptionsMenu(menu, inflater)
        inflater.inflate(R.menu.fragment_config_menu, menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_toggle_advanced -> {
                mShowAdvanced = mShowAdvanced.not()
                setUpForm()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        mAuthTask?.cancel()
        mSaveExecutor?.shutdownNow()
        mSaveExecutor = null
    }

    fun isEditConfig(): Boolean {
        return mIsEditTask
    }

    fun cancelCurrentStep() {
        if(isEditConfig()){
            activity?.finish()
        } else {
            activity?.onBackPressed()
        }
    }

    fun setSearchterm (term: String) {
        mOptionFilter = term
        Log.e(TAG, "Filter:: $term")
        setUpForm()
    }

    // Todo: hidden attribute is not applied
    private fun setUpForm() {
        val provider = mProvider ?: return
        mOptionInputs.clear()
        mOptionCheckboxes.clear()

        mFormView?.let { it.removeViews(1, it.size-1) }


        (mFormView?.findViewById(R.id.titleCardView) as CardView).visibility = View.VISIBLE
        if(mOptionFilter.isNotBlank()) {
            if(!getText(R.string.remote_properties_remote_name).contains(mOptionFilter, true)) {
                (mFormView?.findViewById(R.id.titleCardView) as CardView).visibility = View.GONE
            }
        }

        if(mOptionMap.containsKey(RCLONE_CONFIG_NAME_KEY)) {
            mRemoteName?.setText(mOptionMap.getValue(RCLONE_CONFIG_NAME_KEY))
            mRemoteName?.isFocusable = false
            mRemoteName?.isEnabled = false
        }

        val providerName = provider.name

        provider.options.forEach {

            if (it.advanced && !mShowAdvanced && it.name !in mPromotedOptionKeys) {
                return@forEach
            }

            val localizedTitle = RemoteConfigOptionLocalizer.getTitle(mContext, providerName, it)
            val localizedHelp = RemoteConfigOptionLocalizer.getHelp(mContext, providerName, it)

            if (!RemoteConfigOptionLocalizer.matchesSearchFilter(mOptionFilter, it, localizedTitle, localizedHelp)) {
                return@forEach
            }

            val localizedHint = RemoteConfigOptionLocalizer.getHint(mContext, providerName, it)
            val localizedCheckboxLabel = RemoteConfigOptionLocalizer.getCheckboxLabel(mContext, providerName, it)

            val layout = LinearLayout(mContext)
            layout.orientation = LinearLayout.VERTICAL

            val textViewTitle = TextView(mContext)
            textViewTitle.contentDescription = it.name
            textViewTitle.text = localizedTitle
            textViewTitle.typeface = Typeface.DEFAULT_BOLD
            layout.addView(textViewTitle)


            val textViewDescription = TextView(mContext)
            textViewDescription.contentDescription = localizedHelp
            textViewDescription.text = localizedHelp
            layout.addView(textViewDescription)


            when (it.type) {
                "string" -> {
                    if(it.isPassword) {
                        val passwordHint = if (mIsEditTask && !mOptionMap[it.name].isNullOrEmpty() && !mModifiedKeys.contains(it.name)) {
                            getString(R.string.remote_config_password_keep_hint)
                        } else {
                            localizedHint
                        }
                        val input = getAttachedEditText(passwordHint, layout)
                        input.inputType =
                            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                        if (mIsEditTask) {
                            if (mModifiedKeys.contains(it.name)) {
                                input.setText(mOptionMap[it.name])
                            }
                        } else {
                            updateValue(input, it)
                        }
                        setTextInputListener(input, it.name)
                        mOptionInputs[it.name] = input

                    } else if(it.examples.size > 0 && it.type != "CommaSepList") {
                        val input = createSpinnerFromExample(it, localizedHint, layout)
                        mOptionInputs[it.name] = input
                    } else {
                        val input = getAttachedEditText(localizedHint, layout)
                        if (it.name == "url" || it.name == "endpoint" || it.name == "download_url") {
                            input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                        }
                        updateValue(input, it)
                        setTextInputListener(input, it.name)
                        mOptionInputs[it.name] = input
                        if (providerName == "sftp" && it.name in setOf("key_file", "pubkey_file", "known_hosts_file")) {
                            val optionKey = it.name
                            val pickBtn = MaterialButton(
                                ContextThemeWrapper(mContext, com.google.android.material.R.style.Widget_Material3_Button_TonalButton)
                            ).apply {
                                text = getString(R.string.rc_sftp_pick_key_file)
                                setOnClickListener {
                                    mPendingKeyFileOption = optionKey
                                    mKeyFilePickerLauncher.launch(arrayOf("*/*"))
                                }
                            }
                            val btnLp = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.WRAP_CONTENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT
                            ).apply {
                                topMargin = getDPasPixel(6).toInt()
                            }
                            layout.addView(pickBtn, btnLp)
                        }
                    }
                }
                "bool" -> {
                    val input = CheckBox(mContext)
                    input.text = localizedCheckboxLabel
                    updateValue(input, it)

                    // only now add listener, so to not store default values if they have not been changed.
                    setCheckboxListener(input, it.name)
                    mOptionCheckboxes[it.name] = input

                    layout.addView(input)
                }
                "int" -> {
                    val input = getAttachedEditText(localizedHint, layout)
                    input.inputType = InputType.TYPE_CLASS_NUMBER
                    updateValue(input, it)
                    setTextInputListener(input, it.name)
                    mOptionInputs[it.name] = input
                }
                "SizeSuffix" -> {
                    layout.addView(createSuffixSelector(it))
                }
                // This is a bit lazy. Optimally we would try to build proper ui's for this,
                // but that is tedious. I am going to weasle myself out of this by stating that
                // those are usually advanced options and users are likely to know whats valid.
                "CommaSepList", "Duration", "MultiEncoder"  -> {
                    val input = getAttachedEditText(localizedHint, layout)
                    updateValue(input, it)
                    setTextInputListener(input, it.name)
                    mOptionInputs[it.name] = input
                }
                else -> {
                    Log.e(this::class.java.simpleName, "Unknown Provideroption: ${it.type}")
                    val unknownType = getAttachedEditText(localizedHint, layout)
                    updateValue(unknownType, it)
                    setTextInputListener(unknownType, it.name)
                    mOptionInputs[it.name] = unknownType
                }
            }

            val cardContainer = getCard()
            cardContainer.addView(layout)
            mFormView?.addView(cardContainer)
        }

        if ((!mUseOauth || mIsEditTask) && mOptionFilter.isBlank()) {
            addConnectionTestCard(provider)
        }
    }

    private fun addConnectionTestCard(provider: Provider) {
        val card = getCard()
        val container = LinearLayout(mContext).apply {
            orientation = LinearLayout.VERTICAL
        }

        val titleTv = TextView(mContext).apply {
            text = getString(R.string.rc_test_connection_title)
            typeface = Typeface.DEFAULT_BOLD
        }
        container.addView(titleTv)

        val btnRow = LinearLayout(mContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = getDPasPixel(8).toInt()
            }
        }

        val testBtn = MaterialButton(
            ContextThemeWrapper(mContext, com.google.android.material.R.style.Widget_Material3_Button_TonalButton)
        ).apply {
            text = getString(R.string.rc_test_connection_button)
        }
        val progress = ProgressBar(mContext).apply {
            visibility = View.GONE
            val size = getDPasPixel(24).toInt()
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                marginStart = getDPasPixel(12).toInt()
            }
        }
        btnRow.addView(testBtn)
        btnRow.addView(progress)
        container.addView(btnRow)

        val statusTv = TextView(mContext).apply {
            visibility = View.GONE
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = getDPasPixel(8).toInt()
            }
        }
        container.addView(statusTv)

        val fixCertBtn = MaterialButton(
            ContextThemeWrapper(mContext, com.google.android.material.R.style.Widget_Material3_Button_TextButton)
        ).apply {
            text = getString(R.string.rc_test_enable_no_check_cert)
            visibility = View.GONE
        }
        container.addView(fixCertBtn)

        fun executeTest() {
            if (mIsTestingConnection || !validateRequiredOptions(provider)) {
                return
            }
            val rc = rclone ?: return
            val existingName = if (mIsEditTask) mOptionMap[RCLONE_CONFIG_NAME_KEY] else null
            val testOptions = collectEffectiveOptionsMap(excludeUnchangedPasswords = mIsEditTask)

            mIsTestingConnection = true
            testBtn.isEnabled = false
            progress.visibility = View.VISIBLE
            statusTv.visibility = View.VISIBLE
            statusTv.setTextColor(convertAttributeToColor(com.google.android.material.R.attr.colorOnSurfaceVariant))
            statusTv.text = getString(R.string.rc_test_connection_running)
            fixCertBtn.visibility = View.GONE

            val executor = mSaveExecutor ?: Executors.newSingleThreadExecutor().also { mSaveExecutor = it }
            executor.execute {
                val res = rc.testRemoteConnection(mProviderTitle, testOptions, existingName)
                mMainHandler.post {
                    if (!isAdded) return@post
                    mIsTestingConnection = false
                    testBtn.isEnabled = true
                    progress.visibility = View.GONE

                    if (res.success) {
                        statusTv.setTextColor(convertAttributeToColor(com.google.android.material.R.attr.colorPrimary))
                        statusTv.text = getString(R.string.rc_test_connection_success, res.itemCount)
                    } else {
                        statusTv.setTextColor(
                            MaterialColors.getColor(
                                statusTv,
                                com.google.android.material.R.attr.colorError,
                                android.graphics.Color.RED
                            )
                        )
                        val diag = RemoteConnectionDiagnostics.classifyError(res.errorOutput, provider.name)
                        val hintRes = when (diag) {
                            ConnectionDiagnosticKind.SELF_SIGNED_CERT -> R.string.rc_diag_self_signed_cert
                            ConnectionDiagnosticKind.FTP_TLS_MISMATCH -> R.string.rc_diag_ftp_tls_mismatch
                            ConnectionDiagnosticKind.AUTH_FAILED -> R.string.rc_diag_auth_failed
                            ConnectionDiagnosticKind.HOST_UNREACHABLE -> R.string.rc_diag_host_unreachable
                            ConnectionDiagnosticKind.NONE -> 0
                        }
                        val detail = res.errorOutput.trim().take(240)
                        statusTv.text = buildString {
                            if (hintRes != 0) {
                                appendLine(getString(hintRes))
                            }
                            if (detail.isNotEmpty()) {
                                append(detail)
                            } else if (hintRes == 0) {
                                append(getString(R.string.rc_test_connection_failed_generic))
                            }
                        }
                        if (diag == ConnectionDiagnosticKind.SELF_SIGNED_CERT &&
                            provider.options.any { it.name == "no_check_certificate" }
                        ) {
                            fixCertBtn.visibility = View.VISIBLE
                        }
                    }
                }
            }
        }

        fixCertBtn.setOnClickListener {
            mOptionMap["no_check_certificate"] = "true"
            mModifiedKeys.add("no_check_certificate")
            mOptionCheckboxes["no_check_certificate"]?.isChecked = true
            fixCertBtn.visibility = View.GONE
            executeTest()
        }

        testBtn.setOnClickListener {
            executeTest()
        }

        card.addView(container)
        mFormView?.addView(card)
    }

    private fun importSelectedSftpKeyFile(uri: Uri, optionKey: String) {
        val ctx = context ?: return
        val appContext = ctx.applicationContext
        val executor = mSaveExecutor ?: Executors.newSingleThreadExecutor().also { mSaveExecutor = it }
        executor.execute {
            val savedPath = try {
                val keysDir = File(appContext.filesDir, "sftp_keys")
                if (!keysDir.exists()) keysDir.mkdirs()

                var displayName = "sftp_key_${System.currentTimeMillis()}"
                appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val raw = cursor.getString(0)
                        if (!raw.isNullOrBlank()) {
                            displayName = raw
                        }
                    }
                }
                val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "id_key" }
                val destFile = File(keysDir, safeName)
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(destFile).use { output ->
                        val buf = ByteArray(4096)
                        var len: Int
                        while (input.read(buf).also { len = it } > 0) {
                            output.write(buf, 0, len)
                        }
                    }
                } ?: throw IllegalStateException("Unable to read selected file")

                destFile.setReadable(false, false)
                destFile.setReadable(true, true)
                destFile.setWritable(false, false)
                destFile.setWritable(true, true)
                destFile.absolutePath
            } catch (_: Exception) {
                null
            }

            mMainHandler.post {
                if (!isAdded) return@post
                if (savedPath != null) {
                    mOptionMap[optionKey] = savedPath
                    mModifiedKeys.add(optionKey)
                    mOptionInputs[optionKey]?.setText(savedPath)
                    Toasty.success(
                        requireContext(),
                        getString(R.string.rc_sftp_key_imported, File(savedPath).name),
                        Toast.LENGTH_SHORT,
                        true
                    ).show()
                } else {
                    Toasty.error(
                        requireContext(),
                        getString(R.string.rc_sftp_key_import_failed),
                        Toast.LENGTH_SHORT,
                        true
                    ).show()
                }
            }
        }
    }
    
    private fun updateValue(view: View, option: ProviderOption) {
        // check if this value was never set
        if(!mOptionMap.containsKey(option.name)) {
            // then set it to true if it is enabled by default
            when (view::class.java) {
                AutoCompleteTextView::class.java -> {
                    (view as AutoCompleteTextView).setText(option.default)
                }
                TextInputEditText::class.java -> {
                    (view as TextInputEditText).setText(option.default)
                }
                CheckBox::class.java -> {
                    if(option.default.lowercase(Locale.ROOT).toBoolean()){
                        (view as CheckBox).isChecked = true
                    }
                }
                else -> {
                    Log.e(TAG, "Input Class not supported! ${view::class.java}")
                }
            }
        } else {
            //otherwise, set it to what it was.
            when (view::class.java) {
                AutoCompleteTextView::class.java -> {
                    (view as AutoCompleteTextView).setText(mOptionMap[option.name], false)
                }
                TextInputEditText::class.java -> {
                    (view as TextInputEditText).setText(mOptionMap[option.name])
                }
                CheckBox::class.java -> {
                    (view as CheckBox).isChecked = mOptionMap[option.name].toBoolean()
                }
                else -> {
                    Log.e(TAG, "Input Class not supported! ${view::class.java}")
                }
            }
        }
    }

    private fun createSpinnerFromExample(option: ProviderOption, hint: String, layout: LinearLayout): EditText {

        val padding = resources.getDimensionPixelOffset(R.dimen.cardPadding)
        val textinput = TextInputLayout(ContextThemeWrapper(activity, R.style.Widget_MaterialComponents_TextInputLayout_OutlinedBox_ExposedDropdownMenu))
        textinput.hint = hint
        textinput.boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
        textinput.setPadding(0, padding, 0, 0)

        val input = AutoCompleteTextView(textinput.context)
        input.setPadding(padding)
        val isExclusive = RemoteConfigOptionLocalizer.isExclusiveExampleOption(mProvider?.name, option)
        if (isExclusive) {
            input.inputType = InputType.TYPE_NULL
            input.keyListener = null
        } else {
            input.inputType = if (option.name in setOf("url", "endpoint", "download_url", "hostname")) {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            } else {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            }
            input.threshold = 1
        }
        input.setTextColor(convertAttributeToColor(R.attr.colorOnSecondaryContainer))

        val (rawToDisplay, displayToRaw) = RemoteConfigOptionLocalizer.buildExampleLabelMaps(option.examples) { example ->
            RemoteConfigOptionLocalizer.getExampleLabel(mContext, mProvider?.name, option.name, example)
        }
        val items = ArrayList(rawToDisplay.values)
        val adapter = NoFilterArrayAdapter(
            mContext,
            android.R.layout.simple_dropdown_item_1line,
            items
        )

        input.setAdapter(adapter)
        textinput.addView(input)

        val currentRaw = if (mOptionMap.containsKey(option.name)) {
            mOptionMap[option.name] ?: ""
        } else {
            option.default
        }
        input.setText(rawToDisplay[currentRaw] ?: currentRaw, false)

        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
                val rawValue = displayToRaw[s.toString()] ?: s.toString()
                mOptionMap[option.name] = rawValue
                mModifiedKeys.add(option.name)
            }
            override fun afterTextChanged(s: Editable) {}
        })

        layout.addView(textinput)
        return input
    }



    private fun createSuffixSelector(option: ProviderOption): View {
        val padding = resources.getDimensionPixelOffset(R.dimen.cardPadding)

        val regex = Regex("\\d*(p|t|g|m|k|b)")
        val optionvalue = if (mOptionMap.containsKey(option.name)) {
            mOptionMap[option.name] ?: ""
        } else {
            option.default
        }
        var suffix = ""
        var number = ""
        if (regex.matches(optionvalue.lowercase(Locale.ROOT))) {
            number = optionvalue.substring(0, optionvalue.length - 1)
            suffix = optionvalue.substring(optionvalue.length - 1, optionvalue.length)
        }


        // Outer Container
        val leftright = LinearLayout(mContext)
        leftright.layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        leftright.orientation = LinearLayout.HORIZONTAL

        // Value Container
        val valueContainer = TextInputLayout(mContext)
        valueContainer.hint = getString(R.string.dynamic_config_suffixselector_value_hint)
        valueContainer.boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
        valueContainer.setPadding(0, padding, 0, 0)
        valueContainer.layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, 1.0f)

        val valueInput = TextInputEditText(valueContainer.context)
        valueInput.setPadding(padding)
        valueInput.inputType = InputType.TYPE_CLASS_NUMBER
        valueInput.setTextColor(convertAttributeToColor(R.attr.colorOnSecondaryContainer))
        valueInput.setText(number)
        //@ManualTheming
        valueInput.layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        valueContainer.addView(valueInput)


        // Suffix Container
        val suffixContainer = TextInputLayout(ContextThemeWrapper(activity, R.style.Widget_MaterialComponents_TextInputLayout_OutlinedBox_ExposedDropdownMenu))
        suffixContainer.boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
        suffixContainer.setPadding(padding, padding, 0, 0)
        suffixContainer.layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, 1.3f)

        val items = listOf("P", "T", "G", "M", "K", "B")
        val adapter = NoFilterArrayAdapter(
            mContext,
            android.R.layout.simple_dropdown_item_1line,
            items
        )

        val suffixSpinner = AutoCompleteTextView(suffixContainer.context)
        suffixSpinner.setPadding(padding)
        suffixSpinner.hint = getString(R.string.dynamic_config_suffixselector_suffix_hint)
        suffixSpinner.inputType = InputType.TYPE_NULL
        suffixSpinner.keyListener = null
        suffixSpinner.setTextColor(convertAttributeToColor(R.attr.colorOnSecondaryContainer))
        suffixSpinner.setAdapter(adapter)
        if (suffix.isNotEmpty()) {
            suffixSpinner.setText(suffix.uppercase(Locale.ROOT), false)
        }
        suffixContainer.addView(suffixSpinner)


        valueInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
                mOptionMap[option.name] = RemoteConfigOptionLocalizer.formatSizeSuffixValue(
                    s.toString(),
                    suffixSpinner.text.toString()
                )
                mModifiedKeys.add(option.name)
            }
            override fun afterTextChanged(s: Editable) {}
        })
        suffixSpinner.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
                mOptionMap[option.name] = RemoteConfigOptionLocalizer.formatSizeSuffixValue(
                    valueInput.text.toString(),
                    s.toString()
                )
                mModifiedKeys.add(option.name)
            }
            override fun afterTextChanged(s: Editable) {}
        })
        mOptionInputs[option.name] = valueInput

        leftright.addView(valueContainer)
        leftright.addView(suffixContainer)
        return leftright
    }

    private fun getAttachedEditText(hint: String, layout: LinearLayout): EditText {
        val padding = resources.getDimensionPixelOffset(R.dimen.cardPadding)

        val textinput = TextInputLayout(mContext)
        textinput.hint = hint
        textinput.boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
        textinput.setPadding(0, padding, 0, 0)

        val editText = TextInputEditText(textinput.context)
        editText.setPadding(padding)
        //@ManualTheming
        editText.setTextColor(convertAttributeToColor(R.attr.colorOnSecondaryContainer))
        editText.layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)

        textinput.addView(editText)
        layout.addView(textinput)
        return editText
    }

    private fun setTextInputListener(input: TextView, option: String) {

        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
                mOptionMap[option] = s.toString()
                mModifiedKeys.add(option)
            }
            override fun afterTextChanged(s: Editable) {}
        })
    }

    private fun setCheckboxListener(input: CheckBox, option: String) {

        input.setOnCheckedChangeListener { _: CompoundButton, isChecked: Boolean ->
            if (isChecked) {
                mOptionMap[option] = "true"
                // Rclone FTP forbids enabling both implicit tls and explicit_tls simultaneously
                if (mProvider?.name == "ftp") {
                    val conflictingKey = when (option) {
                        "tls" -> "explicit_tls"
                        "explicit_tls" -> "tls"
                        else -> null
                    }
                    if (conflictingKey != null) {
                        mOptionMap[conflictingKey] = "false"
                        mModifiedKeys.add(conflictingKey)
                        mOptionCheckboxes[conflictingKey]?.let { otherCb ->
                            if (otherCb.isChecked) {
                                otherCb.isChecked = false
                            }
                        }
                    }
                }
            } else {
                mOptionMap[option] = "false"
            }
            mModifiedKeys.add(option)
        }
    }

    private fun getCard(): CardView {
        val card = CardView(mContext)
        val cardLayout = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        cardLayout.topMargin = getDPasPixel(16).toInt()
        cardLayout.marginStart = getDPasPixel(8).toInt()
        cardLayout.marginEnd = getDPasPixel(8).toInt()
        cardLayout.bottomMargin = getDPasPixel(8).toInt()
        card.layoutParams = cardLayout

        //@ManualTheming
        card.setCardBackgroundColor(convertAttributeToColor(R.attr.colorSecondaryContainer))
        card.radius = resources.getDimension(R.dimen.cardCornerRadius)
        card.setContentPadding(
            resources.getDimension(R.dimen.cardPadding).toInt(),
            resources.getDimension(R.dimen.cardPadding).toInt(),
            resources.getDimension(R.dimen.cardPadding).toInt(),
            resources.getDimension(R.dimen.cardPadding).toInt()
        )
        return card
    }

    private fun getDPasPixel(dp: Int): Float {
        val scale = resources.displayMetrics.density
        return (dp * scale + 0.5f)
    }

    private fun convertAttributeToColor(id: Int): Int {
        val typedValue = TypedValue()
        mContext.theme.resolveAttribute(id, typedValue, true)
        return typedValue.data
    }

    private fun validateRequiredOptions(provider: Provider): Boolean {
        for (opt in provider.options) {
            if (!opt.required || opt.type == "bool") {
                continue
            }
            val keepSavedPassword = mIsEditTask &&
                opt.isPassword &&
                !mOptionMap[opt.name].isNullOrEmpty() &&
                !mModifiedKeys.contains(opt.name)
            if (keepSavedPassword) {
                continue
            }
            val value = (mOptionMap[opt.name] ?: opt.default).trim()
            if (value.isEmpty()) {
                val title = RemoteConfigOptionLocalizer.getTitle(mContext, provider.name, opt)
                val msg = getString(R.string.dynamic_config_field_required, title)
                mOptionInputs[opt.name]?.let {
                    it.error = msg
                    it.requestFocus()
                }
                Toasty.error(mContext, msg, Toast.LENGTH_LONG, true).show()
                return false
            }
        }
        return true
    }

    private fun collectEffectiveOptionsMap(excludeUnchangedPasswords: Boolean): LinkedHashMap<String, String> {
        val result = LinkedHashMap<String, String>()
        for ((key, value) in mOptionMap) {
            if (key == RCLONE_CONFIG_NAME_KEY || key == "type") {
                continue
            }
            if (excludeUnchangedPasswords && key in mPasswordKeys && !mModifiedKeys.contains(key)) {
                continue
            }
            result[key] = value
        }
        return result
    }

    private fun setUpRemote() {
        if (mIsSaving) {
            return
        }

        val name: String = mRemoteName?.text?.toString()?.trim() ?: ""
        if (name.isBlank()) {
            mRemoteName?.error = getString(R.string.smb_error_name_required)
            mRemoteName?.requestFocus()
            return
        }

        val provider = mProvider ?: return
        if (!validateRequiredOptions(provider)) {
            return
        }

        val options = java.util.ArrayList<String>()
        options.add(name)

        if (mIsEditTask) {
            if (mUseOauth) {
                options.add("config_refresh_token")
                options.add("false")
            }
            for ((key, value) in collectEffectiveOptionsMap(excludeUnchangedPasswords = true)) {
                options.add(key)
                options.add(value)
            }
            runAsyncSave(options, isUpdate = true)
            return
        }

        options.add(mProviderTitle)
        for ((key, value) in collectEffectiveOptionsMap(excludeUnchangedPasswords = false)) {
            options.add(key)
            options.add(value)
        }

        if (mUseOauth) {
            mAuthTask = ConfigCreate(
                options, mFormView!!, mAuthView!!,
                requireContext(), rclone!!
            ).start()
        } else {
            runAsyncSave(options, isUpdate = false)
        }
    }

    private fun runAsyncSave(options: java.util.ArrayList<String>, isUpdate: Boolean) {
        val ctx = context ?: return
        val appContext = ctx.applicationContext
        mIsSaving = true
        mFinishButton?.isEnabled = false

        val executor = mSaveExecutor ?: Executors.newSingleThreadExecutor().also { mSaveExecutor = it }
        executor.execute {
            val result = if (isUpdate) {
                RemoteConfigHelper.updateRemoteSync(appContext, options, true)
            } else {
                RemoteConfigHelper.createRemoteSync(appContext, options, true)
            }
            mMainHandler.post {
                if (!isAdded) {
                    return@post
                }
                if (result.success) {
                    val msgRes = if (isUpdate) R.string.remote_update_success else R.string.remote_creation_success
                    Toasty.success(requireContext(), getString(msgRes), Toast.LENGTH_SHORT, true).show()
                    requireActivity().finish()
                } else {
                    mIsSaving = false
                    mFinishButton?.isEnabled = true
                    val errRes = if (isUpdate) R.string.error_updating_remote else R.string.error_creating_remote
                    val errText = if (result.errorOutput.isNotBlank()) {
                        getString(errRes) + ": " + result.errorOutput
                    } else {
                        getString(errRes)
                    }
                    Toasty.error(requireContext(), errText, Toast.LENGTH_LONG, true).show()
                }
            }
        }
    }

    private class NoFilterArrayAdapter(
        context: Context,
        resource: Int,
        private val items: List<String>
    ) : ArrayAdapter<String>(context, resource, items) {

        private val noFilter = object : Filter() {
            override fun performFiltering(constraint: CharSequence?): FilterResults {
                return FilterResults().apply {
                    values = items
                    count = items.size
                }
            }

            override fun publishResults(constraint: CharSequence?, results: FilterResults?) {
                notifyDataSetChanged()
            }
        }

        override fun getFilter(): Filter = noFilter
    }
}