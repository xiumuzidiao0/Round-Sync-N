package ca.pkay.rcloneexplorer.util;

import android.app.Activity;
import android.content.Context;
import android.content.res.AssetManager;
import android.util.AttributeSet;
import android.webkit.WebView;
import android.widget.Toast;

import org.markdownj.MarkdownProcessor;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

import es.dmoral.toasty.Toasty;

public class MarkdownView extends WebView {

    private static final String TAG = "MarkdownView";

    public MarkdownView(Context context) {
        super(context);
    }

    public MarkdownView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public static void closeOnMissingWebView(Activity host, Exception exception) {
        if (exception.getMessage() != null && exception.getMessage().contains("Failed to load WebView provider: No WebView installed")) {
            FLog.e(TAG, "onCreate: Failed to load WebView (Appcenter PUB #49494606u)", exception);
            Toasty.error(host.getApplicationContext(), "Install WebView and try again", Toast.LENGTH_LONG, true).show();
            host.finish();
        } else {
            throw new RuntimeException(exception);
        }
    }

    public void loadAsset(String path) {
        final AssetManager assetManager = getContext().getAssets();
        AppExecutors.io().execute(() -> {
            String html = null;
            try (BufferedReader br = new BufferedReader(new InputStreamReader(assetManager.open(path)))) {
                StringBuilder markdown = new StringBuilder(4096);
                String line;
                while ((line = br.readLine()) != null) {
                    markdown.append(line).append('\n');
                }
                html = new MarkdownProcessor().markdown(markdown.toString());
            } catch (IOException e) {
                FLog.e(TAG, "Could not load asset ", e);
            }
            final String finalHtml = html;
            AppExecutors.runOnMain(() -> {
                if (!isAttachedToWindow()) {
                    return;
                }
                if (null == finalHtml) {
                    loadUrl("about:blank");
                } else {
                    loadDataWithBaseURL("local://", finalHtml, "text/html", "UTF-8", null);
                }
            });
        });
    }
}
