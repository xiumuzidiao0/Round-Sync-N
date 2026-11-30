package ca.pkay.rcloneexplorer.Settings;

import static ca.pkay.rcloneexplorer.Activities.MainActivity.MAIN_ACTIVITY_START_EXPORT;
import static ca.pkay.rcloneexplorer.Activities.MainActivity.MAIN_ACTIVITY_START_IMPORT;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import ca.pkay.rcloneexplorer.Activities.MainActivity;
import ca.pkay.rcloneexplorer.R;

public class SettingsFragment extends Fragment {

    public final static int GENERAL_SETTINGS = 1;
    public final static int FILE_ACCESS_SETTINGS = 2;
    public final static int LOOK_AND_FEEL_SETTINGS = 3;
    public final static int LOGGING_SETTINGS = 4;
    public final static int NOTIFICATION_SETTINGS = 5;

    private static final String ARG_SELECTED_CATEGORY = "selected_category";
    private OnSettingCategorySelectedListener clickListener;
    private int selectedCategory = -1;
    private View rootView;

    public interface OnSettingCategorySelectedListener {
        void onSettingCategoryClicked(int category);
    }

    /**
     * Mandatory empty constructor for the fragment manager to instantiate the
     * fragment (e.g. upon screen orientation changes).
     */
    public SettingsFragment() {
    }

    public static SettingsFragment newInstance() {
        return new SettingsFragment();
    }

    public void setSelectedCategory(int category) {
        this.selectedCategory = category;
        updateSelectedHighlight();
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            selectedCategory = savedInstanceState.getInt(ARG_SELECTED_CATEGORY, selectedCategory);
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(ARG_SELECTED_CATEGORY, selectedCategory);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.settings_fragment, container, false);
        rootView = view;
        setClickListeners(view);
        updateSelectedHighlight();

        if (getActivity() != null && selectedCategory == -1) {
            getActivity().setTitle(getString(R.string.settings));
        }

        return view;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        rootView = null;
    }

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        if (context instanceof OnSettingCategorySelectedListener) {
            clickListener = (OnSettingCategorySelectedListener) context;
        } else {
            throw new RuntimeException(context.toString() + " must implement listener");
        }
    }

    private void setClickListeners(View view) {
        view.findViewById(R.id.general_settings).setOnClickListener(v -> clickListener.onSettingCategoryClicked(GENERAL_SETTINGS));
        view.findViewById(R.id.logging_settings).setOnClickListener(v -> clickListener.onSettingCategoryClicked(LOGGING_SETTINGS));
        view.findViewById(R.id.look_and_feel_settings).setOnClickListener(v -> clickListener.onSettingCategoryClicked(LOOK_AND_FEEL_SETTINGS));
        view.findViewById(R.id.notification_settings).setOnClickListener(v -> clickListener.onSettingCategoryClicked(NOTIFICATION_SETTINGS));
        view.findViewById(R.id.file_access_settings).setOnClickListener(v -> clickListener.onSettingCategoryClicked(FILE_ACCESS_SETTINGS));

        view.findViewById(R.id.importSettings).setOnClickListener(v -> startActivity(getImportIntent()));
        view.findViewById(R.id.exportSettings).setOnClickListener(v -> startActivity(getExportIntent()));
    }

    private void updateSelectedHighlight() {
        if (rootView == null) {
            return;
        }
        setCategoryActivated(R.id.general_settings, selectedCategory == GENERAL_SETTINGS);
        setCategoryActivated(R.id.file_access_settings, selectedCategory == FILE_ACCESS_SETTINGS);
        setCategoryActivated(R.id.look_and_feel_settings, selectedCategory == LOOK_AND_FEEL_SETTINGS);
        setCategoryActivated(R.id.notification_settings, selectedCategory == NOTIFICATION_SETTINGS);
        setCategoryActivated(R.id.logging_settings, selectedCategory == LOGGING_SETTINGS);
    }

    private void setCategoryActivated(int viewId, boolean activated) {
        View v = rootView.findViewById(viewId);
        if (v != null) {
            v.setActivated(activated);
        }
    }

    private Intent getImportIntent() {
        Intent i = new Intent(this.getContext(), MainActivity.class);
        i.setAction(MAIN_ACTIVITY_START_IMPORT);
        return i;
    }

    private Intent getExportIntent() {
        Intent i = new Intent(this.getContext(), MainActivity.class);
        i.setAction(MAIN_ACTIVITY_START_EXPORT);
        return i;
    }
}
