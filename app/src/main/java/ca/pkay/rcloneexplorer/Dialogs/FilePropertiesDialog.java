package ca.pkay.rcloneexplorer.Dialogs;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.concurrent.Future;

import ca.pkay.rcloneexplorer.Items.FileItem;
import ca.pkay.rcloneexplorer.Items.RemoteItem;
import ca.pkay.rcloneexplorer.R;
import ca.pkay.rcloneexplorer.Rclone;
import ca.pkay.rcloneexplorer.util.AppExecutors;
import es.dmoral.toasty.Toasty;

public class FilePropertiesDialog extends DialogFragment {

    private final String SAVED_FILEITEM = "ca.pkay.rcexplorer.FilePropertiesDialog.FILE_ITEM";
    private final String SAVED_REMOTE = "ca.pkay.rcexplorer.FilePropertiesDialog.REMOTE";
    private final String SAVED_MD5 = "ca.pkay.rcexplorer.FilePropertiesDialog.MD5";
    private final String SAVED_SHA1 = "ca.pkay.rcexplorer.FilePropertiesDialog.SHA1";
    private final String SAVED_SHOW_HASH = "ca.pkay.rcexplorer.FilePropertiesDialog.SHOW_HASH";
    private FileItem fileItem;
    private RemoteItem remote;
    private View view;
    private Rclone rclone;
    private Future<?>[] hashFutures;
    private String md5String;
    private String sha1String;
    private Boolean showHash;
    private Context context;

    public FilePropertiesDialog() {
        showHash = true;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        if (savedInstanceState != null) {
            fileItem = savedInstanceState.getParcelable(SAVED_FILEITEM);
            remote = savedInstanceState.getParcelable(SAVED_REMOTE);
            md5String = savedInstanceState.getString(SAVED_MD5);
            sha1String = savedInstanceState.getString(SAVED_SHA1);
            showHash = savedInstanceState.getBoolean(SAVED_SHOW_HASH);
        }

        rclone = new Rclone(context);
        hashFutures = new Future<?>[2];
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context, R.style.RoundedCornersDialog);
        LayoutInflater inflater = ((FragmentActivity)context).getLayoutInflater();
        view = inflater.inflate(R.layout.dialog_file_properties, null);

        ((TextView)view.findViewById(R.id.filename)).setText(fileItem.getName());

        RemoteItem itemRemote = fileItem.getRemote();
        if (!itemRemote.isDirectoryModifiedTimeSupported() && fileItem.isDir()) {
            view.findViewById(R.id.file_modtime_label).setVisibility(View.GONE);
            view.findViewById(R.id.file_modtime).setVisibility(View.GONE);
        } else {
            view.findViewById(R.id.file_modtime_label).setVisibility(View.VISIBLE);
            view.findViewById(R.id.file_modtime).setVisibility(View.VISIBLE);
            ((TextView)view.findViewById(R.id.file_modtime)).setText(fileItem.getFormattedModTime());
        }

        if (fileItem.isDir()) {
            view.findViewById(R.id.file_size).setVisibility(View.GONE);
            view.findViewById(R.id.file_size_label).setVisibility(View.GONE);
        } else {
            view.findViewById(R.id.file_size).setVisibility(View.VISIBLE);
            view.findViewById(R.id.file_size_label).setVisibility(View.VISIBLE);
            ((TextView)view.findViewById(R.id.file_size)).setText(fileItem.getHumanReadableSize());
        }

        View md5Container = view.findViewById(R.id.file_md5_container);
        View sha1Container = view.findViewById(R.id.file_sha1_container);
        View hashSeparator = view.findViewById(R.id.hash_separator);
        if (showHash && !fileItem.isDir()) {
            md5Container.setVisibility(View.VISIBLE);
            sha1Container.setVisibility(View.VISIBLE);
            hashSeparator.setVisibility(View.VISIBLE);

            md5Container.setOnClickListener(v -> calculateMD5());
            sha1Container.setOnClickListener(v -> calculateSHA1());

            if (md5String != null) {
                ((TextView)view.findViewById(R.id.file_md5)).setText(md5String);
            }
            if (sha1String != null) {
                ((TextView)view.findViewById(R.id.file_sha1)).setText(sha1String);
            }
        } else {
            md5Container.setVisibility(View.GONE);
            sha1Container.setVisibility(View.GONE);
            hashSeparator.setVisibility(View.GONE);
        }

        builder.setView(view)
                .setPositiveButton(R.string.ok, null);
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
        outState.putParcelable(SAVED_FILEITEM, fileItem);
        outState.putParcelable(SAVED_REMOTE, remote);
        outState.putBoolean(SAVED_SHOW_HASH, showHash);
        if (md5String != null) {
            outState.putString(SAVED_MD5, md5String);
        }
        if (sha1String != null) {
            outState.putString(SAVED_SHA1, sha1String);
        }

        cancelHashCalculations();
    }

    public FilePropertiesDialog setFile(FileItem fileItem) {
        this.fileItem = fileItem;
        return this;
    }

    public FilePropertiesDialog setRemote(RemoteItem remote) {
        this.remote = remote;
        return this;
    }

    public FilePropertiesDialog withHashCalculations(Boolean showHash) {
        this.showHash = showHash;
        return this;
    }

    private void calculateMD5() {
        // md5 already calculated
        if (md5String != null && !md5String.isEmpty()) {
            ClipboardManager clipboardManager = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData clipData = ClipData.newPlainText("Copied hash", md5String);
            ((TextView)view.findViewById(R.id.file_md5)).setTextIsSelectable(true);
            if (clipboardManager == null) {
                return;
            }
            clipboardManager.setPrimaryClip(clipData);
            Toasty.info(context, getString(R.string.hash_copied_confirmation), Toast.LENGTH_SHORT, true).show();
        } else { // calculate md5
            if (hashFutures[0] != null) {
                hashFutures[0].cancel(true);
            }
            ((TextView) view.findViewById(R.id.file_md5)).setText(R.string.calculating);
            hashFutures[0] = AppExecutors.io().submit(() -> {
                String md5 = rclone.calculateMD5(remote, fileItem);
                if (Thread.currentThread().isInterrupted()) {
                    return;
                }
                AppExecutors.runOnMain(() -> {
                    if (!isAdded() || view == null) {
                        return;
                    }
                    ((TextView) view.findViewById(R.id.file_md5)).setText(md5);
                    if (!md5.equals(getString(R.string.hash_error)) && !md5.equals(getString(R.string.hash_unsupported))) {
                        md5String = md5;
                    } else {
                        md5String = null;
                    }
                });
            });
        }
    }

    private void calculateSHA1() {
        // sha1 already calculated
        if (sha1String != null && !sha1String.isEmpty()) {
            ClipboardManager clipboardManager = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData clipData = ClipData.newPlainText("Copied hash", sha1String);
            ((TextView)view.findViewById(R.id.file_sha1)).setTextIsSelectable(true);
            if (clipboardManager == null) {
                return;
            }
            clipboardManager.setPrimaryClip(clipData);
            Toasty.info(context, getString(R.string.hash_copied_confirmation), Toast.LENGTH_SHORT, true).show();
        } else { // calculate sha1
            if (hashFutures[1] != null) {
                hashFutures[1].cancel(true);
            }
            ((TextView) view.findViewById(R.id.file_sha1)).setText(R.string.calculating);
            hashFutures[1] = AppExecutors.io().submit(() -> {
                String sha1 = rclone.calculateSHA1(remote, fileItem);
                if (Thread.currentThread().isInterrupted()) {
                    return;
                }
                AppExecutors.runOnMain(() -> {
                    if (!isAdded() || view == null) {
                        return;
                    }
                    ((TextView) view.findViewById(R.id.file_sha1)).setText(sha1);
                    if (!sha1.equals(getString(R.string.hash_error)) && !sha1.equals(getString(R.string.hash_unsupported))) {
                        sha1String = sha1;
                    } else {
                        sha1String = null;
                    }
                });
            });
        }
    }

    @Override
    public void onDismiss(DialogInterface dialog) {
        super.onDismiss(dialog);
        cancelHashCalculations();
    }

    private void cancelHashCalculations() {
        if (hashFutures == null) {
            return;
        }
        for (Future<?> future : hashFutures) {
            if (future != null) {
                future.cancel(true);
            }
        }
    }
}
