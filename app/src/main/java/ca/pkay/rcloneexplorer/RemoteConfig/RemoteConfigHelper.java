package ca.pkay.rcloneexplorer.RemoteConfig;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;
import android.widget.Toast;
import androidx.preference.PreferenceManager;
import ca.pkay.rcloneexplorer.Items.RemoteItem;
import ca.pkay.rcloneexplorer.Log2File;
import ca.pkay.rcloneexplorer.R;
import ca.pkay.rcloneexplorer.Rclone;
import ca.pkay.rcloneexplorer.util.SyncLog;
import es.dmoral.toasty.Toasty;
import io.github.x0b.safdav.SafAccessProvider;
import io.github.x0b.safdav.file.SafConstants;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class RemoteConfigHelper {

    public static class SaveResult {
        public final boolean success;
        public final String errorOutput;

        public SaveResult(boolean success, String errorOutput) {
            this.success = success;
            this.errorOutput = errorOutput;
        }
    }

    public static String getRemotePath(String path, RemoteItem selectedRemote) {
        String remotePath;
        if (selectedRemote.isRemoteType(RemoteItem.LOCAL)) {
            if (path.equals("//" + selectedRemote.getName())) {
                remotePath = Environment.getExternalStorageDirectory().getAbsolutePath() + "/";
            } else {
                remotePath = Environment.getExternalStorageDirectory().getAbsolutePath() + "/" + path;
            }
        } else {
            if (path.equals("//" + selectedRemote.getName())) {
                remotePath = selectedRemote.getName() + ":";
            } else {
                remotePath = selectedRemote.getName() + ":" + path;
            }
        }
        return remotePath;
    }

    public static void updateAndWait(Context context, ArrayList<String> options) {
        Rclone rclone = new Rclone(context);
        Process process = rclone.configUpdate(options);
        rcloneRun(process, context, rclone, true);
    }

    public static void setupAndWait(Context context, ArrayList<String> options) {
        Rclone rclone = new Rclone(context);
        Process process = rclone.configCreate(options);
        rcloneRun(process, context, rclone, false);
    }

    public static SaveResult createRemoteSync(Context context, List<String> options, boolean obscure) {
        Rclone rclone = new Rclone(context);
        Process process = rclone.configCreateNonInteractive(options, obscure);
        return waitForConfigProcess(process, context);
    }

    public static SaveResult updateRemoteSync(Context context, List<String> options, boolean obscure) {
        Rclone rclone = new Rclone(context);
        Process process = rclone.configUpdate(options, obscure);
        return waitForConfigProcess(process, context);
    }

    private static SaveResult waitForConfigProcess(Process process, Context context) {
        if (process == null) {
            return new SaveResult(false, "Could not start rclone");
        }
        StringBuilder stderrBuilder = new StringBuilder();
        Thread stderrReader = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getErrorStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    stderrBuilder.append(line).append('\n');
                }
            } catch (IOException ignored) {
            }
        });
        stderrReader.start();

        int exitCode;
        while (true) {
            try {
                exitCode = process.waitFor();
                break;
            } catch (InterruptedException e) {
                try {
                    exitCode = process.exitValue();
                    break;
                } catch (IllegalStateException ignored) {
                }
            }
        }
        try {
            stderrReader.join(1000);
        } catch (InterruptedException ignored) {
        }

        String stderr = stderrBuilder.toString().trim();
        if (exitCode != 0) {
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
            if (prefs.getBoolean(context.getString(R.string.pref_key_logs), false) && !stderr.isEmpty()) {
                new Log2File(context).log(stderr);
                SyncLog.error(context, "Rclone config", stderr);
            }
            return new SaveResult(false, stderr);
        }
        return new SaveResult(true, "");
    }

    private static void rcloneRun(Process process, Context context, Rclone rclone, boolean isUpdate) {
        int errRes = isUpdate ? R.string.error_updating_remote : R.string.error_creating_remote;
        int okRes = isUpdate ? R.string.remote_update_success : R.string.remote_creation_success;
        if (null == process) {
            Toasty.error(context, context.getString(errRes), Toast.LENGTH_SHORT, true).show();
            return;
        }
        int exitCode;
        while (true) {
            try {
                exitCode = process.waitFor();
                break;
            } catch (InterruptedException e) {
                try {
                    exitCode = process.exitValue();
                    break;
                } catch (IllegalStateException ignored) {}
            }
        }
        if (0 != exitCode) {
            rclone.logErrorOutput(process);
            Toasty.error(context, context.getString(errRes), Toast.LENGTH_SHORT, true).show();
        } else {
            Toasty.success(context, context.getString(okRes), Toast.LENGTH_SHORT, true).show();
        }
    }

    public static void enableSaf(Context context) {
        String user = SafAccessProvider.getUser(context);
        String pass = SafAccessProvider.getPassword(context);
        ArrayList<String> options = new ArrayList<>();
        options.add(SafConstants.SAF_REMOTE_NAME);
        options.add("webdav");
        options.add("url");
        options.add(SafConstants.SAF_REMOTE_URL);
        options.add("user");
        options.add(user);
        options.add("pass");
        options.add(pass);
        setupAndWait(context, options);
    }
}
