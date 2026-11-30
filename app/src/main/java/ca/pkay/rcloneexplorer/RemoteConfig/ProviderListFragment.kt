package ca.pkay.rcloneexplorer.RemoteConfig

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import ca.pkay.rcloneexplorer.R
import ca.pkay.rcloneexplorer.Rclone
import ca.pkay.rcloneexplorer.RecyclerViewAdapters.RemoteConfigListItemAdapter
import ca.pkay.rcloneexplorer.RemoteConfig.ProviderListFragment.SelectionChangedListener
import ca.pkay.rcloneexplorer.rclone.Provider
import ca.pkay.rcloneexplorer.util.AdaptiveLayoutUtils
import com.google.android.material.floatingactionbutton.FloatingActionButton


class ProviderListFragment(private val mPreselection: String?) : Fragment() {
    interface ProviderSelectedListener {
        fun onProviderSelected(provider: Provider)
    }

    fun interface SelectionChangedListener {
        fun onProviderChanged(provider: Provider)
    }

    private var mRclone: Rclone? = null

    private var mProviders: List<Provider> = listOf()
    private var mProviderFilter = ""
    private var mSelectedProvider: Provider? = null
    private var mProviderSelectedListener: ProviderSelectedListener? = null

    private var mSelectionChangeListener = SelectionChangedListener {
        mSelectedProvider = it
        mFab?.visibility = View.VISIBLE
    }

    private var mRootView: View? = null
    private var mFab: FloatingActionButton? = null


    companion object {
        const val VIRTUAL_FTPS_PROVIDER = "ftps"

        private val FEATURED_PROVIDER_ORDER = mapOf(
            "webdav" to 0,
            "smb" to 1,
            "openlist" to 2,
            "ftp" to 3,
            "ftps" to 4,
            "sftp" to 5
        )

        @JvmStatic
        fun prepareProviders(providers: List<Provider>): List<Provider> {
            val result = ArrayList<Provider>(providers.size + 1)
            result.addAll(providers)
            val hasFtp = providers.any { it.name.equals("ftp", ignoreCase = true) }
            val hasFtps = providers.any { it.name.equals(VIRTUAL_FTPS_PROVIDER, ignoreCase = true) }
            if (hasFtp && !hasFtps) {
                val ftps = Provider(VIRTUAL_FTPS_PROVIDER).apply {
                    description = "FTPS (FTP over Explicit / Implicit TLS)"
                    prefix = "ftp"
                }
                result.add(ftps)
            }
            return sortProviders(result)
        }

        @JvmStatic
        fun sortProviders(providers: List<Provider>): List<Provider> {
            return providers.sortedWith(
                compareBy<Provider> { FEATURED_PROVIDER_ORDER[it.name.lowercase()] ?: Int.MAX_VALUE }
                    .thenBy { it.name.lowercase() }
            )
        }

        @JvmStatic
        fun newProviderListConfig(): ProviderListFragment {
            return ProviderListFragment(null)
        }

        @JvmStatic
        fun newProviderListConfig(preselection: String?): ProviderListFragment {
            return ProviderListFragment(preselection)
        }
    }


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mRclone = Rclone(this.context)
        mProviders = prepareProviders(mRclone?.providers ?: listOf())
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.fragment_config_list, container, false)
        mRootView = view
        mFab = view.findViewById(R.id.next)
        setClickListeners(view)
        return view
    }

    override fun onAttach(context: Context) {
        super.onAttach(context)
        mProviderSelectedListener = if (context is ProviderSelectedListener) {
            context
        } else {
            throw RuntimeException("$context must implement ProviderSelectedListener")
        }
    }

    override fun onDetach() {
        super.onDetach()
        mProviderSelectedListener = null
    }

    private fun setClickListeners(view: View) {
        mFab?.setOnClickListener {
            if(mSelectedProvider != null) {
                mProviderSelectedListener?.onProviderSelected(mSelectedProvider!!)
            }
        }

        val recyclerView: RecyclerView = view.findViewById(R.id.config_content)
        recyclerView.adapter = updateList()
        AdaptiveLayoutUtils.setupAdaptiveGridLayout(recyclerView, 280, 3)
    }

    fun updateList(): RemoteConfigListItemAdapter {
        var filteredProvider = mProviders
        if (mProviderFilter.isNotBlank()) {
            val ctx = requireContext()
            filteredProvider = filteredProvider.filter {
                RemoteConfigOptionLocalizer.matchesProviderSearchFilter(ctx, mProviderFilter, it)
            }
        }

        return RemoteConfigListItemAdapter(
            ArrayList(sortProviders(filteredProvider)),
            requireContext(),
            mSelectionChangeListener,
            mPreselection
        )

    }

    fun setSearchterm (term: String) {
        mProviderFilter = term

        if(mRootView != null) {
            val recyclerView: RecyclerView = (mRootView as View).findViewById(R.id.config_content)
            recyclerView.adapter = updateList()
            AdaptiveLayoutUtils.setupAdaptiveGridLayout(recyclerView, 280, 3)
        }
    }
}