package ca.pkay.rcloneexplorer.RemoteConfig

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ca.pkay.rcloneexplorer.R
import ca.pkay.rcloneexplorer.Rclone
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import es.dmoral.toasty.Toasty
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class SmbRemoteConfigFragment : Fragment() {

    private var editRemoteName: String? = null
    private var isEditMode: Boolean = false
    private val existingConfig = HashMap<String, String>()
    private var existingObscuredPassword: String = ""

    private lateinit var remoteNameLayout: TextInputLayout
    private lateinit var remoteNameInput: TextInputEditText
    private lateinit var hostLayout: TextInputLayout
    private lateinit var hostInput: TextInputEditText
    private lateinit var portLayout: TextInputLayout
    private lateinit var portInput: TextInputEditText
    private lateinit var domainInput: TextInputEditText
    private lateinit var scanLanButton: MaterialButton

    private lateinit var guestCheckbox: CheckBox
    private lateinit var userLayout: TextInputLayout
    private lateinit var userInput: TextInputEditText
    private lateinit var passwordLayout: TextInputLayout
    private lateinit var passwordInput: TextInputEditText
    private lateinit var clearPasswordCheckbox: CheckBox

    private lateinit var defaultShareInput: TextInputEditText
    private lateinit var testButton: MaterialButton
    private lateinit var testProgress: ProgressBar
    private lateinit var testStatusText: TextView
    private lateinit var testDetailText: TextView
    private lateinit var sharesLabel: TextView
    private lateinit var sharesChipGroup: ChipGroup

    private lateinit var advancedHeader: LinearLayout
    private lateinit var advancedChevron: ImageView
    private lateinit var advancedContainer: LinearLayout
    private lateinit var hideSpecialShareCheckbox: CheckBox
    private lateinit var caseInsensitiveCheckbox: CheckBox
    private lateinit var useKerberosCheckbox: CheckBox
    private lateinit var idleTimeoutInput: TextInputEditText
    private lateinit var spnInput: TextInputEditText
    private lateinit var saveFab: FloatingActionButton

    private lateinit var rclone: Rclone
    private val mainHandler = Handler(Looper.getMainLooper())
    private var backgroundExecutor: ExecutorService? = null
    private var lanScanner: SmbLanScanner? = null
    private var scanDialog: AlertDialog? = null

    private var advancedExpanded = false
    private var discoveredShares = ArrayList<String>()
    private var isTesting = false
    private var isSaving = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rclone = Rclone(requireContext())
        backgroundExecutor = Executors.newSingleThreadExecutor()

        val args = arguments
        editRemoteName = args?.getString(ARG_EDIT_REMOTE_NAME)?.takeIf { it.isNotEmpty() }
        isEditMode = editRemoteName != null

        val configBundle = args?.getBundle(ARG_EXISTING_CONFIG)
        if (configBundle != null) {
            for (key in configBundle.keySet()) {
                val value = configBundle.getString(key)
                if (value != null) {
                    existingConfig[key] = value
                }
            }
        }
        existingObscuredPassword = existingConfig["pass"] ?: ""

        if (savedInstanceState != null) {
            advancedExpanded = savedInstanceState.getBoolean(STATE_ADVANCED_EXPANDED, false)
            savedInstanceState.getStringArrayList(STATE_DISCOVERED_SHARES)?.let {
                discoveredShares = ArrayList(it)
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_smb_remote_config, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        bindViews(view)
        setupListeners()

        if (savedInstanceState == null) {
            populateInitialState()
        } else {
            applyEditUiConstraints()
            applyGuestUiState(guestCheckbox.isChecked)
            applyAdvancedExpandedState(advancedExpanded)
            if (discoveredShares.isNotEmpty()) {
                renderShareChips(discoveredShares)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_ADVANCED_EXPANDED, advancedExpanded)
        outState.putStringArrayList(STATE_DISCOVERED_SHARES, discoveredShares)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        lanScanner?.stopScan()
        lanScanner = null
        scanDialog?.dismiss()
        scanDialog = null
        mainHandler.removeCallbacksAndMessages(null)
    }

    override fun onDestroy() {
        super.onDestroy()
        backgroundExecutor?.shutdownNow()
        backgroundExecutor = null
    }

    fun isEditConfig(): Boolean = isEditMode

    private fun bindViews(view: View) {
        remoteNameLayout = view.findViewById(R.id.smb_remote_name_layout)
        remoteNameInput = view.findViewById(R.id.smb_remote_name)
        hostLayout = view.findViewById(R.id.smb_host_layout)
        hostInput = view.findViewById(R.id.smb_host)
        portLayout = view.findViewById(R.id.smb_port_layout)
        portInput = view.findViewById(R.id.smb_port)
        domainInput = view.findViewById(R.id.smb_domain)
        scanLanButton = view.findViewById(R.id.smb_scan_lan_btn)

        guestCheckbox = view.findViewById(R.id.smb_guest_checkbox)
        userLayout = view.findViewById(R.id.smb_user_layout)
        userInput = view.findViewById(R.id.smb_user)
        passwordLayout = view.findViewById(R.id.smb_password_layout)
        passwordInput = view.findViewById(R.id.smb_password)
        clearPasswordCheckbox = view.findViewById(R.id.smb_clear_password_checkbox)

        defaultShareInput = view.findViewById(R.id.smb_default_share)
        testButton = view.findViewById(R.id.smb_test_btn)
        testProgress = view.findViewById(R.id.smb_test_progress)
        testStatusText = view.findViewById(R.id.smb_test_status)
        testDetailText = view.findViewById(R.id.smb_test_detail)
        sharesLabel = view.findViewById(R.id.smb_shares_label)
        sharesChipGroup = view.findViewById(R.id.smb_shares_chip_group)

        advancedHeader = view.findViewById(R.id.smb_advanced_header)
        advancedChevron = view.findViewById(R.id.smb_advanced_chevron)
        advancedContainer = view.findViewById(R.id.smb_advanced_container)
        hideSpecialShareCheckbox = view.findViewById(R.id.smb_hide_special_share)
        caseInsensitiveCheckbox = view.findViewById(R.id.smb_case_insensitive)
        useKerberosCheckbox = view.findViewById(R.id.smb_use_kerberos)
        idleTimeoutInput = view.findViewById(R.id.smb_idle_timeout)
        spnInput = view.findViewById(R.id.smb_spn)
        saveFab = view.findViewById(R.id.smb_save_fab)
    }

    private fun populateInitialState() {
        applyEditUiConstraints()

        if (isEditMode) {
            val remoteName = editRemoteName ?: ""
            remoteNameInput.setText(remoteName)
            hostInput.setText(existingConfig["host"] ?: "")
            portInput.setText(existingConfig["port"] ?: "")
            domainInput.setText(existingConfig["domain"] ?: "")

            val existingUser = existingConfig["user"] ?: ""
            val isGuest = existingUser.equals(SmbConfigUtils.SMB_GUEST_USER, ignoreCase = true) &&
                existingObscuredPassword.isEmpty()
            guestCheckbox.isChecked = isGuest
            if (!isGuest) {
                userInput.setText(existingUser)
            }

            defaultShareInput.setText(SmbConfigUtils.getDefaultShare(requireContext(), remoteName))

            hideSpecialShareCheckbox.isChecked =
                existingConfig["hide_special_share"]?.toBooleanStrictOrNull() ?: true
            caseInsensitiveCheckbox.isChecked =
                existingConfig["case_insensitive"]?.toBooleanStrictOrNull() ?: true
            useKerberosCheckbox.isChecked =
                existingConfig["use_kerberos"]?.toBooleanStrictOrNull() ?: false
            idleTimeoutInput.setText(existingConfig["idle_timeout"] ?: "")
            spnInput.setText(existingConfig["spn"] ?: "")

            if (!existingConfig["idle_timeout"].isNullOrBlank() ||
                !existingConfig["spn"].isNullOrBlank() ||
                useKerberosCheckbox.isChecked ||
                !hideSpecialShareCheckbox.isChecked ||
                !caseInsensitiveCheckbox.isChecked
            ) {
                advancedExpanded = true
            }
        } else {
            domainInput.setText(SmbConfigUtils.DEFAULT_SMB_DOMAIN)
            hideSpecialShareCheckbox.isChecked = true
            caseInsensitiveCheckbox.isChecked = true
            useKerberosCheckbox.isChecked = false
        }

        applyGuestUiState(guestCheckbox.isChecked)
        applyAdvancedExpandedState(advancedExpanded)
    }

    private fun applyEditUiConstraints() {
        if (isEditMode) {
            if (remoteNameInput.text.isNullOrBlank() && !editRemoteName.isNullOrBlank()) {
                remoteNameInput.setText(editRemoteName)
            }
            remoteNameInput.isEnabled = false
            remoteNameInput.isFocusable = false
            if (existingObscuredPassword.isNotEmpty()) {
                passwordLayout.hint = getString(R.string.remote_config_password_keep_hint)
            }
        }
    }

    private fun setupListeners() {
        hostInput.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                applyParsedEndpointIfNeeded()
            }
        }

        scanLanButton.setOnClickListener { openLanScanDialog() }

        guestCheckbox.setOnCheckedChangeListener { _, isChecked ->
            applyGuestUiState(isChecked)
        }

        clearPasswordCheckbox.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                passwordInput.setText("")
            }
            val passEnabled = !isChecked && !guestCheckbox.isChecked
            passwordInput.isEnabled = passEnabled
            passwordLayout.isEnabled = passEnabled
        }

        advancedHeader.setOnClickListener {
            advancedExpanded = !advancedExpanded
            applyAdvancedExpandedState(advancedExpanded)
        }

        testButton.setOnClickListener { runConnectionTest() }
        saveFab.setOnClickListener { saveRemote() }
    }

    private fun applyGuestUiState(isGuest: Boolean) {
        userLayout.isEnabled = !isGuest
        userInput.isEnabled = !isGuest
        if (isGuest) {
            userLayout.error = null
        }

        val showClearCheckbox = isEditMode && existingObscuredPassword.isNotEmpty() && !isGuest
        clearPasswordCheckbox.visibility = if (showClearCheckbox) View.VISIBLE else View.GONE
        if (!showClearCheckbox) {
            clearPasswordCheckbox.isChecked = false
        }

        val passEnabled = !isGuest && !clearPasswordCheckbox.isChecked
        passwordLayout.isEnabled = passEnabled
        passwordInput.isEnabled = passEnabled
    }

    private fun applyAdvancedExpandedState(expanded: Boolean) {
        advancedContainer.visibility = if (expanded) View.VISIBLE else View.GONE
        advancedChevron.rotation = if (expanded) 90f else 0f
    }

    private fun applyParsedEndpointIfNeeded() {
        val raw = hostInput.text?.toString()?.trim() ?: ""
        if (raw.isEmpty()) {
            return
        }
        val parsed = SmbConfigUtils.parseSmbHostInput(raw)
        val hasExtraParts = parsed.port != null ||
            !parsed.share.isNullOrEmpty() ||
            !parsed.user.isNullOrEmpty() ||
            !parsed.domain.isNullOrEmpty()
        if (parsed.host.isNotEmpty() && (parsed.host != raw || hasExtraParts)) {
            hostInput.setText(parsed.host)
            if (parsed.port != null && portInput.text.isNullOrBlank()) {
                portInput.setText(String.format(Locale.ROOT, "%d", parsed.port))
            }
            if (!parsed.domain.isNullOrBlank() &&
                (domainInput.text.isNullOrBlank() ||
                    domainInput.text.toString() == SmbConfigUtils.DEFAULT_SMB_DOMAIN)
            ) {
                domainInput.setText(parsed.domain)
            }
            if (!parsed.user.isNullOrBlank() &&
                userInput.text.isNullOrBlank() &&
                !guestCheckbox.isChecked
            ) {
                userInput.setText(parsed.user)
            }
            if (!parsed.share.isNullOrBlank() && defaultShareInput.text.isNullOrBlank()) {
                defaultShareInput.setText(parsed.share)
            }
        }
    }

    private fun collectAdvancedOptions(): LinkedHashMap<String, String> {
        val map = LinkedHashMap<String, String>()
        map["hide_special_share"] = hideSpecialShareCheckbox.isChecked.toString()
        map["case_insensitive"] = caseInsensitiveCheckbox.isChecked.toString()
        map["use_kerberos"] = useKerberosCheckbox.isChecked.toString()

        val idleTimeout = idleTimeoutInput.text?.toString()?.trim() ?: ""
        if (idleTimeout.isNotEmpty() || isEditMode) {
            map["idle_timeout"] = idleTimeout
        }

        val spn = spnInput.text?.toString()?.trim() ?: ""
        if (spn.isNotEmpty() || isEditMode) {
            map["spn"] = spn
        }
        return map
    }

    private fun validateServerFields(): Boolean {
        remoteNameLayout.error = null
        hostLayout.error = null
        portLayout.error = null
        userLayout.error = null

        val host = hostInput.text?.toString()?.trim() ?: ""
        if (host.isEmpty()) {
            hostLayout.error = getString(R.string.smb_error_host_required)
            hostInput.requestFocus()
            return false
        }

        val port = portInput.text?.toString()?.trim() ?: ""
        if (!SmbConfigUtils.isValidPort(port)) {
            portLayout.error = getString(R.string.smb_error_port_invalid)
            portInput.requestFocus()
            return false
        }
        return true
    }

    private fun runConnectionTest() {
        if (isTesting || isSaving) {
            return
        }
        applyParsedEndpointIfNeeded()
        if (!validateServerFields()) {
            return
        }

        val host = hostInput.text?.toString()?.trim() ?: ""
        val port = portInput.text?.toString()?.trim() ?: ""
        val domain = domainInput.text?.toString()?.trim() ?: ""
        val isGuest = guestCheckbox.isChecked
        val user = userInput.text?.toString()?.trim() ?: ""
        val enteredPassword = passwordInput.text?.toString() ?: ""
        val clearPassword = clearPasswordCheckbox.isChecked
        val shareToVerify = SmbConfigUtils.normalizeShareName(defaultShareInput.text?.toString() ?: "")
        val advanced = collectAdvancedOptions()

        isTesting = true
        testButton.isEnabled = false
        testProgress.visibility = View.VISIBLE
        testStatusText.visibility = View.VISIBLE
        testStatusText.setTextColor(resolveThemeColor(R.attr.colorOnSecondaryContainer))
        testStatusText.text = getString(R.string.smb_testing_connection)
        testDetailText.visibility = View.GONE

        backgroundExecutor?.execute {
            var obscureFailed = false
            val obscuredPass: String? = when {
                isGuest || clearPassword -> null
                enteredPassword.isNotEmpty() -> {
                    val obscured = rclone.obscure(enteredPassword)
                    if (obscured.isNullOrEmpty()) {
                        obscureFailed = true
                        null
                    } else {
                        obscured
                    }
                }
                isEditMode && existingObscuredPassword.isNotEmpty() -> existingObscuredPassword
                else -> null
            }

            if (obscureFailed) {
                mainHandler.post {
                    if (!isAdded || view == null) {
                        return@post
                    }
                    isTesting = false
                    testButton.isEnabled = true
                    testProgress.visibility = View.GONE
                    testStatusText.visibility = View.VISIBLE
                    testStatusText.setTextColor(resolveThemeColor(R.attr.colorError))
                    testStatusText.text = getString(R.string.smb_error_obscure_password)
                    testDetailText.visibility = View.GONE
                }
                return@execute
            }

            val envVars = SmbConfigUtils.buildSmbTestEnvVars(
                host = host,
                port = port,
                domain = domain,
                isGuest = isGuest,
                user = user,
                obscuredPassword = obscuredPass,
                advancedOptions = advanced
            )

            val result = rclone.testSmbConnection(envVars, shareToVerify.ifEmpty { null })
            mainHandler.post {
                if (!isAdded || view == null) {
                    return@post
                }
                isTesting = false
                testButton.isEnabled = true
                testProgress.visibility = View.GONE

                discoveredShares = ArrayList(result.shares)
                renderShareChips(discoveredShares)

                if (result.success) {
                    testStatusText.setTextColor(resolveThemeColor(R.attr.colorPrimary))
                    testStatusText.text = when {
                        shareToVerify.isNotEmpty() ->
                            getString(R.string.smb_test_success_share_verified, shareToVerify)
                        result.shares.isNotEmpty() ->
                            getString(R.string.smb_test_success_with_shares, result.shares.size)
                        else ->
                            getString(R.string.smb_test_success_no_shares)
                    }
                    testDetailText.visibility = View.GONE
                } else {
                    testStatusText.setTextColor(resolveThemeColor(R.attr.colorError))
                    testStatusText.text = mapErrorMessage(result.errorOutput)
                    if (result.errorOutput.isNotBlank()) {
                        testDetailText.text = result.errorOutput
                        testDetailText.visibility = View.VISIBLE
                    } else {
                        testDetailText.visibility = View.GONE
                    }
                }
            }
        }
    }

    private fun mapErrorMessage(stderr: String): String {
        return when (SmbConfigUtils.classifySmbError(stderr)) {
            SmbErrorCategory.AUTH_FAILED -> getString(R.string.smb_test_failed_auth)
            SmbErrorCategory.CONNECTION_REFUSED -> getString(R.string.smb_test_failed_refused)
            SmbErrorCategory.TIMEOUT -> getString(R.string.smb_test_failed_timeout)
            SmbErrorCategory.HOST_UNRESOLVED -> getString(R.string.smb_test_failed_host)
            SmbErrorCategory.SHARE_NOT_FOUND -> getString(R.string.smb_test_failed_share)
            SmbErrorCategory.ACCESS_DENIED -> getString(R.string.smb_test_failed_access)
            SmbErrorCategory.UNKNOWN -> getString(R.string.smb_test_failed_generic)
        }
    }

    private fun renderShareChips(shares: List<String>) {
        sharesChipGroup.removeAllViews()
        if (shares.isEmpty()) {
            sharesLabel.visibility = View.GONE
            sharesChipGroup.visibility = View.GONE
            return
        }

        val currentShare = SmbConfigUtils.normalizeShareName(defaultShareInput.text?.toString() ?: "")
        sharesLabel.visibility = View.VISIBLE
        sharesChipGroup.visibility = View.VISIBLE

        val rootChip = Chip(requireContext()).apply {
            text = getString(R.string.smb_all_shares_chip)
            isCheckable = true
            isChecked = currentShare.isEmpty()
            setOnClickListener {
                defaultShareInput.setText("")
            }
        }
        sharesChipGroup.addView(rootChip)

        for (share in shares) {
            val chip = Chip(requireContext()).apply {
                text = share
                isCheckable = true
                isChecked = currentShare.equals(share, ignoreCase = true)
                setOnClickListener {
                    defaultShareInput.setText(share)
                }
            }
            sharesChipGroup.addView(chip)
        }
    }

    private fun saveRemote() {
        if (isSaving || isTesting) {
            return
        }
        applyParsedEndpointIfNeeded()
        if (!validateServerFields()) {
            return
        }

        val remoteName = remoteNameInput.text?.toString()?.trim() ?: ""
        if (!isEditMode) {
            if (remoteName.isEmpty()) {
                remoteNameLayout.error = getString(R.string.smb_error_name_required)
                remoteNameInput.requestFocus()
                return
            }
            if (!SmbConfigUtils.isValidRemoteName(remoteName)) {
                remoteNameLayout.error = getString(R.string.smb_error_name_invalid)
                remoteNameInput.requestFocus()
                return
            }
        }

        val isGuest = guestCheckbox.isChecked
        val user = userInput.text?.toString()?.trim() ?: ""
        if (!isGuest && user.isEmpty()) {
            userLayout.error = getString(R.string.smb_error_user_required)
            userInput.requestFocus()
            return
        }

        val host = hostInput.text?.toString()?.trim() ?: ""
        val port = portInput.text?.toString()?.trim() ?: ""
        val domain = domainInput.text?.toString()?.trim() ?: ""
        val newPassword = passwordInput.text?.toString() ?: ""
        val clearPassword = clearPasswordCheckbox.isChecked
        val defaultShare = SmbConfigUtils.normalizeShareName(defaultShareInput.text?.toString() ?: "")
        val advanced = collectAdvancedOptions()

        isSaving = true
        saveFab.isEnabled = false

        val appContext = requireContext().applicationContext
        backgroundExecutor?.execute {
            if (!isEditMode && rclone.getRemoteItemFromName(remoteName) != null) {
                mainHandler.post {
                    if (!isAdded || view == null) {
                        return@post
                    }
                    isSaving = false
                    saveFab.isEnabled = true
                    remoteNameLayout.error = getString(R.string.smb_error_name_exists)
                    remoteNameInput.requestFocus()
                }
                return@execute
            }

            val cmd = SmbConfigUtils.buildSmbConfigArgs(
                remoteName = remoteName,
                isEdit = isEditMode,
                host = host,
                port = port,
                domain = domain,
                isGuest = isGuest,
                user = user,
                newPassword = newPassword,
                clearPassword = clearPassword,
                advancedOptions = advanced
            )

            val saveResult = if (cmd.isUpdate) {
                RemoteConfigHelper.updateRemoteSync(appContext, cmd.args, cmd.needsObscure)
            } else {
                RemoteConfigHelper.createRemoteSync(appContext, cmd.args, cmd.needsObscure)
            }

            mainHandler.post {
                if (!isAdded) {
                    return@post
                }
                if (saveResult.success) {
                    SmbConfigUtils.setDefaultShare(requireContext(), remoteName, defaultShare)
                    val msgRes = if (isEditMode) R.string.remote_update_success else R.string.remote_creation_success
                    Toasty.success(requireContext(), getString(msgRes), Toast.LENGTH_SHORT, true).show()
                    requireActivity().finish()
                } else {
                    isSaving = false
                    saveFab.isEnabled = true
                    val errRes = if (isEditMode) R.string.error_updating_remote else R.string.error_creating_remote
                    Toasty.error(requireContext(), getString(errRes), Toast.LENGTH_LONG, true).show()
                    if (view != null && saveResult.errorOutput.isNotBlank()) {
                        testStatusText.visibility = View.VISIBLE
                        testStatusText.setTextColor(resolveThemeColor(R.attr.colorError))
                        testStatusText.text = getString(errRes)
                        testDetailText.visibility = View.VISIBLE
                        testDetailText.text = saveResult.errorOutput
                    }
                }
            }
        }
    }

    private fun openLanScanDialog() {
        val ctx = context ?: return
        lanScanner?.stopScan()
        scanDialog?.dismiss()

        val dialogView = LayoutInflater.from(ctx).inflate(R.layout.dialog_smb_lan_scan, null)
        val progress = dialogView.findViewById<ProgressBar>(R.id.smb_scan_progress)
        val statusText = dialogView.findViewById<TextView>(R.id.smb_scan_status)
        val recycler = dialogView.findViewById<RecyclerView>(R.id.smb_scan_recycler)
        val emptyText = dialogView.findViewById<TextView>(R.id.smb_scan_empty)

        lateinit var dialog: AlertDialog
        val adapter = DiscoveredHostsAdapter { host ->
            applyScannedHost(host)
            dialog.dismiss()
        }
        recycler.layoutManager = LinearLayoutManager(ctx)
        recycler.adapter = adapter

        dialog = MaterialAlertDialogBuilder(ctx, R.style.RoundedCornersDialog)
            .setTitle(R.string.smb_scan_dialog_title)
            .setView(dialogView)
            .setNeutralButton(R.string.smb_scan_rescan, null)
            .setNegativeButton(R.string.cancel, null)
            .create()

        val scanner = SmbLanScanner(ctx.applicationContext)
        lanScanner = scanner

        fun startScanNow() {
            adapter.clear()
            progress.visibility = View.VISIBLE
            emptyText.visibility = View.GONE
            statusText.setText(R.string.smb_scan_in_progress)

            scanner.startScan(object : SmbLanScanner.Listener {
                override fun onHostDiscovered(host: DiscoveredSmbHost) {
                    if (!isAdded || !dialog.isShowing) {
                        return
                    }
                    emptyText.visibility = View.GONE
                    adapter.upsert(host)
                }

                override fun onScanFinished(totalFound: Int, noLanDetected: Boolean) {
                    if (!isAdded || !dialog.isShowing) {
                        return
                    }
                    progress.visibility = View.GONE
                    when {
                        noLanDetected && adapter.itemCount == 0 -> {
                            statusText.setText(R.string.smb_scan_no_lan)
                            emptyText.visibility = View.VISIBLE
                        }
                        adapter.itemCount == 0 -> {
                            statusText.setText(R.string.smb_scan_done_empty)
                            emptyText.visibility = View.VISIBLE
                        }
                        else -> {
                            statusText.text = getString(R.string.smb_scan_done_found, adapter.itemCount)
                            emptyText.visibility = View.GONE
                        }
                    }
                }
            })
        }

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
                startScanNow()
            }
        }
        dialog.setOnDismissListener {
            scanner.stopScan()
            if (scanDialog === dialog) {
                scanDialog = null
            }
        }

        scanDialog = dialog
        dialog.show()
        startScanNow()
    }

    private fun applyScannedHost(host: DiscoveredSmbHost) {
        hostInput.setText(host.ip)
        hostLayout.error = null
        if (host.port != SmbConfigUtils.DEFAULT_SMB_PORT) {
            portInput.setText(String.format(Locale.ROOT, "%d", host.port))
        } else if (portInput.text?.toString()?.trim() == SmbConfigUtils.DEFAULT_SMB_PORT.toString()) {
            portInput.setText("")
        }
        if (!host.workgroup.isNullOrBlank()) {
            val currentDomain = domainInput.text?.toString()?.trim() ?: ""
            if (currentDomain.isEmpty() || currentDomain == SmbConfigUtils.DEFAULT_SMB_DOMAIN) {
                domainInput.setText(host.workgroup)
            }
        }
        if (!isEditMode && remoteNameInput.text.isNullOrBlank()) {
            val suggestion = SmbConfigUtils.sanitizeRemoteNameSuggestion(host.hostName ?: host.ip)
            remoteNameInput.setText(suggestion)
        }
    }

    private fun resolveThemeColor(attrId: Int): Int {
        val typedValue = TypedValue()
        requireContext().theme.resolveAttribute(attrId, typedValue, true)
        return typedValue.data
    }

    private inner class DiscoveredHostsAdapter(
        private val onHostClicked: (DiscoveredSmbHost) -> Unit
    ) : RecyclerView.Adapter<DiscoveredHostsAdapter.ViewHolder>() {

        private val items = ArrayList<DiscoveredSmbHost>()

        fun clear() {
            items.clear()
            notifyDataSetChanged()
        }

        fun upsert(host: DiscoveredSmbHost) {
            val key = "${host.ip}:${host.port}"
            val existingIdx = items.indexOfFirst { "${it.ip}:${it.port}" == key }
            if (existingIdx >= 0) {
                items[existingIdx] = host
            } else {
                items.add(host)
            }
            items.sortBy { (it.hostName ?: it.ip).lowercase() }
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val itemView = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_smb_discovered_host, parent, false)
            return ViewHolder(itemView)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = items[position]
            val title = item.hostName?.takeIf { it.isNotBlank() } ?: item.ip
            val subtitleParts = ArrayList<String>()
            subtitleParts.add("${item.ip}:${item.port}")
            if (!item.workgroup.isNullOrBlank()) {
                subtitleParts.add(item.workgroup)
            }
            holder.title.text = title
            holder.subtitle.text = subtitleParts.joinToString(" · ")
            holder.badge.setText(if (item.viaMdns) R.string.smb_scan_badge_mdns else R.string.smb_scan_badge_smb)
            holder.itemView.setOnClickListener {
                onHostClicked(item)
            }
        }

        override fun getItemCount(): Int = items.size

        inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val title: TextView = itemView.findViewById(R.id.smb_item_title)
            val subtitle: TextView = itemView.findViewById(R.id.smb_item_subtitle)
            val badge: TextView = itemView.findViewById(R.id.smb_item_badge)
        }
    }

    companion object {
        private const val ARG_EDIT_REMOTE_NAME = "edit_remote_name"
        private const val ARG_EXISTING_CONFIG = "existing_config"
        private const val STATE_ADVANCED_EXPANDED = "state_advanced_expanded"
        private const val STATE_DISCOVERED_SHARES = "state_discovered_shares"

        @JvmStatic
        fun newInstance(
            editRemoteName: String? = null,
            existingConfig: Map<String, String>? = null
        ): SmbRemoteConfigFragment {
            val fragment = SmbRemoteConfigFragment()
            val args = Bundle()
            if (!editRemoteName.isNullOrEmpty()) {
                args.putString(ARG_EDIT_REMOTE_NAME, editRemoteName)
            }
            if (!existingConfig.isNullOrEmpty()) {
                val configBundle = Bundle()
                for ((k, v) in existingConfig) {
                    configBundle.putString(k, v)
                }
                args.putBundle(ARG_EXISTING_CONFIG, configBundle)
            }
            fragment.arguments = args
            return fragment
        }
    }
}
