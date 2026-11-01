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
        holder.meta.setText(place.category + "  ·  " + statusText(context, place));
        holder.source.setText(context.getString(R.string.source_format, place.source));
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
        final TextView name, region, meta, source;

        Holder(View view) {
            super(view);
            name = view.findViewById(R.id.place_name);
            region = view.findViewById(R.id.place_region);
            meta = view.findViewById(R.id.place_meta);
            source = view.findViewById(R.id.place_source);
        }
    }
}
