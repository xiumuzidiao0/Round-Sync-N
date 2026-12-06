package ca.pkay.rcloneexplorer.Activities;

import static ca.pkay.rcloneexplorer.util.ActivityHelper.tryStartActivityForResult;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Menu;
import android.view.MenuItem;
import android.view.SubMenu;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.Toolbar;
import androidx.core.os.LocaleListCompat;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.preference.PreferenceManager;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.navigation.NavigationView;

import org.json.JSONException;

import java.io.File;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Future;

import ca.pkay.rcloneexplorer.AppShortcutsHelper;
import ca.pkay.rcloneexplorer.BuildConfig;
import ca.pkay.rcloneexplorer.Database.json.Importer;
import ca.pkay.rcloneexplorer.Database.json.SharedPreferencesBackup;
import ca.pkay.rcloneexplorer.Dialogs.Dialogs;
import ca.pkay.rcloneexplorer.Dialogs.InputDialog;
import ca.pkay.rcloneexplorer.Dialogs.LoadingDialog;
import ca.pkay.rcloneexplorer.DualPane.DualPaneActivity;
import ca.pkay.rcloneexplorer.Fragments.FileExplorerFragment;
import ca.pkay.rcloneexplorer.Fragments.LogFragment;
import ca.pkay.rcloneexplorer.Fragments.PermissionFragment;
import ca.pkay.rcloneexplorer.Fragments.RemotesFragment;
import ca.pkay.rcloneexplorer.Fragments.TasksFragment;
import ca.pkay.rcloneexplorer.Fragments.TriggerFragment;
import ca.pkay.rcloneexplorer.Items.RemoteItem;
import ca.pkay.rcloneexplorer.R;
import ca.pkay.rcloneexplorer.Rclone;
import ca.pkay.rcloneexplorer.RemoteConfig.RemoteConfigHelper;
import ca.pkay.rcloneexplorer.Services.StreamingService;
import ca.pkay.rcloneexplorer.Services.TriggerService;
import ca.pkay.rcloneexplorer.util.ActivityHelper;
import ca.pkay.rcloneexplorer.util.AppExecutors;
import ca.pkay.rcloneexplorer.util.FLog;
import ca.pkay.rcloneexplorer.util.PermissionManager;
import ca.pkay.rcloneexplorer.util.SharedPreferencesUtil;
import de.felixnuesse.extract.updates.UpdateChecker;
import es.dmoral.toasty.Toasty;

public class MainActivity extends AppCompatActivity
        implements NavigationView.OnNavigationItemSelectedListener,
        RemotesFragment.OnRemoteClickListener,
        RemotesFragment.AddRemoteToNavDrawer,
        InputDialog.OnPositive {

    private static final String TAG = "MainActivity";
    public static final String MAIN_ACTIVITY_START_LOG = "MAIN_ACTIVITY_START_LOG";
    public static final String MAIN_ACTIVITY_START_IMPORT = "MAIN_ACTIVITY_START_IMPORT";
    public static final String MAIN_ACTIVITY_START_EXPORT = "MAIN_ACTIVITY_START_EXPORT";
    private static final int READ_REQUEST_CODE = 42; // code when opening rclone config file
    private static final int REQUEST_PERMISSION_CODE = 62; // code when requesting permissions
    private static final int REQUEST_PERMISSION_CODE_POST_NOTIFICATIONS = 63;
    private static final int SETTINGS_CODE = 71; // code when coming back from settings
    private static final int WRITE_REQUEST_CODE = 81; // code when exporting config
    private final String FILE_EXPLORER_FRAGMENT_TAG = "ca.pkay.rcexplorer.MAIN_ACTIVITY_FILE_EXPLORER_TAG";
    private NavigationView navigationView;
    private DrawerLayout drawer;
    private Rclone rclone;
    private Fragment fragment;
    private Context context;
    private HashMap<Integer, RemoteItem> drawerPinnedRemoteIds;
    private int availableDrawerPinnedRemoteId;
    private Uri pendingEncryptedBackupUri;
    @Nullable
    private String pendingExportPassword;
    private Future<?> refreshLocalAliasesFuture;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ActivityHelper.applyTheme(this);

        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(this);
        migrateLegacyLocalePreference(sharedPreferences);
        boolean allPermissionsGranted = (new PermissionManager(this)).hasAllRequiredPermissions();
        boolean completedIntroOnce = OnboardingActivity.Companion.completedIntro(this);
        if(!allPermissionsGranted || !completedIntroOnce) {
            startActivity(new Intent(this, OnboardingActivity.class));
            finish();
        }


        context = this;
        drawerPinnedRemoteIds = new HashMap<>();
        availableDrawerPinnedRemoteId = 2;
        setContentView(R.layout.activity_main);
        ca.pkay.rcloneexplorer.util.EdgeToEdgeHelper.enable(this);
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        View rootLayout = findViewById(R.id.drawer_layout);
        drawer = (rootLayout instanceof DrawerLayout) ? (DrawerLayout) rootLayout : null;
        ActionBar actionbar = getSupportActionBar();
        if (actionbar != null) {
            boolean showDrawerToggle = !hasPersistentNavDrawer();
            actionbar.setDisplayHomeAsUpEnabled(showDrawerToggle);
            if (showDrawerToggle) {
                actionbar.setHomeAsUpIndicator(R.drawable.ic_menu);
            }
        }

        navigationView = findViewById(R.id.nav_view);
        navigationView.setNavigationItemSelectedListener(this);

        rclone = new Rclone(this);

        findViewById(R.id.locked_config_btn).setOnClickListener(v -> askForConfigPassword());

        Intent intent = getIntent();
        Bundle bundle = intent.getExtras();

        int lastVersionCode = sharedPreferences.getInt(getString(R.string.pref_key_version_code), -1);
        String lastVersionName = sharedPreferences.getString(getString(R.string.pref_key_version_name), "");
        int currentVersionCode = BuildConfig.VERSION_CODE / 10; // drop ABI flag digit
        String currentVersionName = BuildConfig.VERSION_NAME;

        if (lastVersionCode < currentVersionCode || !lastVersionName.equals(currentVersionName)) {
            if (lastVersionCode == 9) {
                AppShortcutsHelper.removeAllAppShortcuts(this);
                AppShortcutsHelper.populateAppShortcuts(this, rclone.getRemotes());
            }

            startRemotesFragment();

            SharedPreferences.Editor editor = sharedPreferences.edit();
            editor.putInt(getString(R.string.pref_key_version_code), currentVersionCode);
            editor.putString(getString(R.string.pref_key_version_name), currentVersionName);
            editor.apply();
        } else if (rclone.isConfigEncrypted()) {
            askForConfigPassword();
        } else if (savedInstanceState != null) {
            fragment = getSupportFragmentManager().findFragmentByTag(FILE_EXPLORER_FRAGMENT_TAG);
            if (fragment == null) {
                fragment = getSupportFragmentManager().findFragmentById(R.id.flFragment);
            }
            if (fragment == null) {
                startRemotesFragment();
            } else {
                syncNavSelectionForFragment(fragment);
            }
        } else if (bundle != null && bundle.containsKey(AppShortcutsHelper.APP_SHORTCUT_REMOTE_NAME)) {
            String remoteName = bundle.getString(AppShortcutsHelper.APP_SHORTCUT_REMOTE_NAME);
            RemoteItem remoteItem = rclone.getRemoteItemFromName(remoteName);
            if (remoteItem != null) {
                AppShortcutsHelper.reportAppShortcutUsage(this, remoteItem.getName());
                startRemote(remoteItem, false);
            } else {
                Toasty.error(this, getString(R.string.remote_not_found), Toast.LENGTH_SHORT, true).show();
                finish();
            }
        } else {
            startRemotesFragment();
        }

        if(MAIN_ACTIVITY_START_LOG.equals(intent.getAction())){
            startLogFragment();
        }

        //todo: Migrate import and export out of the main activity
        if(MAIN_ACTIVITY_START_IMPORT.equals(intent.getAction())){
            startConfigImportFlow();
        }

        //todo: Migrate import and export out of the main activity
        if(MAIN_ACTIVITY_START_EXPORT.equals(intent.getAction())){
            startConfigExportFlow();
        }

        findViewById(R.id.navAbout).setOnClickListener(v -> {
            Intent aboutIntent = new Intent(this, AboutActivity.class);
            startActivity(aboutIntent);
        });

        findViewById(R.id.navSettings).setOnClickListener(v -> {
            Intent settingsIntent = new Intent(this, SettingsActivity.class);
            tryStartActivityForResult(this, settingsIntent, SETTINGS_CODE);
        });

        pinRemotesToDrawer();
        updatePermissionFragmentVisibility();
        TriggerService triggerService = new TriggerService(context);
        triggerService.queueTrigger();

        ca.pkay.rcloneexplorer.Preview.PreviewCacheManager.autoPruneAsync(this);
        (new UpdateChecker(this)).schedule();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updatePermissionFragmentVisibility();
        if(MAIN_ACTIVITY_START_LOG.equals(getIntent().getAction())){
            startLogFragment();
            navigationView.setCheckedItem(R.id.nav_logs);
        }
    }

    @Override
    protected void onPostCreate(@Nullable Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        requestPermissions();
    }

    private void migrateLegacyLocalePreference(SharedPreferences prefs) {
        String localeKey = getString(R.string.pref_key_locale);
        if (!prefs.contains(localeKey)) {
            return;
        }
        String savedLocale = prefs.getString(localeKey, null);
        prefs.edit().remove(localeKey).apply();
        if (savedLocale != null && !savedLocale.isEmpty()
                && AppCompatDelegate.getApplicationLocales().isEmpty()) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(savedLocale));
        }
    }

    public boolean hasPersistentNavDrawer() {
        return drawer == null;
    }

    private void syncNavSelectionForFragment(@NonNull Fragment currentFragment) {
        if (currentFragment instanceof RemotesFragment) {
            navigationView.setCheckedItem(R.id.nav_remotes);
        } else if (currentFragment instanceof TasksFragment) {
            navigationView.setCheckedItem(R.id.nav_tasks);
        } else if (currentFragment instanceof TriggerFragment) {
            navigationView.setCheckedItem(R.id.nav_trigger);
        } else if (currentFragment instanceof LogFragment) {
            navigationView.setCheckedItem(R.id.nav_logs);
        } else if (currentFragment instanceof PermissionFragment) {
            navigationView.setCheckedItem(R.id.nav_permissions);
        }
    }

    private void resetToolbarForTopLevelNavigation() {
        ActionBar actionbar = getSupportActionBar();
        if (actionbar != null) {
            boolean showDrawerToggle = !hasPersistentNavDrawer();
            actionbar.setDisplayHomeAsUpEnabled(showDrawerToggle);
            if (showDrawerToggle) {
                actionbar.setHomeAsUpIndicator(R.drawable.ic_menu);
            }
        }
        View breadcrumbView = findViewById(R.id.breadcrumb_view);
        if (breadcrumbView != null) {
            breadcrumbView.setVisibility(View.GONE);
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home && !(fragment instanceof FileExplorerFragment)) {
            openNavigationDrawer();
            return true;
        } else {
            return super.onOptionsItemSelected(item);
        }
    }

    public void openNavigationDrawer() {
        if (drawer != null) {
            drawer.openDrawer(GravityCompat.START);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        // result from file picker (for importing config file)
        if (requestCode == READ_REQUEST_CODE && resultCode == Activity.RESULT_OK) {
            Uri uri;
            if (data != null) {
                uri = data.getData();
                startImportArchive(uri, null);
            }
        } else if (requestCode == SETTINGS_CODE && resultCode == RESULT_OK) {
            boolean themeChanged = data.getBooleanExtra(SettingsActivity.THEME_CHANGED, false);
            if (themeChanged) {
                recreate();
            }
        } else if (requestCode == WRITE_REQUEST_CODE && resultCode == RESULT_OK) {
            Uri uri;
            if (data != null) {
                uri = data.getData();
                String exportPassword = pendingExportPassword;
                pendingExportPassword = null;
                startExportArchive(uri, exportPassword);
            }
        } else if (requestCode == FileExplorerFragment.STREAMING_INTENT_RESULT) {
            Intent serveIntent = new Intent(this, StreamingService.class);
            context.stopService(serveIntent);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        for (int i = 0; i < permissions.length; i++) {
            switch (permissions[i]) {
                case Manifest.permission.WRITE_EXTERNAL_STORAGE:
                    maybeRefreshLocalAliases();
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // TODO: document deletion on exit
        File dir = getExternalCacheDir();
        if (dir != null && dir.isDirectory()) {
            String[] children = dir.list();
            for (String aChildren : children) {
                new File(dir, aChildren).delete();
            }
        }
    }

    @Override
    public void onBackPressed() {
        boolean superOnBackPressed = true;

        // Always hide search icon when fragments go back
        View searchButton = this.findViewById(R.id.searchButton);
        if (searchButton != null) {
            searchButton.setVisibility(View.INVISIBLE);
        }

        if (drawer != null && drawer.isDrawerOpen(GravityCompat.START)) {
            drawer.closeDrawer(GravityCompat.START);
        } else if (fragment != null) {
            if(fragment instanceof FileExplorerFragment){
                if (((FileExplorerFragment) fragment).onBackButtonPressed()) {
                    return;
                } else {
                    fragment = null;
                    resetToolbarForTopLevelNavigation();
                }
            } else if(fragment instanceof TasksFragment){
                startRemotesFragment();
                superOnBackPressed=false;
            } else if(fragment instanceof TriggerFragment){
                startRemotesFragment();
                superOnBackPressed=false;
            }
        }
        if(superOnBackPressed){
            super.onBackPressed();
        }
    }

    @Override
    public boolean onNavigationItemSelected(@NonNull MenuItem item) {
        // Handle navigation view item clicks here.

        // Always hide search icon when fragments go back
        View searchButton = this.findViewById(R.id.searchButton);
        searchButton.setVisibility(View.INVISIBLE);

        int id = item.getItemId();
        if (id == R.id.nav_dual_pane) {
            if (drawer != null) {
                drawer.closeDrawer(GravityCompat.START);
            }
            startActivity(new Intent(this, DualPaneActivity.class));
            return true;
        }
        navigationView.setCheckedItem(id);
        if (drawerPinnedRemoteIds.containsKey(id)) {
            startPinnedRemote(drawerPinnedRemoteIds.get(id));
            return true;
        }

        // set the last used fragment on each call.
        switch (id) {
            case R.id.nav_remotes:
            case R.id.nav_tasks:
            case R.id.nav_trigger:
            case R.id.nav_logs:
            case R.id.nav_permissions:
                SharedPreferencesUtil.Companion.setLastOpenFragment(this, id);
                break;
            case R.id.nav_import:
            case R.id.nav_export:
                SharedPreferencesUtil.Companion.setLastOpenFragment(this, R.id.nav_remotes);
                break;
        }
        startFragmentById(id);

        if (drawer != null) {
            drawer.closeDrawer(GravityCompat.START);
        }
        return true;
    }

    private void startFragmentById(int id){
        switch (id) {
            case R.id.nav_remotes:
                startRemotesFragment();
                break;
            case R.id.nav_tasks:
                startTasksFragment();
                break;
            case R.id.nav_trigger:
                startTriggerFragment();
                break;
            case R.id.nav_logs:
                startLogFragment();
                break;
            case R.id.nav_permissions:
                startPermissionFragment();
                break;
        }
    }

    private void startConfigExportFlow() {
        showBackupExportDialog();
    }

    private void showBackupExportDialog() {
        int horizontalPad = Math.round(24 * getResources().getDisplayMetrics().density);
        int topPad = Math.round(8 * getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(horizontalPad, topPad, horizontalPad, 0);

        EditText passwordInput = new EditText(this);
        passwordInput.setHint(R.string.backup_export_password_hint);
        passwordInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        container.addView(passwordInput);

        EditText confirmInput = new EditText(this);
        confirmInput.setHint(R.string.backup_export_password_confirm_hint);
        confirmInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        container.addView(confirmInput);

        AlertDialog dialog = new MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog)
                .setTitle(R.string.backup_export_dialog_title)
                .setMessage(R.string.backup_export_dialog_message)
                .setView(container)
                .setNegativeButton(R.string.cancel, (d, which) -> d.dismiss())
                .setNeutralButton(R.string.backup_export_no_password, (d, which) -> {
                    pendingExportPassword = null;
                    exportConfigFile(false);
                })
                .setPositiveButton(R.string.backup_export_continue, null)
                .create();

        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String pwd = passwordInput.getText() != null ? passwordInput.getText().toString() : "";
            String confirm = confirmInput.getText() != null ? confirmInput.getText().toString() : "";
            if (!pwd.equals(confirm)) {
                Toasty.warning(this, getString(R.string.backup_password_mismatch), Toast.LENGTH_SHORT, true).show();
                return;
            }
            if (pwd.isEmpty()) {
                pendingExportPassword = null;
                dialog.dismiss();
                exportConfigFile(false);
            } else {
                pendingExportPassword = pwd;
                dialog.dismiss();
                exportConfigFile(true);
            }
        });
    }

    private void startConfigImportFlow() {
        Uri configUri;
        if (rclone.isConfigFileCreated()) {
            warnUserAboutOverwritingConfiguration();
        } else if(null != (configUri = rclone.searchExternalConfig())) {
            askUseExternalConfig(configUri);
        } else {
            importConfigFile();
        }
    }

    private void startTasksFragment(){
        startFragment(TasksFragment.newInstance());
    }

    private void startTriggerFragment() {
        startFragment(TriggerFragment.newInstance());
    }

    private void startLogFragment() {
        startFragment(LogFragment.newInstance());
    }

    private void startPermissionFragment() {
        startFragment(PermissionFragment.Companion.newInstance());
    }

    private void startFragment(Fragment fragmentToStart) {
        fragment = fragmentToStart;
        resetToolbarForTopLevelNavigation();
        FragmentManager fragmentManager = getSupportFragmentManager();

        for (int i = 0; i < fragmentManager.getBackStackEntryCount(); i++) {
            fragmentManager.popBackStack();
        }

        if (!isFinishing()) {
            fragmentManager.beginTransaction().replace(R.id.flFragment, fragment).commitAllowingStateLoss();
        }
    }

    private void pinRemotesToDrawer() {
        Menu menu = navigationView.getMenu();
        MenuItem existingMenu = menu.findItem(1);
        if (existingMenu != null) {
            return;
        }

        SubMenu subMenu = menu.addSubMenu(R.id.drawer_pinned_header, 1, Menu.NONE, R.string.nav_drawer_pinned_header);

        List<RemoteItem> remoteItems = rclone.getRemotes();
        Collections.sort(remoteItems);
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        Set<String> renamedRemotes = sharedPreferences.getStringSet(getString(R.string.pref_key_renamed_remotes), new HashSet<>());
        for(RemoteItem item : remoteItems) {
            if(renamedRemotes.contains(item.getName())) {
                String displayName = sharedPreferences.getString(
                        getString(R.string.pref_key_renamed_remote_prefix, item.getName()), item.getName());
                item.setDisplayName(displayName);
            }
        }
        for (RemoteItem remoteItem : remoteItems) {
            if (remoteItem.isDrawerPinned()) {
                MenuItem menuItem = subMenu.add(R.id.nav_pinned, availableDrawerPinnedRemoteId, Menu.NONE, remoteItem.getDisplayName());
                drawerPinnedRemoteIds.put(availableDrawerPinnedRemoteId, remoteItem);
                availableDrawerPinnedRemoteId++;
                menuItem.setIcon(remoteItem.getRemoteIcon());
            }
        }
    }

    public void startRemotesFragment() {
        fragment = RemotesFragment.newInstance();
        resetToolbarForTopLevelNavigation();
        FragmentManager fragmentManager = getSupportFragmentManager();

        for (int i = 0; i < fragmentManager.getBackStackEntryCount(); i++) {
            fragmentManager.popBackStack();
        }

        if (!isFinishing()) {
            fragmentManager.beginTransaction().replace(R.id.flFragment, fragment).commitAllowingStateLoss();
        }
        navigationView.setCheckedItem(R.id.nav_remotes);
    }

    private void warnUserAboutOverwritingConfiguration() {
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context, R.style.RoundedCornersDialog);
        builder.setTitle(R.string.replace_config_file_question);
        builder.setMessage(R.string.config_file_lost_statement);
        builder.setPositiveButton(R.string.continue_statement, (dialogInterface, i) -> {
            dialogInterface.cancel();
            Uri configUri;
            if(null != (configUri = rclone.searchExternalConfig())){
                askUseExternalConfig(configUri);
            } else {
                importConfigFile();
            }
        });
        builder.setNegativeButton(R.string.cancel, (dialogInterface, i) -> dialogInterface.cancel());
        builder.show();
    }

    public void askUseExternalConfig(final Uri uri) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle(R.string.config_use_external_question);
        builder.setMessage(context.getString(R.string.config_import_external_explain, uri.toString()));
        builder.setPositiveButton(R.string.continue_statement, (dialogInterface, i) -> {
            dialogInterface.cancel();
            startImportArchive(uri, null);
        });
        builder.setNegativeButton(R.string.cancel, (dialogInterface, i) -> {
            dialogInterface.cancel();
            importConfigFile();
        });
        builder.show();
    }

    private void askForConfigPassword() {
        findViewById(R.id.locked_config).setVisibility(View.VISIBLE);
        new InputDialog()
                .setTitle(R.string.config_password_protected)
                .setMessage(R.string.please_enter_password)
                .setNegativeButton(R.string.cancel)
                .setPositiveButton(R.string.okay_confirmation)
                .setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD)
                .setTag("rclone_config_password")
                .show(getSupportFragmentManager(), "input dialog");
    }

    private void askForBackupPassword(Uri uri) {
        pendingEncryptedBackupUri = uri;
        new InputDialog()
                .setTitle(R.string.backup_password_required_title)
                .setMessage(R.string.backup_password_required_message)
                .setNegativeButton(R.string.cancel)
                .setPositiveButton(R.string.okay_confirmation)
                .setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD)
                .setTag("backup_password")
                .show(getSupportFragmentManager(), "backup password dialog");
    }

    /*
     * Input Dialog callback
     */
    @Override
    public void onPositive(String tag, String input) {
        if ("backup_password".equals(tag) && pendingEncryptedBackupUri != null) {
            startImportArchive(pendingEncryptedBackupUri, input);
        } else {
            startDecryptConfig(input);
        }
    }

    public void importConfigFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");

        tryStartActivityForResult(this, intent, READ_REQUEST_CODE);
    }

    public void exportConfigFile() {
        exportConfigFile(false);
    }

    private void exportConfigFile(boolean encrypted) {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(encrypted ? "application/octet-stream" : "application/zip");
        SimpleDateFormat date = new SimpleDateFormat("yyyy-MM-dd_HHmmss");
        String localTime = date.format(Calendar.getInstance().getTime());
        String ext = encrypted ? ".rsbak" : ".zip";

        intent.putExtra(Intent.EXTRA_TITLE, getString(R.string.app_name) + "-backup-" + localTime + ext);
        tryStartActivityForResult(this, intent, WRITE_REQUEST_CODE);
    }

    public void requestPermissions() {
        maybeRefreshLocalAliases();
    }

    private void updatePermissionFragmentVisibility() {
        Menu navMenu = navigationView.getMenu();
        if((new PermissionManager(this).hasAllPermissions())) {
            navMenu.findItem(R.id.nav_permissions).setVisible(false);
        } else {
            navMenu.findItem(R.id.nav_permissions).setVisible(true);
        }

    }

    @Override
    public void onRemoteClick(RemoteItem remote) {
        startRemote(remote, true);
    }

    private void startRemote(RemoteItem remote, boolean addToBackStack) {
        fragment = FileExplorerFragment.newInstance(remote);
        FragmentTransaction transaction = getSupportFragmentManager().beginTransaction();
        transaction.replace(R.id.flFragment, fragment, FILE_EXPLORER_FRAGMENT_TAG);
        if (addToBackStack) {
            transaction.addToBackStack(null);
        }
        transaction.commit();

        AppShortcutsHelper.reportAppShortcutUsage(this, remote.getName());
        //navigationView.getMenu().getItem(0).setChecked(false);
    }

    private void startPinnedRemote(RemoteItem remoteItem) {
        if (fragment != null && fragment instanceof FileExplorerFragment) {
            FragmentManager fragmentManager = getSupportFragmentManager();

            // this is the case when remote gets started from a shortcut
            // therefore back should exit the app, and not go into remotes screen
            if (fragmentManager.getBackStackEntryCount() == 0) {
                startRemote(remoteItem, false);
            } else {
                for (int i = 0; i < fragmentManager.getBackStackEntryCount(); i++) {
                    fragmentManager.popBackStack();
                }

                startRemote(remoteItem, true);
            }
        } else {
            startRemote(remoteItem, true);
        }

        if (drawer != null) {
            drawer.closeDrawer(GravityCompat.START);
        }
    }

    @Override
    public void addRemoteToNavDrawer() {
        Menu menu = navigationView.getMenu();

        // remove all items and add them again so that it's in alpha order
        menu.removeItem(1);
        drawerPinnedRemoteIds.clear();
        availableDrawerPinnedRemoteId = 1;

        pinRemotesToDrawer();
    }

    @Override
    public void removeRemoteFromNavDrawer() {
        Menu menu = navigationView.getMenu();

        // remove all items and add them again so that it's in alpha order
        menu.removeItem(1);
        drawerPinnedRemoteIds.clear();
        availableDrawerPinnedRemoteId = 1;

        pinRemotesToDrawer();
    }

    private void startExportArchive(Uri uri, @Nullable String exportPassword) {
        LoadingDialog loadingDialog = new LoadingDialog()
                .setTitle(R.string.backup_exporting)
                .setCanCancel(false);
        if (!getSupportFragmentManager().isStateSaved()) {
            loadingDialog.show(getSupportFragmentManager(), "export loading dialog");
        }
        AppExecutors.io().execute(() -> {
            Exception failure = null;
            try {
                rclone.exportBackupArchive(uri, exportPassword);
            } catch (IOException | GeneralSecurityException e) {
                failure = e;
            }
            Exception finalFailure = failure;
            AppExecutors.runOnMain(() -> {
                Dialogs.dismissSilently(loadingDialog);
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (finalFailure == null) {
                    Toasty.success(this, getString(R.string.backup_export_success), Toast.LENGTH_SHORT, true).show();
                } else {
                    FLog.e(TAG, "Could not export backup archive to %s", finalFailure, uri);
                    Toasty.error(this, getString(R.string.error_exporting_config_file), Toast.LENGTH_SHORT, true).show();
                }
            });
        });
    }

    private void startImportArchive(Uri uri, @Nullable String password) {
        findViewById(R.id.locked_config).setVisibility(View.GONE);
        LoadingDialog loadingDialog = new LoadingDialog()
                .setTitle(R.string.copying_rclone_config)
                .setCanCancel(false);
        if (!getSupportFragmentManager().isStateSaved()) {
            loadingDialog.show(getSupportFragmentManager(), "import loading dialog");
        }

        AppExecutors.io().execute(() -> {
            Rclone.BackupImportResult result = rclone.importBackupArchive(uri, password);
            AppExecutors.runOnMain(() -> {
                Dialogs.dismissSilently(loadingDialog);
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (result.status == Rclone.BackupImportStatus.NEED_PASSWORD) {
                    askForBackupPassword(uri);
                    return;
                }
                if (result.status == Rclone.BackupImportStatus.WRONG_PASSWORD) {
                    Toasty.error(context, getString(R.string.backup_wrong_password), Toast.LENGTH_LONG, true).show();
                    askForBackupPassword(uri);
                    return;
                }
                if (result.status != Rclone.BackupImportStatus.SUCCESS) {
                    pendingEncryptedBackupUri = null;
                    String errorMessage = getString(R.string.copying_rclone_config_fail);
                    switch (result.status) {
                        case INVALID_RCLONE_CONF:
                            errorMessage = getString(R.string.import_configuration_fail_rclone);
                            break;
                        case INVALID_ARCHIVE:
                            errorMessage = getString(R.string.import_configuration_fail_zip_conf_missing);
                            break;
                        case INVALID_JSON:
                            errorMessage = getString(R.string.import_configuration_fail_zip_json_missing);
                            break;
                    }
                    Toasty.error(context, errorMessage, Toast.LENGTH_LONG, true).show();
                    return;
                }

                pendingEncryptedBackupUri = null;
                new TriggerService(context).queueTrigger();

                SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
                if (sharedPreferences.getBoolean(getString(R.string.pref_key_enable_saf), false)) {
                    RemoteConfigHelper.enableSaf(context);
                }

                SharedPreferences.Editor editor = sharedPreferences.edit();
                if (!result.importedFullArchive) {
                    editor.remove(getString(R.string.shared_preferences_pinned_remotes));
                    editor.remove(getString(R.string.shared_preferences_drawer_pinned_remotes));
                    editor.remove(getString(R.string.shared_preferences_hidden_remotes));
                }
                editor.remove(getString(R.string.pref_key_accessible_storage_locations));
                editor.apply();

                Menu navMenu = navigationView.getMenu();
                navMenu.removeItem(1);
                drawerPinnedRemoteIds.clear();
                availableDrawerPinnedRemoteId = 1;

                if (rclone.isConfigEncrypted()) {
                    pinRemotesToDrawer();
                    askForConfigPassword();
                } else {
                    if (result.importedFullArchive) {
                        Toasty.success(context, getString(R.string.backup_import_success_full), Toast.LENGTH_SHORT, true).show();
                    }
                    AppShortcutsHelper.removeAllAppShortcuts(context);
                    AppShortcutsHelper.populateAppShortcuts(context, rclone.getRemotes());
                    pinRemotesToDrawer();
                    startRemotesFragment();
                }
            });
        });
    }

    private void maybeRefreshLocalAliases() {
        boolean refreshLocalAliases = PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(getString(R.string.pref_key_refresh_local_aliases), true);
        if (!refreshLocalAliases || !isLocalAliasRefreshRequired()) {
            return;
        }
        FLog.d(TAG, "Reloading local path aliases");
        if (isFinishing() || isDestroyed() || getSupportFragmentManager().isStateSaved()) {
            FLog.w(TAG, "Invalid state, stopping drive refresh");
            return;
        }
        View lockedView = findViewById(R.id.locked_config);
        if (lockedView != null) {
            lockedView.setVisibility(View.GONE);
        }
        LoadingDialog loadingDialog = new LoadingDialog()
                .setTitle(R.string.refreshing_local_alias_remotes)
                .setCanCancel(false);
        loadingDialog.show(getSupportFragmentManager(), "loading dialog");

        if (refreshLocalAliasesFuture != null) {
            refreshLocalAliasesFuture.cancel(true);
        }
        refreshLocalAliasesFuture = AppExecutors.io().submit(() -> {
            refreshLocalAliasesSync();
            AppExecutors.runOnMain(() -> {
                Dialogs.dismissSilently(loadingDialog);
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                AppShortcutsHelper.removeAllAppShortcuts(context);
                AppShortcutsHelper.populateAppShortcuts(context, rclone.getRemotes());
                Menu navMenu = navigationView.getMenu();
                navMenu.removeItem(1);
                drawerPinnedRemoteIds.clear();
                availableDrawerPinnedRemoteId = 1;
                pinRemotesToDrawer();

                if (fragment instanceof RemotesFragment) {
                    startRemotesFragment();
                }
            });
        });
    }

    private boolean isLocalAliasPermissible(File file) {
        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
            return Environment.isExternalStorageLegacy(file);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager(file);
        } else {
            return true;
        }
    }

    private boolean isLocalAliasRefreshRequired() {
        String[] externalVolumes = null;
        String persisted = PreferenceManager.getDefaultSharedPreferences(context)
                .getString(getString(R.string.pref_key_accessible_storage_locations), null);
        if (null != persisted) {
            externalVolumes = persisted.split("\\|");
        }
        File[] externalDirs = context.getExternalFilesDirs(null);
        List<String> permissiblePaths = new ArrayList<>();
        for (File f : externalDirs) {
            if (f != null) {
                File root = getAliasRootOrSelf(f);
                if (isLocalAliasPermissible(root)) {
                    permissiblePaths.add(root.getAbsolutePath());
                }
            }
        }
        String[] current = permissiblePaths.toArray(new String[0]);

        if (Arrays.deepEquals(externalVolumes, current)) {
            FLog.d(TAG, "Storage volumes not changed, no refresh required");
            return false;
        } else {
            FLog.d(TAG, "Storage volumnes changed, refresh required");
            persisted = TextUtils.join("|", current);
            PreferenceManager.getDefaultSharedPreferences(context).edit()
                    .putString(getString(R.string.pref_key_accessible_storage_locations), persisted).apply();
            return true;
        }
    }

    private void refreshLocalAliasesSync() {
        if (Thread.currentThread().isInterrupted()) {
            return;
        }
        SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(context);
        Set<String> generated = new HashSet<>(pref.getStringSet(getString(R.string.pref_key_local_alias_remotes), new HashSet<>()));
        Set<String> renamed = new HashSet<>(pref.getStringSet(getString(R.string.pref_key_renamed_remotes), new HashSet<>()));
        SharedPreferences.Editor editor = pref.edit();
        for (String remote : generated) {
            rclone.deleteRemote(remote);
            renamed.remove(remote);
            editor.remove(getString(R.string.pref_key_renamed_remote_prefix, remote));
        }
        editor.putStringSet(getString(R.string.pref_key_renamed_remotes), renamed);
        editor.apply();

        File[] dirs = context.getExternalFilesDirs(null);
        for (File file : dirs) {
            if (null == file || Thread.currentThread().isInterrupted()) {
                continue;
            }
            if (file.getPath().contains(BuildConfig.APPLICATION_ID)) {
                try {
                    File root = getAliasVolumeRoot(file);
                    if (root.canRead()) {
                        addLocalAliasRemote(root);
                    } else if (file.canRead()) {
                        addLocalAliasRemote(file);
                    }
                } catch (NullPointerException | IOException e) {
                    FLog.w(TAG, "refreshLocalAliasesSync: could not read file", e);
                }
            }
        }
    }

    private File getAliasRootOrSelf(File file) {
        File root = getAliasVolumeRoot(file);
        return root.canRead() ? root : file;
    }

    private File getAliasVolumeRoot(File file) {
        String path = file.getAbsolutePath();
        int levelsUp = 0;
        int index = path.length();
        while (levelsUp++ <= 3) {
            index = path.lastIndexOf('/', index - 1);
        }
        return new File(path.substring(0, index));
    }

    private void addLocalAliasRemote(File root) throws IOException {
        SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(context);
        String name = root.getCanonicalPath();
        String id = UUID.randomUUID().toString();
        String emulatedId = "5d44cd8d-397c-4107-b79b-17f2b6a071e8";
        try {
            if (Environment.isExternalStorageEmulated(root)) {
                id = emulatedId;
            }
        } catch (IllegalArgumentException e) {
            FLog.e(TAG, "addLocalAliasRemote: %s is not a valid path", e, name);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            StorageManager storageManager = (StorageManager) getSystemService(Context.STORAGE_SERVICE);
            StorageVolume storageVolume = storageManager != null ? storageManager.getStorageVolume(root) : null;
            if (null != storageVolume) {
                name = storageVolume.getDescription(context);
                if (null != storageVolume.getUuid()) {
                    id = storageVolume.getUuid();
                }
            }
        }

        String path = root.getAbsolutePath();
        ArrayList<String> options = new ArrayList<>();
        options.add(id);
        options.add("alias");
        options.add("remote");
        options.add(path);
        FLog.d(TAG, "Adding local remote [%s] remote = %s", id, path);
        Process process = rclone.configCreate(options);
        if (null == process) {
            return;
        }
        try {
            process.waitFor();
            if (process.exitValue() != 0) {
                FLog.w(TAG, "addLocalAliasRemote: process error");
                return;
            }
        } catch (InterruptedException e) {
            FLog.e(TAG, "addLocalAliasRemote: process error", e);
            return;
        }
        Set<String> renamedRemotes = new HashSet<>(pref.getStringSet(getString(R.string.pref_key_renamed_remotes), new HashSet<>()));
        Set<String> pinnedRemotes = new HashSet<>(pref.getStringSet(getString(R.string.shared_preferences_drawer_pinned_remotes), new HashSet<>()));
        Set<String> generatedRemotes = new HashSet<>(pref.getStringSet(getString(R.string.pref_key_local_alias_remotes), new HashSet<>()));
        renamedRemotes.add(id);
        pinnedRemotes.add(id);
        generatedRemotes.add(id);
        pref.edit()
                .putStringSet(getString(R.string.pref_key_renamed_remotes), renamedRemotes)
                .putString(getString(R.string.pref_key_renamed_remote_prefix, id), name)
                .putStringSet(getString(R.string.shared_preferences_drawer_pinned_remotes), pinnedRemotes)
                .putStringSet(getString(R.string.pref_key_local_alias_remotes), generatedRemotes)
                .apply();
    }

    private void startDecryptConfig(String password) {
        LoadingDialog loadingDialog = new LoadingDialog()
                .setTitle(R.string.working)
                .setCanCancel(false);
        if (!getSupportFragmentManager().isStateSaved()) {
            loadingDialog.show(getSupportFragmentManager(), "decrypt loading dialog");
        }
        AppExecutors.io().execute(() -> {
            boolean success = rclone.decryptConfig(password);
            AppExecutors.runOnMain(() -> {
                Dialogs.dismissSilently(loadingDialog);
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (!success) {
                    Toasty.error(context, getString(R.string.error_unlocking_config), Toast.LENGTH_LONG, true).show();
                    askForConfigPassword();
                } else {
                    findViewById(R.id.locked_config).setVisibility(View.GONE);
                    AppShortcutsHelper.removeAllAppShortcuts(context);
                    AppShortcutsHelper.populateAppShortcuts(context, rclone.getRemotes());
                }
            });
        });
    }
}
