package de.lowfin.tv;

import android.content.Context;
import android.graphics.Color;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.AsyncListDiffer;
import org.json.JSONObject;
import java.util.*;
import java.util.function.Consumer;

final class MediaAdapter extends RecyclerView.Adapter<MediaAdapter.Card> {
    private final AsyncListDiffer<JSONObject> differ=new AsyncListDiffer<>(this,MediaDiff.CALLBACK);
    final List<JSONObject> items=new AbstractList<JSONObject>() { public JSONObject get(int index) { return differ.getCurrentList().get(index); } public int size() { return differ.getCurrentList().size(); } };
    boolean fresh,serverCommitted;
    private Runnable openMenu=()->{};
    void onOpenMenu(Runnable action) { openMenu=action; }
    private Consumer<JSONObject> actions=item->{};
    void onActions(Consumer<JSONObject> action) { actions=action; }
    private final Images images; private final Consumer<JSONObject> open;
    private final boolean compact;
    boolean wide,episodeRuntime;
    MediaAdapter(Images images,boolean compact,Consumer<JSONObject> open) { this.images=images; this.open=open; this.compact=compact; setHasStableIds(true); }
    void set(List<JSONObject> list) { set(list,()->{}); }
    void set(List<JSONObject> list,Runnable committed) { differ.submitList(new ArrayList<>(list),committed); }
    @Override public long getItemId(int position) {
        // 64-bit FNV-1a avoids frequent collisions in long libraries.
        String id=items.get(position).optString("Id");long hash=0xcbf29ce484222325L; for(int i=0;i<id.length();i++) { hash^=id.charAt(i); hash*=0x100000001b3L; } return hash;
    }
    int span(int position) { return (wide?16.0/9:Artwork.ratio(items.get(position),false))>1.2?2:1; }
    @Override public int getItemCount() { return items.size(); }
    @Override public Card onCreateViewHolder(ViewGroup parent,int type) {
        Context c=parent.getContext(); LinearLayout box=Ui.column(c); box.setPadding(Ui.dp(c,5),Ui.dp(c,5),Ui.dp(c,5),Ui.dp(c,6));
        Ui.cardFocus(box); box.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        RecyclerView.LayoutParams lp=new RecyclerView.LayoutParams(-1,-2); lp.setMargins(Ui.dp(c,5),Ui.dp(c,5),Ui.dp(c,5),Ui.dp(c,5)); box.setLayoutParams(lp);
        ArtworkView image=new ArtworkView(c);
        box.addView(image,new LinearLayout.LayoutParams(-1,-2));
        Ui.space(box,8); TextView title=Ui.text(c,"",13,Color.WHITE); title.setMaxLines(2); title.setEllipsize(TextUtils.TruncateAt.END); box.addView(title,new LinearLayout.LayoutParams(-1,Ui.dp(c,compact?30:36)));
        TextView subtitle=Ui.text(c,"",11,Ui.MUTED); subtitle.setSingleLine(true); subtitle.setEllipsize(TextUtils.TruncateAt.END); box.addView(subtitle);
        return new Card(box,image,title,subtitle);
    }
    @Override public void onBindViewHolder(Card holder,int position) {
        JSONObject item=items.get(position);String label=Json.label(item);Ui.textIfChanged(holder.title,label); holder.image.ratio(wide?16.0/9:Artwork.ratio(item,false)); holder.image.crop(Artwork.crop(item,false));
        holder.image.transparent("TvChannel".equals(item.optString("Type")));
        JSONObject user=Json.object(item,"UserData"); String sub=item.optString("Type").equals("Season")?item.optInt("RecursiveItemCount",item.optInt("ChildCount"))+I18n.text(" Folgen"):item.optString("ChannelNumber",item.optString("ProductionYear",""));
        if(episodeRuntime&&"Episode".equals(item.optString("Type"))) {
            sub=Json.str(item,"ProductionYear");
            if(item.optLong("RunTimeTicks")>0)sub+=(sub.isEmpty()?"":" · ")+Math.max(1,item.optLong("RunTimeTicks")/600000000L)+" min";
        }
        if(Json.played(item)) sub+="  ✓";
        if(Json.position(item)>0) sub+="  ↻ "+Json.position(item)/60000+" min";
        if(user.optBoolean("IsFavorite")) sub+="  ★";
        Ui.textIfChanged(holder.subtitle,sub.trim());if(!android.text.TextUtils.equals(holder.itemView.getContentDescription(),label))holder.itemView.setContentDescription(label);
        ConfirmPress.bind(holder.itemView,(view,key,event)-> {
            if(key!=KeyEvent.KEYCODE_DPAD_LEFT) return false;
            RecyclerView recycler=(RecyclerView)view.getParent(); int cardPosition=holder.getBindingAdapterPosition();
            if(cardPosition!=RecyclerView.NO_POSITION&&recycler.getLayoutManager() instanceof androidx.recyclerview.widget.GridLayoutManager) {
                androidx.recyclerview.widget.GridLayoutManager layout=(androidx.recyclerview.widget.GridLayoutManager)recycler.getLayoutManager();
                if(layout.getSpanSizeLookup().getSpanIndex(cardPosition,layout.getSpanCount())==0) { if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0) openMenu.run(); return true; }
            } return false;
        },()->current(holder,actions));
        images.show(holder.image,item,wide); holder.itemView.setOnClickListener(v->current(holder,open));
    }
    private void current(Card holder,Consumer<JSONObject> action) {
        int position=holder.getBindingAdapterPosition();
        if(position!=RecyclerView.NO_POSITION&&position<items.size()) action.accept(items.get(position));
    }
    @Override public void onBindViewHolder(Card holder,int position,List<Object> payloads) {
        // A metadata refresh must not cancel a held OK gesture or restart artwork work.
        if(!payloads.isEmpty()) {
            boolean metadataOnly=true;
            for(Object payload:payloads) if(payload!=MediaDiff.METADATA_ONLY) { metadataOnly=false;break; }
            if(metadataOnly) return;
        }
        onBindViewHolder(holder,position);
    }
    @Override public void onViewRecycled(Card card) { ConfirmPress.cancel(card.itemView); card.image.badges("",0); card.image.setTag(null); card.image.setImageDrawable(null); Motion.reset(card.itemView); }
    static final class Card extends RecyclerView.ViewHolder {
        final ArtworkView image; final TextView title,subtitle;
        Card(View v,ArtworkView image,TextView title,TextView subtitle) { super(v); this.image=image; this.title=title; this.subtitle=subtitle; }
    }
}
