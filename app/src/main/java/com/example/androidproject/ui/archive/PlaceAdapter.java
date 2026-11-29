package com.example.androidproject.ui.archive;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.androidproject.R;
import com.example.androidproject.data.Place;

import java.util.ArrayList;
import java.util.List;

/** 보관함 장소 카드 목록 */
class PlaceAdapter extends RecyclerView.Adapter<PlaceAdapter.Holder> {
    interface OnPlaceClick { void onClick(Place place); }

    private final List<Place> items = new ArrayList<>();
    private final OnPlaceClick onClick;

    PlaceAdapter(OnPlaceClick onClick) { this.onClick = onClick; }

    void submit(List<Place> places) {
        items.clear();
        items.addAll(places);
        notifyDataSetChanged();
    }

    @NonNull @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_place, parent, false);
        return new Holder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        Place place = items.get(position);
        Context context = holder.itemView.getContext();
        holder.name.setText(place.displayName());
        holder.region.setText(place.address);
        holder.source.setText(context.getString(R.string.source_format, place.source));
        // 시안 V6Archive: 업종 · 지역 (· 위치 없음), 오른쪽에 상태 (가고 싶은 곳 파랑 / 다녀온 곳 회색)
        String area = com.example.androidproject.common.Ui.shortArea(place.address, place.region);
        holder.meta.setText(place.category + (area.isEmpty() ? "" : " · " + area) + (place.hasCoordinates() ? "" : " · 위치 없음"));
        holder.status.setText(place.visited ? "다녀온 곳" : place.wantToGo ? "가고 싶은 곳" : "");
        holder.status.setTextColor(context.getColor(place.visited ? R.color.gray_500 : R.color.blue_600));
        holder.iconBox.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                context.getColor(com.example.androidproject.common.Ui.categoryBg(place.category))));
        holder.icon.setImageResource(com.example.androidproject.common.Ui.categoryIcon(place.category));
        holder.icon.setImageTintList(android.content.res.ColorStateList.valueOf(
                context.getColor(com.example.androidproject.common.Ui.categoryFg(place.category))));
        holder.itemView.setContentDescription(place.displayName() + ", " + holder.meta.getText() + ", " + statusText(context, place));
        holder.itemView.setOnClickListener(v -> onClick.onClick(place));
    }

    @Override public int getItemCount() { return items.size(); }

    /** "가고 싶은 곳 · 다녀온 곳" 처럼 둘 다 해당할 수 있다 */
    static String statusText(Context context, Place place) {
        if (place.wantToGo && place.visited) {
            return context.getString(R.string.status_visited) + " · " + context.getString(R.string.status_want);
        }
        if (place.visited) return context.getString(R.string.status_visited);
        if (place.wantToGo) return context.getString(R.string.status_want);
        return context.getString(R.string.status_none);
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView name, region, meta, source, status;
        final View iconBox;
        final android.widget.ImageView icon;

        Holder(View view) {
            super(view);
            status = view.findViewById(R.id.place_status);
            iconBox = view.findViewById(R.id.place_icon_box);
            icon = view.findViewById(R.id.place_thumb);
            name = view.findViewById(R.id.place_name);
            region = view.findViewById(R.id.place_region);
            meta = view.findViewById(R.id.place_meta);
            source = view.findViewById(R.id.place_source);
        }
    }
}
