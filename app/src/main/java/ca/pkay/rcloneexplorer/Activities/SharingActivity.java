package ca.pkay.rcloneexplorer.Activities;

import static ca.pkay.rcloneexplorer.util.ActivityHelper.tryStartService;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

import ca.pkay.rcloneexplorer.Dialogs.Dialogs;
import ca.pkay.rcloneexplorer.Dialogs.LoadingDialog;
import ca.pkay.rcloneexplorer.Fragments.ShareFragment;
import ca.pkay.rcloneexplorer.Fragments.ShareRemotesFragment;
import ca.pkay.rcloneexplorer.Items.RemoteItem;
import ca.pkay.rcloneexplorer.R;
import ca.pkay.rcloneexplorer.Rclone;
import ca.pkay.rcloneexplorer.util.ActivityHelper;
import ca.pkay.rcloneexplorer.util.AppExecutors;
import ca.pkay.rcloneexplorer.util.FLog;
import ca.pkay.rcloneexplorer.workmanager.EphemeralTaskManager;
import es.dmoral.toasty.Toasty;

public class SharingActivity extends AppCompatActivity implements ShareRemotesFragment.OnRemoteClickListener,
        ShareFragment.OnShareDestinationSelected {

    private static final String TAG = "SharingActivity";
    private Fragment fragment;
    private List<String> uploadList;
    private final CountDownLatch copyLatch = new CountDownLatch(1);
    private Future<?> copyFuture;
    private Future<?> uploadWaitFuture;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ActivityHelper.applyTheme(this);
        setContentView(R.layout.activity_sharing);
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        Rclone rclone = new Rclone(this);
        uploadList = Collections.synchronizedList(new ArrayList<>());

        Intent intent = getIntent();
        String action = intent.getAction();
        String type = intent.getType();

        if (Intent.ACTION_SEND.equals(action) && type != null) {
            copyFile(intent);
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(action) && type != null) {
            copyFiles(intent);
        } else {
            finish();
            return;
        }

        if (rclone.isConfigEncrypted() || !rclone.isConfigFileCreated() || rclone.getRemotes().isEmpty()) {
            AlertDialog.Builder builder = new AlertDialog.Builder(this);
            builder
                    .setTitle(R.string.app_not_configured)
                    .setMessage(R.string.open_app_to_configure)
                    .setPositiveButton(R.string.ok, (dialog, which) -> finish())
                    .show();
        } else {
            startRemotesFragment();
        }
    }

    @Override
    public void onBackPressed() {
        if (fragment != null && fragment instanceof ShareFragment) {
            if (((ShareFragment)fragment).onBackButtonPressed()) {
                return;
            }
        }
        super.onBackPressed();
    }

    private void startRemotesFragment() {
        fragment = ShareRemotesFragment.newInstance();
        FragmentManager fragmentManager = getSupportFragmentManager();

        for (int i = 0; i < fragmentManager.getBackStackEntryCount(); i++) {
            fragmentManager.popBackStack();
        }

        fragmentManager.beginTransaction().replace(R.id.flFragment, fragment).commit();
    }

    @Override
    public void onRemoteClick(RemoteItem remote) {
        startRemote(remote);
    }

    private void startRemote(RemoteItem remoteItem) {
        fragment = ShareFragment.newInstance(remoteItem);
        FragmentTransaction transaction = getSupportFragmentManager().beginTransaction();
        transaction.replace(R.id.flFragment, fragment);
        transaction.addToBackStack(null);
        transaction.commit();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (copyFuture != null) {
            copyFuture.cancel(true);
        }
        if (uploadWaitFuture != null) {
            uploadWaitFuture.cancel(true);
        }
    }

    @Override
    public void onShareDestinationSelected(RemoteItem remote, String path) {
        startUploadAfterCopy(remote, path);
    }

    private void copyFile(Intent intent) {
        Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        if (uri == null) {
            copyLatch.countDown();
            finish();
            return;
        }
        startCopyUris(Collections.singletonList(uri));
    }

    private void copyFiles(Intent intent) {
        ArrayList<Uri> uris = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
        if (uris == null) {
            copyLatch.countDown();
            finish();
            return;
        }
        startCopyUris(uris);
    }

    private void startUploadAfterCopy(RemoteItem remote, String path) {
        AtomicBoolean cancelled = new AtomicBoolean(false);
        LoadingDialog loadingDialog = new LoadingDialog()
                .setTitle(R.string.loading)
                .setNegativeButton(R.string.cancel)
                .setOnNegativeListener(() -> {
                    cancelled.set(true);
                    if (uploadWaitFuture != null) {
                        uploadWaitFuture.cancel(true);
                    }
                });
        if (!getSupportFragmentManager().isStateSaved()) {
            loadingDialog.show(getSupportFragmentManager(), "loading dialog");
        }

        Context appContext = getApplicationContext();
        uploadWaitFuture = AppExecutors.io().submit(() -> {
            try {
                copyLatch.await();
            } catch (InterruptedException e) {
                FLog.e(TAG, "startUploadAfterCopy: interrupted waiting for data", e);
                return;
            }
            if (cancelled.get() || Thread.currentThread().isInterrupted()) {
                return;
            }
            AppExecutors.runOnMain(() -> {
                Dialogs.dismissSilently(loadingDialog);
                if (cancelled.get() || isFinishing() || isDestroyed()) {
                    return;
                }
                List<String> filesToUpload;
                synchronized (uploadList) {
                    filesToUpload = new ArrayList<>(uploadList);
                }
                for (String uploadFile : filesToUpload) {
                    EphemeralTaskManager.Companion.queueUpload(appContext, remote, uploadFile, path);
                }
                finish();
            });
        });
    }

    private void startCopyUris(List<Uri> uris) {
        copyFuture = AppExecutors.io().submit(() -> {
            boolean success = true;
            try {
                for (Uri uri : uris) {
                    if (Thread.currentThread().isInterrupted()) {
                        success = false;
                        break;
                    }
                    String fileName;
                    if (null == uri || null == uri.getScheme() || null == uri.getPath()) {
                        FLog.w(TAG, "Can't copy invalid uri %s", uri);
                        success = false;
                        continue;
                    }

                    try {
                        fileName = resolveUriDisplayName(uri);
                    } catch (SecurityException e) {
                        success = false;
                        continue;
                    }
                    File cacheDir = getExternalCacheDir();
                    File outFile = new File(cacheDir, fileName);
                    try (InputStream in = getContentResolver().openInputStream(uri);
                         FileOutputStream out = new FileOutputStream(outFile)) {
                        if (null == in) {
                            success = false;
                            continue;
                        }
                        uploadList.add(outFile.getAbsolutePath());
                        byte[] buf = new byte[4096];
                        int len;
                        while ((len = in.read(buf)) > 0) {
                            out.write(buf, 0, len);
                        }
                        out.flush();
                    } catch (IOException e) {
                        FLog.e(TAG, "Copy error: ", e);
                        success = false;
                    }
                }
            } finally {
                copyLatch.countDown();
            }

            boolean finalSuccess = success;
            AppExecutors.runOnMain(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (!finalSuccess) {
                    Toasty.error(this, getString(R.string.error_retrieving_files), Toast.LENGTH_LONG, true).show();
                    finish();
                }
            });
        });
    }

    @NonNull
    private String resolveUriDisplayName(@NonNull Uri uri) {
        String[] projection = {OpenableColumns.DISPLAY_NAME};
        try (Cursor cursor = getContentResolver().query(uri, projection, null, null, null)) {
            if (null != cursor && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) {
                    String name = cursor.getString(index);
                    if (null != name) {
                        return name;
                    }
                }
            }
        }
        List<String> segments = uri.getPathSegments();
        if (segments.size() >= 1) {
            return segments.get(segments.size() - 1);
        }
        return "unnamed";
    }
}
