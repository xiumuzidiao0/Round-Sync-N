package ca.pkay.rcloneexplorer.Dialogs;

import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Bundle;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.concurrent.Future;

import ca.pkay.rcloneexplorer.InteractiveRunner;
import ca.pkay.rcloneexplorer.InteractiveRunner.ErrorHandler;
import ca.pkay.rcloneexplorer.InteractiveRunner.Step;
import ca.pkay.rcloneexplorer.InteractiveRunner.StringAction;
import ca.pkay.rcloneexplorer.Items.RemoteItem;
import ca.pkay.rcloneexplorer.R;
import ca.pkay.rcloneexplorer.Rclone;
import ca.pkay.rcloneexplorer.RemoteConfig.OauthHelper;
import ca.pkay.rcloneexplorer.RemoteConfig.OauthHelper.InitOauthStep;
import ca.pkay.rcloneexplorer.RemoteConfig.OauthHelper.OauthFinishStep;
import ca.pkay.rcloneexplorer.util.AppExecutors;
import ca.pkay.rcloneexplorer.util.FLog;
import es.dmoral.toasty.Toasty;

public class RemotePropertiesDialog extends DialogFragment {

    private static final String TAG = "RemotePropertiesDialog";
    private static final String ARG_REMOTE = "remote";
    private static final String ARG_IS_DARK_THEME = "dark_theme";

    private final String SAVED_REMOTE = "ca.pkay.rcexplorer.RemotePropertiesDialog.REMOTE";
    private final String SAVED_STORAGE_BYTES_USED = "ca.pkay.rcexplorer.RemotePropertiesDialog.STORAGE_BYTES_USED";
    private final String SAVED_STORAGE_BYTES_TOTAL = "ca.pkay.rcexplorer.RemotePropertiesDialog.STORAGE_BYTES_TOTAL";
    private final String SAVED_STORAGE_BYTES_FREE = "ca.pkay.rcexplorer.RemotePropertiesDialog.STORAGE_BYTES_FREE";
    private final String SAVED_STORAGE_BYTES_TRASHED = "ca.pkay.rcexplorer.RemotePropertiesDialog.STORAGE_BYTES_TRASHED";

    private RemoteItem remote;
    private long storageUsed;
    private long storageTotal;
    private long storageFree;
    private long storageTrashed;

    private View view;
    private Rclone rclone;
    private TextView remoteStorageStats;
    private Context context;
    private Future<?> aboutFuture;
    private Future<?> reconnectFuture;

    public RemotePropertiesDialog() {}

    public static RemotePropertiesDialog newInstance(RemoteItem remoteItem, boolean isDarkTheme) {
        RemotePropertiesDialog dialog = new RemotePropertiesDialog();
        Bundle args = new Bundle();
        args.putParcelable(ARG_REMOTE, remoteItem);
        args.putBoolean(ARG_IS_DARK_THEME, isDarkTheme);
        dialog.setArguments(args);
        return dialog;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        Bundle arguments;
        if (null != (arguments = getArguments())) {
            remote = arguments.getParcelable(ARG_REMOTE);
        }

        if (savedInstanceState != null) {
            remote = savedInstanceState.getParcelable(SAVED_REMOTE);
            storageUsed = savedInstanceState.getLong(SAVED_STORAGE_BYTES_USED);
            storageTotal = savedInstanceState.getLong(SAVED_STORAGE_BYTES_TOTAL);
            storageFree = savedInstanceState.getLong(SAVED_STORAGE_BYTES_FREE);
            storageTrashed = savedInstanceState.getLong(SAVED_STORAGE_BYTES_TRASHED);
        }

        rclone = new Rclone(context);

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context, R.style.RoundedCornersDialog);
        LayoutInflater inflater = ((FragmentActivity) context).getLayoutInflater();
        view = inflater.inflate(R.layout.dialog_remote_properties, null);

        ((TextView) view.findViewById(R.id.remote_name)).setText(remote.getDisplayName());

        View storageContainer = view.findViewById(R.id.remote_storage_container);
        remoteStorageStats = view.findViewById(R.id.remote_storage_stats);
        if (RemoteItem.LOCAL == remote.getType()) {
            updateStorageUsage();
        }
        storageContainer.setOnClickListener(v -> updateStorageUsage());

        View authorizeContainer = view.findViewById(R.id.remote_authorization_container);
        if (remote.isOAuth()) {
            authorizeContainer.setOnClickListener(v -> reconnectRemoteAsync());
        } else {
            authorizeContainer.setVisibility(View.GONE);
        }

        builder.setView(view).setPositiveButton(R.string.ok, null);
        return builder.create();
    }

    @Override
    public void onAttach(Context context) {
        super.onAttach(context);
        this.context = context;
    }

    @Override
    public void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putParcelable(SAVED_REMOTE, remote);
        outState.putLong(SAVED_STORAGE_BYTES_TOTAL, storageTotal);
        outState.putLong(SAVED_STORAGE_BYTES_USED, storageUsed);
        outState.putLong(SAVED_STORAGE_BYTES_FREE, storageFree);
        outState.putLong(SAVED_STORAGE_BYTES_TRASHED, storageTrashed);
    }

    public RemotePropertiesDialog setRemote(RemoteItem remote) {
        this.remote = remote;
        return this;
    }

    private void updateStorageUsage() {
        remoteStorageStats.setText(R.string.calculating);
        if (aboutFuture != null) {
            aboutFuture.cancel(true);
        }
        RemoteItem targetRemote = remote;
        aboutFuture = AppExecutors.io().submit(() -> {
            Rclone.AboutResult result = rclone.aboutRemote(targetRemote);
            if (Thread.currentThread().isInterrupted()) {
                return;
            }
            AppExecutors.runOnMain(() -> {
                if (!isAdded() || remoteStorageStats == null) {
                    return;
                }
                if (result.hasFailed()) {
                    remoteStorageStats.setText(R.string.remote_properties_about_failed);
                    return;
                }
                storageUsed = result.getUsed();
                storageTotal = result.getTotal();
                storageFree = result.getFree();
                storageTrashed = result.getTrashed();
                showStorageMetrics();
            });
        });
    }

    private void reconnectRemoteAsync() {
        if (reconnectFuture != null && !reconnectFuture.isDone()) {
            return;
        }
        Context activityContext = context;
        Context appContext = activityContext.getApplicationContext();
        RemoteItem targetRemote = remote;
        reconnectFuture = AppExecutors.io().submit(() -> {
            final Process process = rclone.reconnectRemote(targetRemote);
            if (process != null) {
                Step start = new Step("y/n> ", new StringAction("y"));
                Step postOauth = start.addFollowing("y/n> ", "y")
                        .addFollowing(new InitOauthStep(activityContext))
                        .addFollowing(new OauthFinishStep());

                if (RemoteItem.ONEDRIVE == targetRemote.getType()) {
                    postOauth.addFollowing("OneDrive Personal or Business", "onedrive")
                            .addFollowing("Chose drive to use:> ", "0")
                            .addFollowing("y/n> ", "y");
                }

                ErrorHandler errorHandler = e -> {
                    FLog.e(TAG, "onError: The recipe for %s is probably bad", e, targetRemote.getTypeReadable());
                    process.destroy();
                    if (e instanceof ActivityNotFoundException) {
                        AppExecutors.runOnMain(() ->
                                Toasty.error(appContext, appContext.getString(R.string.no_app_found_for_this_link), Toast.LENGTH_LONG).show());
                    }
                };

                InteractiveRunner interactiveRunner = new InteractiveRunner(start, errorHandler, process);
                OauthHelper.registerRunner(interactiveRunner);
                interactiveRunner.runSteps();

                try {
                    process.waitFor();
                } catch (InterruptedException e) {
                    process.destroy();
                    FLog.e(TAG, "reconnectRemoteAsync interrupted", e);
                }
            }
        });
    }

    private void showStorageMetrics() {
        String used = Formatter.formatFileSize(context, storageUsed);
        String total = Formatter.formatFileSize(context, storageTotal);
        String free = Formatter.formatFileSize(context, storageFree);

        if (null != remoteStorageStats && isAdded()) {
            if (storageUsed < 0) {
                remoteStorageStats.setText(R.string.remote_properties_about_failed);
            } else if (storageTotal < 0 || storageFree < 0) {
                remoteStorageStats.setText(getString(R.string.remote_properties_storage_used, used));
            } else {
                remoteStorageStats.setText(getString(R.string.remote_properties_storage_stats, used, total, free));
            }
        }
    }

    @Override
    public void onDismiss(DialogInterface dialog) {
        super.onDismiss(dialog);
        if (aboutFuture != null) {
            aboutFuture.cancel(true);
        }
        if (reconnectFuture != null) {
            reconnectFuture.cancel(true);
        }
    }
}
