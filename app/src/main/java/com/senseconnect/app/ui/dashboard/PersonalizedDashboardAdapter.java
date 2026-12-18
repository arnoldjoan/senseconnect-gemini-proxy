package com.senseconnect.app.ui.dashboard;

import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.senseconnect.app.R;
import com.senseconnect.app.core.accessibility.DashboardItem;

import java.util.ArrayList;
import java.util.List;

/**
 * Renders the user's dynamically prioritized dashboard cards derived from
 * AccessibilityProfileManager. Supports large touch targets and clear
 * TalkBack / Braille semantics.
 */
public class PersonalizedDashboardAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface OnItemActionListener {
        void onAction(DashboardItem item);
    }

    private static final int TYPE_PROMINENT = 0;
    private static final int TYPE_ACTIVE = 1;
    private static final int TYPE_PLANNED = 2;

    private final List<DashboardItem> items = new ArrayList<>();
    private final OnItemActionListener listener;
    private boolean largeTouchTargets = false;

    public PersonalizedDashboardAdapter(@NonNull OnItemActionListener listener) {
        this.listener = listener;
    }

    public void submitItems(@NonNull List<DashboardItem> newItems, boolean largeTouchTargets) {
        this.items.clear();
        this.items.addAll(newItems);
        this.largeTouchTargets = largeTouchTargets;
        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(int position) {
        DashboardItem.CardKind kind = items.get(position).kind;
        if (kind == DashboardItem.CardKind.PROMINENT_ACTIVE) {
            return TYPE_PROMINENT;
        } else if (kind == DashboardItem.CardKind.ACTIVE_ACTION) {
            return TYPE_ACTIVE;
        }
        return TYPE_PLANNED;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_PROMINENT) {
            return new ProminentViewHolder(
                    inflater.inflate(R.layout.item_dashboard_prominent, parent, false));
        } else if (viewType == TYPE_ACTIVE) {
            return new ActiveViewHolder(
                    inflater.inflate(R.layout.item_dashboard_active, parent, false));
        }
        return new PlannedViewHolder(
                inflater.inflate(R.layout.item_dashboard_planned, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        DashboardItem item = items.get(position);
        int buttonMinHeight = dpToPx(holder.itemView, largeTouchTargets ? 64 : 54);

        if (holder instanceof ProminentViewHolder) {
            ProminentViewHolder vh = (ProminentViewHolder) holder;
            vh.ivIcon.setImageResource(item.iconRes);
            vh.tvTitle.setText(item.titleRes);
            vh.tvSubtitle.setText(item.subtitleRes);
            vh.tvBadge.setText(item.badgeRes);
            vh.btnAction.setText(item.actionLabelRes);
            vh.btnAction.setIconResource(item.iconRes);
            vh.btnAction.setMinHeight(buttonMinHeight);
            vh.btnAction.setOnClickListener(v -> listener.onAction(item));
            vh.itemView.setContentDescription(
                    vh.itemView.getContext().getString(item.titleRes)
                            + ". " + vh.itemView.getContext().getString(item.subtitleRes)
            );
        } else if (holder instanceof ActiveViewHolder) {
            ActiveViewHolder vh = (ActiveViewHolder) holder;
            vh.ivIcon.setImageResource(item.iconRes);
            vh.tvTitle.setText(item.titleRes);
            vh.tvSubtitle.setText(item.subtitleRes);
            vh.btnAction.setText(item.actionLabelRes);
            vh.btnAction.setMinHeight(dpToPx(holder.itemView, largeTouchTargets ? 56 : 48));
            vh.btnAction.setOnClickListener(v -> listener.onAction(item));
            vh.cardRoot.setOnClickListener(v -> listener.onAction(item));
            vh.cardRoot.setContentDescription(
                    vh.itemView.getContext().getString(item.titleRes)
                            + ". " + vh.itemView.getContext().getString(item.subtitleRes)
            );
        } else if (holder instanceof PlannedViewHolder) {
            PlannedViewHolder vh = (PlannedViewHolder) holder;
            vh.ivIcon.setImageResource(item.iconRes);
            vh.tvTitle.setText(item.titleRes);
            vh.tvSubtitle.setText(item.subtitleRes);
            vh.tvBadge.setText(item.badgeRes);
            vh.itemView.setContentDescription(
                    vh.itemView.getContext().getString(item.titleRes)
                            + ", " + vh.itemView.getContext().getString(item.badgeRes)
                            + ". " + vh.itemView.getContext().getString(item.subtitleRes)
            );
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private static int dpToPx(View view, float dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, view.getResources().getDisplayMetrics()));
    }

    static class ProminentViewHolder extends RecyclerView.ViewHolder {
        final ImageView ivIcon;
        final TextView tvTitle;
        final TextView tvSubtitle;
        final TextView tvBadge;
        final MaterialButton btnAction;

        ProminentViewHolder(@NonNull View itemView) {
            super(itemView);
            ivIcon = itemView.findViewById(R.id.ivIcon);
            tvTitle = itemView.findViewById(R.id.tvTitle);
            tvSubtitle = itemView.findViewById(R.id.tvSubtitle);
            tvBadge = itemView.findViewById(R.id.tvBadge);
            btnAction = itemView.findViewById(R.id.btnAction);
        }
    }

    static class ActiveViewHolder extends RecyclerView.ViewHolder {
        final View cardRoot;
        final ImageView ivIcon;
        final TextView tvTitle;
        final TextView tvSubtitle;
        final MaterialButton btnAction;

        ActiveViewHolder(@NonNull View itemView) {
            super(itemView);
            cardRoot = itemView.findViewById(R.id.cardRoot);
            ivIcon = itemView.findViewById(R.id.ivIcon);
            tvTitle = itemView.findViewById(R.id.tvTitle);
            tvSubtitle = itemView.findViewById(R.id.tvSubtitle);
            btnAction = itemView.findViewById(R.id.btnAction);
        }
    }

    static class PlannedViewHolder extends RecyclerView.ViewHolder {
        final ImageView ivIcon;
        final TextView tvTitle;
        final TextView tvSubtitle;
        final TextView tvBadge;

        PlannedViewHolder(@NonNull View itemView) {
            super(itemView);
            ivIcon = itemView.findViewById(R.id.ivIcon);
            tvTitle = itemView.findViewById(R.id.tvTitle);
            tvSubtitle = itemView.findViewById(R.id.tvSubtitle);
            tvBadge = itemView.findViewById(R.id.tvBadge);
        }
    }
}
