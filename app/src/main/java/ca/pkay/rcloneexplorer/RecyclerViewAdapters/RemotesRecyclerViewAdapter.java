package ca.pkay.rcloneexplorer.RecyclerViewAdapters;


import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import android.content.Context;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import ca.pkay.rcloneexplorer.DualPane.DualPaneActivity;
import ca.pkay.rcloneexplorer.Fragments.RemotesFragment;
import ca.pkay.rcloneexplorer.Items.RemoteItem;
import ca.pkay.rcloneexplorer.R;
import ca.pkay.rcloneexplorer.util.RemoteQuotaCache;

public class RemotesRecyclerViewAdapter extends RecyclerView.Adapter<RemotesRecyclerViewAdapter.ViewHolder>{

    private List<RemoteItem> remotes;
    private final RemotesFragment.OnRemoteClickListener clickListener;
    private OnRemoteOptionsClick optionsListener;
    private View view;

    public interface OnRemoteOptionsClick {
        void onRemoteOptionsClicked(View view, RemoteItem remoteItem);
    }

    public RemotesRecyclerViewAdapter(List<RemoteItem> remotes, RemotesFragment.OnRemoteClickListener clickListener, OnRemoteOptionsClick optionsListener) {
        this.remotes = remotes;
        Collections.sort(remotes);
        this.optionsListener = optionsListener;
        this.clickListener = clickListener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        view = LayoutInflater.from(parent.getContext()).inflate(R.layout.fragment_remotes_item, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull final ViewHolder holder, final int position) {
        RemoteItem item = remotes.get(position);
        boolean isPinned = item.isPinned();
        holder.remoteName = item.getName();
        holder.tvName.setText(item.getDisplayName());

        int icon = item.getRemoteIcon();
        holder.ivIcon.setImageDrawable(view.getResources().getDrawable(icon));

        if (isPinned) {
            holder.pinIcon.setVisibility(View.VISIBLE);
        } else {
            holder.pinIcon.setVisibility(View.INVISIBLE);
        }

        holder.options.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && pos < remotes.size()) {
                optionsListener.onRemoteOptionsClicked(holder.options, remotes.get(pos));
            }
        });

        holder.openDualPane.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos == RecyclerView.NO_POSITION || pos >= remotes.size()) return;
            RemoteItem target = remotes.get(pos);
            Context ctx = v.getContext();
            Intent dpIntent = new Intent(ctx, DualPaneActivity.class);
            dpIntent.putExtra(DualPaneActivity.EXTRA_INITIAL_REMOTE_NAME, target.getName());
            ctx.startActivity(dpIntent);
        });

        holder.view.setOnClickListener(view -> {
            int pos = holder.getAdapterPosition();
            if (null != clickListener && pos != RecyclerView.NO_POSITION && pos < remotes.size()) {
                clickListener.onRemoteClick(remotes.get(pos));
            }
        });

        bindQuota(holder, item);
    }

    private void bindQuota(@NonNull ViewHolder holder, @NonNull RemoteItem item) {
        final String boundRemoteName = item.getName();
        RemoteQuotaCache.QuotaEntry cached = RemoteQuotaCache.getCached(boundRemoteName);
        if (cached != null) {
            applyQuotaViews(holder, cached);
            return;
        }
        holder.quotaText.setVisibility(View.GONE);
        holder.quotaBar.setVisibility(View.GONE);
        RemoteQuotaCache.fetchAsync(holder.view.getContext(), item, entry -> {
            if (boundRemoteName.equals(holder.remoteName)) {
                applyQuotaViews(holder, entry);
            }
        });
    }

    private void applyQuotaViews(@NonNull ViewHolder holder, @NonNull RemoteQuotaCache.QuotaEntry entry) {
        if (!entry.getSupported()) {
            holder.quotaText.setVisibility(View.GONE);
            holder.quotaBar.setVisibility(View.GONE);
            return;
        }
        String summary = RemoteQuotaCache.formatQuotaSummary(
                entry.getUsedBytes(),
                entry.getTotalBytes(),
                entry.getFreeBytes()
        );
        if (summary.isEmpty()) {
            holder.quotaText.setVisibility(View.GONE);
            holder.quotaBar.setVisibility(View.GONE);
            return;
        }
        holder.quotaText.setText(summary);
        holder.quotaText.setVisibility(View.VISIBLE);
        if (entry.getHasBarData()) {
            holder.quotaBar.setProgress(entry.getUsagePercent());
            holder.quotaBar.setVisibility(View.VISIBLE);
        } else {
            holder.quotaBar.setVisibility(View.GONE);
        }
    }

    public void newData(List<RemoteItem> data) {
        remotes = new ArrayList<>(data);
        notifyDataSetChanged();
    }

    public void removeItem(RemoteItem remoteItem) {
        int index = remotes.indexOf(remoteItem);
        if (index >= 0) {
            remotes.remove(index);
            notifyItemRemoved(index);
        }
    }

    public void moveDataItem(List<RemoteItem> data, int from, int to) {
        remotes = new ArrayList<>(data);
        notifyItemRemoved(from);
        notifyItemInserted(to);
    }

    @Override
    public int getItemCount() {
        if (remotes == null) {
            return 0;
        }
        return remotes.size();
    }

    public class ViewHolder extends RecyclerView.ViewHolder {

        final View view;
        final ImageView ivIcon;
        final TextView tvName;
        final ImageButton options;
        final ImageButton openDualPane;
        final ImageView pinIcon;
        final TextView quotaText;
        final ProgressBar quotaBar;
        public String remoteName;

        ViewHolder(View itemView) {
            super(itemView);
            this.view = itemView;
            this.ivIcon = view.findViewById(R.id.remoteIcon);
            this.tvName = view.findViewById(R.id.remoteName);
            this.options = view.findViewById(R.id.remote_options);
            this.openDualPane = view.findViewById(R.id.remote_open_dual_pane);
            this.pinIcon = view.findViewById(R.id.pin_icon);
            this.quotaText = view.findViewById(R.id.remote_quota_text);
            this.quotaBar = view.findViewById(R.id.remote_quota_bar);
        }
    }

}
