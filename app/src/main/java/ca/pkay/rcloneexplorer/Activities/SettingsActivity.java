package ca.pkay.rcloneexplorer.Activities;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import ca.pkay.rcloneexplorer.R;
import ca.pkay.rcloneexplorer.Settings.FileAccessSettingsFragment;
import ca.pkay.rcloneexplorer.Settings.GeneralPreferencesFragment;
import ca.pkay.rcloneexplorer.Settings.LogPreferencesFragment;
import ca.pkay.rcloneexplorer.Settings.NotificationPreferencesFragment;
import ca.pkay.rcloneexplorer.Settings.SettingsFragment;
import ca.pkay.rcloneexplorer.Settings.ThemingPreferencesFragment;
import ca.pkay.rcloneexplorer.util.ActivityHelper;

public class SettingsActivity extends AppCompatActivity implements SettingsFragment.OnSettingCategorySelectedListener {

    public final static String THEME_CHANGED = "ca.pkay.rcexplorer.SettingsActivity.THEME_CHANGED";
    private final String SAVED_THEME_CHANGE = "ca.pkay.rcexplorer.SettingsActivity.OUTSTATE_THEME_CHANGED";
    private final String SAVED_CATEGORY = "ca.pkay.rcexplorer.SettingsActivity.SELECTED_CATEGORY";
    private final String SAVED_HAS_DETAIL = "ca.pkay.rcexplorer.SettingsActivity.HAS_DETAIL";
    private final String SAVED_FRAGMENT = "ca.pkay.rcexplorer.SettingsActivity.RESTORE_FRAGMENT";
    private final String MASTER_FRAGMENT = "ca.pkay.rcexplorer.SettingsActivity.MASTER_FRAGMENT";

    private boolean themeHasChanged;
    private boolean isTwoPane;
    private int selectedCategory = SettingsFragment.GENERAL_SETTINGS;
    private boolean hasOpenDetail;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ActivityHelper.applyTheme(this);
        setContentView(R.layout.activity_settings);
        ca.pkay.rcloneexplorer.util.EdgeToEdgeHelper.enable(this);
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setDisplayHomeAsUpEnabled(true);
            actionBar.setDisplayShowHomeEnabled(true);
        }

        isTwoPane = findViewById(R.id.flSettingsMaster) != null;

        FragmentManager fragmentManager = getSupportFragmentManager();
        for (int i = 0; i < fragmentManager.getBackStackEntryCount(); i++) {
            fragmentManager.popBackStackImmediate();
        }

        Fragment existingMaster = fragmentManager.findFragmentByTag(MASTER_FRAGMENT);
        if (existingMaster != null) {
            fragmentManager.beginTransaction().remove(existingMaster).commitNow();
        }

        if (savedInstanceState != null) {
            selectedCategory = savedInstanceState.getInt(SAVED_CATEGORY, SettingsFragment.GENERAL_SETTINGS);
            hasOpenDetail = savedInstanceState.getBoolean(SAVED_HAS_DETAIL, false);
        }

        if (isTwoPane) {
            SettingsFragment masterFragment = SettingsFragment.newInstance();
            masterFragment.setSelectedCategory(selectedCategory);
            fragmentManager.beginTransaction()
                    .replace(R.id.flSettingsMaster, masterFragment, MASTER_FRAGMENT)
                    .commit();
            showCategoryDetail(selectedCategory, false);
        } else {
            startSettingsFragment();
            if (savedInstanceState != null && hasOpenDetail) {
                showCategoryDetail(selectedCategory, true);
            } else if (savedInstanceState != null) {
                Fragment fragment = fragmentManager.findFragmentByTag(SAVED_FRAGMENT);
                if (fragment != null) {
                    restoreFragment(fragment);
                }
            }
        }

        themeHasChanged = savedInstanceState != null && savedInstanceState.getBoolean(SAVED_THEME_CHANGE, false);
        updateThemeResult();
    }

    public void markThemeChanged() {
        themeHasChanged = true;
        updateThemeResult();
    }

    private void updateThemeResult() {
        Intent returnData = new Intent();
        returnData.putExtra(THEME_CHANGED, themeHasChanged);
        setResult(RESULT_OK, returnData);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(SAVED_THEME_CHANGE, themeHasChanged);
        outState.putInt(SAVED_CATEGORY, selectedCategory);
        boolean detailVisible = isTwoPane || getSupportFragmentManager().getBackStackEntryCount() > 0;
        outState.putBoolean(SAVED_HAS_DETAIL, detailVisible);
    }

    @Override
    protected void onStart() {
        super.onStart();
    }

    @Override
    public boolean onSupportNavigateUp() {
        onBackPressed();
        return true;
    }

    private void restoreFragment(Fragment fragment) {
        if (fragment instanceof GeneralPreferencesFragment) {
            showCategoryDetail(SettingsFragment.GENERAL_SETTINGS, true);
        } else if (fragment instanceof FileAccessSettingsFragment) {
            showCategoryDetail(SettingsFragment.FILE_ACCESS_SETTINGS, true);
        } else if (fragment instanceof ThemingPreferencesFragment) {
            showCategoryDetail(SettingsFragment.LOOK_AND_FEEL_SETTINGS, true);
        } else if (fragment instanceof NotificationPreferencesFragment) {
            showCategoryDetail(SettingsFragment.NOTIFICATION_SETTINGS, true);
        } else if (fragment instanceof LogPreferencesFragment) {
            showCategoryDetail(SettingsFragment.LOGGING_SETTINGS, true);
        }
    }

    private void startSettingsFragment() {
        FragmentTransaction transaction = getSupportFragmentManager().beginTransaction();
        transaction.replace(R.id.flFragment, SettingsFragment.newInstance());
        transaction.commit();
    }

    private Fragment createCategoryFragment(int category) {
        switch (category) {
            case SettingsFragment.FILE_ACCESS_SETTINGS:
                return FileAccessSettingsFragment.newInstance();
            case SettingsFragment.LOOK_AND_FEEL_SETTINGS:
                return new ThemingPreferencesFragment();
            case SettingsFragment.LOGGING_SETTINGS:
                return new LogPreferencesFragment();
            case SettingsFragment.NOTIFICATION_SETTINGS:
                return new NotificationPreferencesFragment();
            case SettingsFragment.GENERAL_SETTINGS:
            default:
                return new GeneralPreferencesFragment();
        }
    }

    private void showCategoryDetail(int category, boolean addToBackStack) {
        selectedCategory = category;
        hasOpenDetail = true;

        Fragment master = getSupportFragmentManager().findFragmentByTag(MASTER_FRAGMENT);
        if (master instanceof SettingsFragment) {
            ((SettingsFragment) master).setSelectedCategory(category);
        }

        FragmentTransaction transaction = getSupportFragmentManager().beginTransaction();
        transaction.replace(R.id.flFragment, createCategoryFragment(category), SAVED_FRAGMENT);
        if (addToBackStack) {
            transaction.addToBackStack(null);
        }
        transaction.commit();
    }

    @Override
    public void onSettingCategoryClicked(int category) {
        showCategoryDetail(category, !isTwoPane);
    }
}
