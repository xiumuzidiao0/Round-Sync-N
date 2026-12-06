package ca.pkay.rcloneexplorer.DualPane

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import ca.pkay.rcloneexplorer.Preview.FilePreviewClassifier
import ca.pkay.rcloneexplorer.Preview.FilePreviewType
import ca.pkay.rcloneexplorer.R
import com.bumptech.glide.Glide
import com.google.android.material.color.MaterialColors

class DualPaneAdapter(
    private val listener: Listener
) : RecyclerView.Adapter<DualPaneAdapter.EntryViewHolder>() {

    interface Listener {
        fun onPaneInteracted()
        fun onParentUpClicked()
        fun onEntryClicked(entry: PaneEntry.Item, position: Int)
        fun onEntryLongClicked(entry: PaneEntry.Item)
        fun onEntrySelectionToggled(entry: PaneEntry.Item)
    }

    companion object {
        private const val PAYLOAD_SELECTION = "payload_selection"
    }

    private val entries = ArrayList<PaneEntry>()
    private val selectionState = PaneSelectionState()

    fun submitEntries(newEntries: List<PaneEntry>) {
        val oldEntries = ArrayList(entries)
        val diff = DiffUtil.calculateDiff(EntryDiffCallback(oldEntries, newEntries))
        entries.clear()
        entries.addAll(newEntries)
        selectionState.retainValidKeys(entries)
        diff.dispatchUpdatesTo(this)
    }

    fun getVisibleItems(): List<PaneEntry.Item> = entries.filterIsInstance<PaneEntry.Item>()

    private class EntryDiffCallback(
        private val oldList: List<PaneEntry>,
        private val newList: List<PaneEntry>
    ) : DiffUtil.Callback() {
        override fun getOldListSize(): Int = oldList.size
        override fun getNewListSize(): Int = newList.size

        override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
            val oldItem = oldList[oldItemPosition]
            val newItem = newList[newItemPosition]
            if (oldItem is PaneEntry.ParentUp && newItem is PaneEntry.ParentUp) return true
            if (oldItem is PaneEntry.Item && newItem is PaneEntry.Item) {
                return oldItem.uniqueKey == newItem.uniqueKey
            }
            return false
        }

        override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
            val oldItem = oldList[oldItemPosition]
            val newItem = newList[newItemPosition]
            if (oldItem is PaneEntry.ParentUp && newItem is PaneEntry.ParentUp) return true
            if (oldItem is PaneEntry.Item && newItem is PaneEntry.Item) {
                return oldItem.name == newItem.name &&
                    oldItem.size == newItem.size &&
                    oldItem.modTimeMillis == newItem.modTimeMillis &&
                    oldItem.isDir == newItem.isDir &&
                    oldItem.mimeType == newItem.mimeType
            }
            return false
        }
    }

    fun isSwipeablePosition(position: Int): Boolean {
        return entries.getOrNull(position) is PaneEntry.Item
    }

    fun isInSelectMode(): Boolean = selectionState.isInSelectMode()

    fun hasRangeAnchor(): Boolean = selectionState.hasRangeAnchor()

    fun isRangeAnchorSelecting(): Boolean = selectionState.isRangeAnchorSelecting()

    fun getSelectedEntries(): List<PaneEntry.Item> = selectionState.getSelectedEntries(entries)

    fun getSelectedCount(): Int = selectionState.getSelectedCount()

    fun handleItemSwiped(position: Int): SwipeSelectionAction {
        val prevAnchorIdx = findAnchorPosition()
        val (action, affectedRange) = selectionState.onSwipeItem(entries, position)
        if (action == SwipeSelectionAction.NONE) return action

        if (affectedRange != null) {
            val count = affectedRange.last - affectedRange.first + 1
            if (count > 0) {
                notifyItemRangeChanged(affectedRange.first, count, PAYLOAD_SELECTION)
            }
        }
        if (prevAnchorIdx >= 0 && (affectedRange == null || prevAnchorIdx !in affectedRange)) {
            notifyItemChanged(prevAnchorIdx, PAYLOAD_SELECTION)
        }
        return action
    }

    fun toggleSelection(entry: PaneEntry.Item, setAsAnchorIfSelecting: Boolean = false) {
        val prevAnchorIdx = findAnchorPosition()
        selectionState.toggleSingle(entry, setAsAnchorIfSelecting)
        val idx = entries.indexOfFirst { it is PaneEntry.Item && it.uniqueKey == entry.uniqueKey }
        if (idx >= 0) {
            notifyItemChanged(idx, PAYLOAD_SELECTION)
        } else {
            notifyDataSetChanged()
        }
        if (prevAnchorIdx >= 0 && prevAnchorIdx != idx) {
            notifyItemChanged(prevAnchorIdx, PAYLOAD_SELECTION)
        }
    }

    fun selectAll() {
        selectionState.selectAll(entries)
        notifyItemRangeChanged(0, entries.size, PAYLOAD_SELECTION)
    }

    fun invertSelection() {
        selectionState.invertSelection(entries)
        notifyItemRangeChanged(0, entries.size, PAYLOAD_SELECTION)
    }

    fun clearSelection() {
        if (selectionState.clear()) {
            notifyItemRangeChanged(0, entries.size, PAYLOAD_SELECTION)
        }
    }

    private fun findAnchorPosition(): Int {
        if (!selectionState.hasRangeAnchor()) return -1
        return entries.indexOfFirst { it is PaneEntry.Item && selectionState.isRangeAnchor(it.uniqueKey) }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): EntryViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_dual_pane_entry, parent, false)
        return EntryViewHolder(view)
    }

    override fun getItemCount(): Int = entries.size

    override fun onBindViewHolder(holder: EntryViewHolder, position: Int) {
        val entry = entries[position]
        when (entry) {
            is PaneEntry.ParentUp -> bindParentUp(holder)
            is PaneEntry.Item -> bindItem(holder, entry, position)
        }
    }

    override fun onBindViewHolder(
        holder: EntryViewHolder,
        position: Int,
        payloads: MutableList<Any>
    ) {
        if (payloads.contains(PAYLOAD_SELECTION)) {
            val entry = entries.getOrNull(position)
            if (entry is PaneEntry.Item) {
                bindSelectionVisuals(holder, entry)
                return
            }
        }
        super.onBindViewHolder(holder, position, payloads)
    }

    override fun onViewRecycled(holder: EntryViewHolder) {
        super.onViewRecycled(holder)
        safeClearGlide(holder.icon)
        holder.icon.scaleType = ImageView.ScaleType.FIT_CENTER
        holder.itemView.animate().cancel()
        holder.itemView.translationX = 0f
    }

    private fun isValidForGlide(context: Context): Boolean {
        var ctx: Context? = context
        while (ctx is ContextWrapper) {
            if (ctx is Activity) {
                return !ctx.isFinishing && !ctx.isDestroyed
            }
            ctx = ctx.baseContext
        }
        return true
    }

    private fun safeClearGlide(imageView: ImageView) {
        val ctx = imageView.context
        if (!isValidForGlide(ctx)) return
        try {
            Glide.with(ctx).clear(imageView)
        } catch (_: IllegalArgumentException) {
        }
    }

    private fun bindParentUp(holder: EntryViewHolder) {
        safeClearGlide(holder.icon)
        holder.icon.scaleType = ImageView.ScaleType.FIT_CENTER
        holder.name.text = ".."
        holder.metaRow.visibility = View.GONE
        holder.icon.setImageResource(R.drawable.ic_folder)
        val folderTint = MaterialColors.getColor(
            holder.icon,
            com.google.android.material.R.attr.colorOnSurfaceVariant,
            Color.GRAY
        )
        holder.icon.setColorFilter(folderTint)
        holder.checkBadge.visibility = View.GONE
        holder.root.setBackgroundColor(Color.TRANSPARENT)

        holder.root.setOnClickListener {
            listener.onPaneInteracted()
            listener.onParentUpClicked()
        }
        holder.root.setOnLongClickListener(null)
    }

    private fun bindItem(holder: EntryViewHolder, item: PaneEntry.Item, position: Int) {
        holder.name.text = item.name
        holder.metaRow.visibility = View.VISIBLE

        val timeStr = DualPanePathResolver.formatCompactTime(item.modTimeMillis)
        holder.date.text = timeStr
        val ctx = holder.icon.context
        if (item.isDir) {
            safeClearGlide(holder.icon)
            holder.icon.scaleType = ImageView.ScaleType.FIT_CENTER
            holder.size.visibility = View.GONE
            holder.icon.setImageResource(R.drawable.ic_folder)
            val tint = MaterialColors.getColor(
                holder.icon,
                com.google.android.material.R.attr.colorPrimary,
                Color.GRAY
            )
            holder.icon.setColorFilter(tint)
        } else {
            holder.size.visibility = View.VISIBLE
            holder.size.text = DualPanePathResolver.formatHumanSize(item.size)
            val localFile = item.rawLocalFile
            val showThumbs = PreferenceManager.getDefaultSharedPreferences(ctx)
                .getBoolean(ctx.getString(R.string.pref_key_show_thumbnails), true)
            val previewType = FilePreviewClassifier.classify(item.name, item.mimeType)
            val isThumbMedia = showThumbs && localFile != null &&
                (previewType == FilePreviewType.IMAGE || previewType == FilePreviewType.VIDEO)

            if (isThumbMedia && isValidForGlide(ctx)) {
                holder.icon.clearColorFilter()
                holder.icon.scaleType = ImageView.ScaleType.CENTER_CROP
                try {
                    Glide.with(ctx)
                        .load(localFile)
                        .override(96, 96)
                        .centerCrop()
                        .placeholder(R.drawable.ic_file)
                        .error(R.drawable.ic_file)
                        .into(holder.icon)
                } catch (_: IllegalArgumentException) {
                }
            } else {
                safeClearGlide(holder.icon)
                holder.icon.scaleType = ImageView.ScaleType.FIT_CENTER
                holder.icon.setImageResource(R.drawable.ic_file)
                val tint = MaterialColors.getColor(
                    holder.icon,
                    com.google.android.material.R.attr.colorOnSurfaceVariant,
                    Color.GRAY
                )
                holder.icon.setColorFilter(tint)
            }
        }

        bindSelectionVisuals(holder, item)

        holder.root.setOnClickListener {
            listener.onPaneInteracted()
            if (isInSelectMode()) {
                listener.onEntrySelectionToggled(item)
            } else {
                listener.onEntryClicked(item, position)
            }
        }

        holder.root.setOnLongClickListener {
            listener.onPaneInteracted()
            listener.onEntryLongClicked(item)
            true
        }
    }

    private fun bindSelectionVisuals(holder: EntryViewHolder, item: PaneEntry.Item) {
        val isSelected = selectionState.isSelected(item.uniqueKey)
        val isAnchor = selectionState.isRangeAnchor(item.uniqueKey)
        holder.checkBadge.visibility = if (isSelected) View.VISIBLE else View.GONE
        if (isSelected) {
            val selectedBg = MaterialColors.getColor(
                holder.root,
                com.google.android.material.R.attr.colorSecondaryContainer,
                holder.root.context.getColor(R.color.selectedItem)
            )
            holder.root.setBackgroundColor(selectedBg)
            holder.checkBadge.alpha = if (isAnchor) 1.0f else 0.85f
        } else if (isAnchor) {
            // Subtle highlight when a row is the pending range-deselect anchor
            val variant = MaterialColors.getColor(
                holder.root,
                com.google.android.material.R.attr.colorSurfaceVariant,
                Color.LTGRAY
            )
            holder.root.setBackgroundColor(Color.argb(90, Color.red(variant), Color.green(variant), Color.blue(variant)))
        } else {
            holder.root.setBackgroundColor(Color.TRANSPARENT)
        }
    }

    class EntryViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val root: View = itemView.findViewById(R.id.dp_item_root)
        val iconContainer: View = itemView.findViewById(R.id.dp_icon_container)
        val icon: ImageView = itemView.findViewById(R.id.dp_item_icon)
        val checkBadge: ImageView = itemView.findViewById(R.id.dp_item_check)
        val name: TextView = itemView.findViewById(R.id.dp_item_name)
        val metaRow: View = itemView.findViewById(R.id.dp_item_meta_row)
        val date: TextView = itemView.findViewById(R.id.dp_item_date)
        val size: TextView = itemView.findViewById(R.id.dp_item_size)
    }
}
