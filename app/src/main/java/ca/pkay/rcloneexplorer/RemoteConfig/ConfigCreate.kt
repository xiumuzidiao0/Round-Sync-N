package ca.pkay.rcloneexplorer.RemoteConfig

import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.Toast
import ca.pkay.rcloneexplorer.Activities.MainActivity
import ca.pkay.rcloneexplorer.R
import ca.pkay.rcloneexplorer.Rclone
import ca.pkay.rcloneexplorer.util.AppExecutors
import es.dmoral.toasty.Toasty
import java.util.ArrayList
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean

class ConfigCreate internal constructor(
    options: ArrayList<String>?,
    formView: View,
    authView: View,
    context: Context,
    rclone: Rclone
) {
    private val options: ArrayList<String> = ArrayList(options ?: emptyList())
    private val mContext: Context = context
    private val mRclone: Rclone = rclone
    private val mFormView: View = formView
    private val mAuthView: View = authView
    private val cancelled = AtomicBoolean(false)
    private var future: Future<*>? = null

    fun start(): ConfigCreate {
        mAuthView.visibility = View.VISIBLE
        mFormView.visibility = View.GONE
        future = AppExecutors.io().submit {
            val success = OauthHelper.createOptionsWithOauth(options, mRclone, mContext)
            if (cancelled.get() || Thread.currentThread().isInterrupted) {
                return@submit
            }
            AppExecutors.runOnMain {
                if (cancelled.get()) {
                    return@runOnMain
                }
                if (!success) {
                    Toasty.error(
                        mContext,
                        mContext.getString(R.string.error_creating_remote),
                        Toast.LENGTH_SHORT,
                        true
                    ).show()
                } else {
                    Toasty.success(
                        mContext,
                        mContext.getString(R.string.remote_creation_success),
                        Toast.LENGTH_SHORT,
                        true
                    ).show()
                }
                val intent = Intent(mContext, MainActivity::class.java)
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                mContext.startActivity(intent)
            }
        }
        return this
    }

    fun cancel() {
        cancelled.set(true)
        future?.cancel(true)
        future = null
    }
}