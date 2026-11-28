package com.example.androidproject.ui.room;

import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.androidproject.R;
import com.example.androidproject.common.SimpleTextWatcher;
import com.example.androidproject.data.Place;
import com.example.androidproject.ui.archive.ArchiveActivity;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/** Choose multiple public places without copying personal notes to the room. */
final class ArchiveCandidatePicker {
    interface Existing { boolean contains(Place place); }
    interface Completion { void finish(List<String> addedIds, String error); }
    interface Submitter { void submit(List<Place> places, Completion result); }

    static void show(AppCompatActivity activity,List<Place> places,Existing existing,Submitter submitter) {
        new ArchiveCandidatePicker(activity,places,existing,submitter).open();
    }

    private final AppCompatActivity activity;
    private final List<Place> places, shown=new ArrayList<>();
    private final LinkedHashMap<String,Place> selected=new LinkedHashMap<>();
    private final Existing existing;
    private final Submitter submitter;
    private final BottomSheetDialog dialog;
    private final View content;
    private final EditText query;
    private final TextView empty,error;
    private final MaterialButton submit;
    private final Cards cards=new Cards();
    private String category="전체";
    private boolean writing;

    private ArchiveCandidatePicker(AppCompatActivity activity,List<Place> places,Existing existing,Submitter submitter) {
        this.activity=activity;this.places=places;this.existing=existing;this.submitter=submitter;
        dialog=new BottomSheetDialog(activity);
        content=LayoutInflater.from(activity).inflate(R.layout.sheet_archive_candidates,null);
        dialog.setContentView(content);
        query=content.findViewById(R.id.picker_query);
        empty=content.findViewById(R.id.picker_empty);error=content.findViewById(R.id.picker_error);
        submit=content.findViewById(R.id.picker_submit);
        RecyclerView list=content.findViewById(R.id.picker_places);
        list.setLayoutManager(new LinearLayoutManager(activity));list.setAdapter(cards);
        content.findViewById(R.id.picker_close).setOnClickListener(v->{if(!writing)dialog.dismiss();});
        query.addTextChangedListener(new SimpleTextWatcher(this::filter));
        ChipGroup chips=content.findViewById(R.id.picker_categories);
        LinkedHashSet<String> categories=new LinkedHashSet<>();categories.add("전체");
        for(Place place:places)categories.add(place.category);
        for(String name:categories) {
            Chip chip=new Chip(activity);chip.setId(View.generateViewId());chip.setText(name);
            chip.setCheckable(true);chip.setChecked("전체".equals(name));chips.addView(chip);
        }
        chips.setOnCheckedStateChangeListener((group,ids)->{
            if(!ids.isEmpty()){category=((Chip)group.findViewById(ids.get(0))).getText().toString();filter();}
        });
        submit.setOnClickListener(v->{
            if(places.isEmpty()) {
                dialog.dismiss();activity.startActivity(new Intent(activity,ArchiveActivity.class));return;
            }
            if(writing || selected.isEmpty())return;
            writing=true;dialog.setCancelable(false);query.clearFocus();
            ((android.view.inputmethod.InputMethodManager)activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(query.getWindowToken(),0);
            error.setVisibility(View.GONE);updateButton();cards.notifyDataSetChanged();
            content.findViewById(R.id.picker_close).setEnabled(false);
            submitter.submit(new ArrayList<>(selected.values()),(addedIds,message)->{
                if(activity.isDestroyed() || activity.isFinishing())return;
                writing=false;dialog.setCancelable(true);
                content.findViewById(R.id.picker_close).setEnabled(true);
                for(String id:addedIds)selected.remove(id);
                if(message==null){dialog.dismiss();return;}
                error.setText(message);error.setVisibility(View.VISIBLE);filter();
            });
        });
        filter();
    }

    private void open() {
        dialog.setOnShowListener(d->{
            View sheet=dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if(sheet!=null) {
                ViewGroup.LayoutParams layout=sheet.getLayoutParams();
                layout.height=Math.round(activity.getResources().getDisplayMetrics().heightPixels*0.88f);
                sheet.setLayoutParams(layout);
                sheet.setBackgroundColor(android.graphics.Color.TRANSPARENT);
                BottomSheetBehavior<View> behavior=BottomSheetBehavior.from(sheet);
                behavior.setSkipCollapsed(true);behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            }
        });
        dialog.show();
    }

    private void filter() {
        String term=query.getText().toString().trim().toLowerCase(Locale.ROOT);
        shown.clear();
        for(Place place:places)if((category.equals("전체") || category.equals(place.category)) &&
                (term.isEmpty() || (place.displayName()+" "+place.address+" "+place.region).toLowerCase(Locale.ROOT).contains(term)))shown.add(place);
        empty.setVisibility(shown.isEmpty()?View.VISIBLE:View.GONE);
        empty.setText(places.isEmpty()?"보관함이 비어 있어요.\n장소를 저장한 뒤 후보로 추가해 주세요.":"검색·필터에 맞는 장소가 없어요.");
        cards.notifyDataSetChanged();updateButton();
    }

    private void updateButton() {
        submit.setText(writing?"추가하는 중…":places.isEmpty()?"보관함 열기":selected.isEmpty()?"장소를 선택해 주세요":selected.size()+"곳 후보에 추가");
        submit.setEnabled(!writing && (places.isEmpty() || !selected.isEmpty()));
    }

    private final class Cards extends RecyclerView.Adapter<Cards.Holder> {
        @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent,int type) {
            return new Holder(LayoutInflater.from(activity).inflate(R.layout.item_archive_candidate,parent,false));
        }
        @Override public int getItemCount(){return shown.size();}
        @Override public void onBindViewHolder(@NonNull Holder h,int position) {
            Place place=shown.get(position);boolean added=existing.contains(place),checked=selected.containsKey(place.id);
            h.name.setText(place.displayName());h.address.setText(place.address.isEmpty()?place.region:place.address);
            String status=place.wantToGo && place.visited?"가고 싶은 곳 · 다녀온 곳":place.wantToGo?"가고 싶은 곳":place.visited?"다녀온 곳":"미분류";
            h.state.setText(added?"이미 후보에 있어요":place.category+" · "+status);
            h.check.setChecked(checked || added);h.check.setEnabled(!added && !writing);
            h.card.setStrokeColor(activity.getColor(checked?R.color.blue_600:R.color.gray_100));
            h.card.setCardBackgroundColor(activity.getColor(checked?R.color.blue_50:R.color.white));
            h.card.setAlpha(added?0.55f:1f);h.card.setEnabled(!added && !writing);
            h.card.setContentDescription(place.displayName()+", "+h.address.getText()+", "+(added?"이미 후보에 있어요":checked?"선택됨":"선택 안 됨"));
            h.card.setOnClickListener(v->{
                if(writing || existing.contains(place))return;
                if(selected.containsKey(place.id))selected.remove(place.id);else selected.put(place.id,place);
                int positionNow=h.getBindingAdapterPosition();
                if(positionNow!=RecyclerView.NO_POSITION)notifyItemChanged(positionNow);
                updateButton();
            });
        }
        final class Holder extends RecyclerView.ViewHolder {
            final MaterialCardView card;final TextView name,address,state;final MaterialCheckBox check;
            Holder(View view){super(view);card=(MaterialCardView)view;name=view.findViewById(R.id.picker_place_name);
                address=view.findViewById(R.id.picker_place_address);state=view.findViewById(R.id.picker_place_state);check=view.findViewById(R.id.picker_place_check);}
        }
    }
}
