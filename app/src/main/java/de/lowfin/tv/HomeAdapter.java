package de.lowfin.tv;

import android.content.Context;
import android.graphics.Color;
import android.view.*;
import android.widget.*;
import androidx.recyclerview.widget.*;
import org.json.JSONObject;
import java.util.*;
import java.util.function.*;

/** Virtualized shelves, with bounded D-pad navigation and persistent horizontal positions. */
final class HomeAdapter extends RecyclerView.Adapter<HomeAdapter.Shelf> {
    static final int GENRE_START=2+HomeRecommendations.ROWS;
    static boolean recommendation(int row) { return row>=2&&row<GENRE_START; }
    final List<String> labels=new ArrayList<>(Arrays.asList(I18n.text("Weiterschauen"),I18n.text("Als Nächstes")));
    final List<List<JSONObject>> rows=new ArrayList<>();
    private final List<Integer> order=new ArrayList<>();
    private int libraries=-1,banner=-1;
    private List<String> configuredGenres=Collections.emptyList();
    private final Map<Integer,JSONObject> latestLibraries=new LinkedHashMap<>();
    final Map<String,Long> latestChecked=new HashMap<>();
    boolean latest(int row) {return latestLibraries.containsKey(row);}
    Map<Integer,JSONObject> latestLibraries() {return new LinkedHashMap<>(latestLibraries);}
    private DiscoveryHistory discovery=new DiscoveryHistory();
    private boolean initialBannerViewport=true,paired;
    private int departingShelf=-1;
    private final int[] pairHeights=new int[2];
    private boolean pairLayoutPosted;
    Runnable pairSizeChanged=()->{};
    boolean pairedViewport(int row) {
        return row>=0&&row<2&&banner>=0&&!initialBannerViewport&&!hidden(0)&&!hidden(1)&&Math.abs(position(0)-position(1))==1;
    }
    int pairHeight() {return pairHeights[0]>0&&pairHeights[1]>0?pairHeights[0]+pairHeights[1]:Ui.dp(owner.getContext(),440);}
    private void pairMeasured(int row,int height) {
        if(row<0||row>1||height<=0||pairHeights[row]==height)return;pairHeights[row]=height;
        if(paired&&owner!=null&&!pairLayoutPosted) {pairLayoutPosted=true;owner.post(()-> {pairLayoutPosted=false;if(paired)pairSizeChanged.run();});}
    }
    private int shelfVisibility(int row) {
        if(row>=0&&hidden(row))return View.GONE;
        if(paired&&row>=2)return scrollingShelf&&row==departingShelf?View.VISIBLE:View.INVISIBLE;
        return focusedShelf<0||row==focusedShelf||scrollingShelf?View.VISIBLE:View.INVISIBLE;
    }
    private BooleanSupplier bannerAllowed=()->true;
    void bannerAllowed(BooleanSupplier allowed) {bannerAllowed=allowed;}
    boolean banner(int row) {return row>=0&&row==banner;}
    private List<String> keys=Collections.emptyList();
    int logical(int position) { return position<0||position>=order.size()?-1:order.get(position); }
    int position(int row) { return order.indexOf(row); }
    boolean feature(int row) { return row>=2&&row!=libraries&&row!=banner; }
    boolean libraries(int row) { return row>=0&&row==libraries; }
    void configure(android.content.SharedPreferences prefs,Account account,List<String> genres,boolean showLibraries) {
        configure(prefs,account,genres,showLibraries,Collections.emptyList());
    }
    void configure(android.content.SharedPreferences prefs,Account account,List<String> genres,boolean showLibraries,List<JSONObject> views) {
        configuredGenres=new ArrayList<>(genres);
        if(showLibraries) { libraries=rows.size();labels.add(I18n.resource(R.string.home_libraries));rows.add(new ArrayList<>()); }
        boolean showBanner=prefs.getBoolean("discoveryBanner",false);
        if(showBanner) {banner=rows.size();labels.add(I18n.resource(R.string.discovery_banner));rows.add(new ArrayList<>());}
        keys=HomeLayout.keys(genres,showLibraries);if(showBanner) keys.add(HomeLayout.BANNER);order.clear();
        for(String key:HomeLayout.read(prefs,account,HomeLayout.keys(genres,showLibraries,showBanner))) order.add(keys.indexOf(key));
        latestLibraries(prefs,account,views);
    }
    void latestLibraries(android.content.SharedPreferences prefs,Account account,List<JSONObject> views) {
        List<JSONObject> chosen=HomeLatest.selected(prefs,account,views);Map<Integer,JSONObject> active=new LinkedHashMap<>();boolean labelsChanged=false;
        for(JSONObject view:chosen) {
            String key=HomeLatest.PREFIX+view.optString("Id"),label=HomeLatest.label(view);int row=keys.indexOf(key);
            if(row<0) {row=keys.size();keys.add(key);labels.add(label);rows.add(new ArrayList<>());}
            else if(!labels.get(row).equals(label)) {labels.set(row,label);labelsChanged=true;}
            active.put(row,view);
        }
        List<Integer> next=new ArrayList<>();
        for(String key:HomeLayout.read(prefs,account,HomeLayout.keys(configuredGenres,libraries>=0,banner>=0,chosen)))next.add(keys.indexOf(key));
        boolean changed=!next.equals(order);latestLibraries.clear();latestLibraries.putAll(active);
        if(changed||labelsChanged) {
            int keep=navigationRow;order.clear();order.addAll(next);notifyDataSetChanged();
            if(owner!=null&&keep>=0)requestRow(position(keep)>=0?keep:firstRow());
        }
    }
    /** Data/layout state only; never retain an old Activity view hierarchy. */
    static final class State {
        final List<String> keys,labels;final List<List<JSONObject>> rows=new ArrayList<>();
        final Map<Integer,Integer> columns;final Map<String,android.os.Parcelable> positions;final Map<String,Long> latestChecked;
        final int row;final String id;final boolean more;final DiscoveryHistory discovery;final boolean initialBannerViewport;
        State(HomeAdapter adapter,int focusedRow) {
            keys=new ArrayList<>(adapter.keys);labels=new ArrayList<>(adapter.labels);discovery=new DiscoveryHistory(adapter.discovery);initialBannerViewport=adapter.initialBannerViewport;
            for(List<JSONObject> data:adapter.rows) rows.add(new ArrayList<>(data));
            columns=new HashMap<>(adapter.selectedColumns);positions=new HashMap<>(adapter.positions);
            latestChecked=new HashMap<>(adapter.latestChecked);
            row=focusedRow>=0&&focusedRow<rows.size()?focusedRow:adapter.firstRow();
            int column=columns.getOrDefault(row,0);more=!adapter.banner(row)&&!rows.get(row).isEmpty()&&column==rows.get(row).size();
            id=column>=0&&column<rows.get(row).size()?rows.get(row).get(column).optString("Id"):"";
        }
    }
    State snapshot(int row) {
        if(owner!=null) for(int i=0;i<owner.getChildCount();i++) {
            Shelf shelf=(Shelf)owner.getChildViewHolder(owner.getChildAt(i));int logical=logical(shelf.getBindingAdapterPosition());
            if(shelf.banner!=null) continue;
            if(shelf.key!=null) positions.put(shelf.key,shelf.list.getLayoutManager().onSaveInstanceState());
            if(shelf.list.hasFocus()) selectedColumns.put(logical,((ShelfList)shelf.list).selection());
        }
        return new State(this,row);
    }
    boolean restore(State state) {
        if(state==null||!keys.equals(state.keys)||state.rows.size()!=rows.size()) return false;
        for(int i=0;i<rows.size();i++) {rows.set(i,new ArrayList<>(state.rows.get(i)));if(!latest(i))labels.set(i,state.labels.get(i));publishedLabels.put(i,labels.get(i));}
        progressLoaded[0]=progressLoaded[1]=true;
        latestChecked.putAll(state.latestChecked);
        selectedColumns.putAll(state.columns);positions.putAll(state.positions);entryPending=false;discovery=new DiscoveryHistory(state.discovery);initialBannerViewport=state.initialBannerViewport;
        if(!state.id.isEmpty()) for(int i=0;i<rows.get(state.row).size();i++) if(state.id.equals(rows.get(state.row).get(i).optString("Id"))) {selectedColumns.put(state.row,i);break;}
        if(state.more) selectedColumns.put(state.row,rows.get(state.row).size());
        return true;
    }
    void libraries(List<JSONObject> views) {
        if(libraries<0) return;List<JSONObject> data=new ArrayList<>();
        for(JSONObject view:views) if(!"livetv".equals(view.optString("CollectionType"))) {
            try { JSONObject card=new JSONObject(view.toString());card.put("Type","LowfinLibrary");data.add(card); } catch(org.json.JSONException ignored) { }
        }
        update(libraries,data);
    }
    private final Images images;
    private final BiConsumer<JSONObject,Integer> play;
    private final IntConsumer more;
    private final BiConsumer<JSONObject,Integer> focused;
    private final IntConsumer move;
    private RecyclerView owner;
    private boolean entryPending=true;
    private boolean libraryContinue;
    private final boolean[] progressLoaded=new boolean[2];
    void updateProgress(int row,List<JSONObject> data){if(row>=0&&row<2)progressLoaded[row]=true;update(row,data);}
    private boolean libraryConfirmBlocked;
    private Runnable leaveTop=()->{};
    void libraryContinue(Runnable top) {
        libraryContinue=true;leaveTop=top;labels.subList(2,labels.size()).clear();rows.subList(2,rows.size()).clear();
        order.clear();order.add(0);order.add(1);keys=new ArrayList<>(Arrays.asList("library-resume","library-next"));
        labels.set(0,I18n.text("Fortsetzen"));
    }
    void leaveLibraryRows() {
        if(!libraryContinue)return;
        pendingRow=-1;navigationRow=-1;scrollingShelf=false;
        if(owner!=null)for(int i=0;i<owner.getChildCount();i++) {
            Shelf shelf=(Shelf)owner.getChildViewHolder(owner.getChildAt(i));
            if(shelf.list!=null){((ShelfList)shelf.list).cancelEntry();shelf.list.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);}
        }
    }
    boolean libraryKey(KeyEvent event) {
        if(!libraryContinue||owner==null)return false;
        int row=pendingRow>=0?pendingRow:navigationRow,key=event.getKeyCode();
        Shelf shelf=row<0?null:(Shelf)owner.findViewHolderForAdapterPosition(position(row));
        ShelfList list=shelf==null?null:(ShelfList)shelf.list;
        boolean confirm=key==KeyEvent.KEYCODE_DPAD_CENTER||key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_NUMPAD_ENTER;
        if(confirm) {
            if(libraryConfirmBlocked||pendingRow>=0||list!=null&&list.pendingCard>=0) {
                if(event.getAction()==KeyEvent.ACTION_DOWN)libraryConfirmBlocked=true;
                if(event.getAction()==KeyEvent.ACTION_UP)libraryConfirmBlocked=false;
                return true;
            }
            return false;
        }
        if(row<0||row>=rows.size())return false;
        boolean vertical=key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN;
        boolean horizontal=key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT;
        if(!vertical&&!horizontal)return false;
        if(event.getAction()!=KeyEvent.ACTION_DOWN)return true;
        int direction=key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_LEFT?-1:1;
        if(vertical) {
            int target=nextRow(row,direction);
            if(target>=0)move.accept(target);
            else if(direction<0&&event.getRepeatCount()==0&&pendingRow<0&&!scrollingShelf)leaveTop.run();
        } else if(pendingRow>=0) {
            int target=pendingColumn+direction;
            if(target<0)openMenu.run();
            else if(target<=rows.get(row).size()){pendingColumn=target;selectedColumns.put(row,target);}
        } else if(list!=null)list.moveCard(list.findFocus(),direction);
        return true;
    }
    private boolean scrollingShelf;
    private int pendingRow=-1,pendingColumn,lastColumn,focusedShelf=-1,navigationRow=-1;
    private final Map<Integer,Integer> selectedColumns=new HashMap<>();
    private final Map<Integer,String> publishedLabels=new HashMap<>();
    private Runnable openMenu=()->{};
    void onOpenMenu(Runnable action) { openMenu=action; }
    private Consumer<JSONObject> actions=item->{};
    void onActions(Consumer<JSONObject> action) { actions=action; }
    private final RecyclerView.RecycledViewPool pool=new RecyclerView.RecycledViewPool();
    private final Map<String,android.os.Parcelable> positions=new HashMap<>();
    HomeAdapter(Images images,List<String> genres,BiConsumer<JSONObject,Integer> play,IntConsumer more,BiConsumer<JSONObject,Integer> focused,IntConsumer move) {
        this.images=images; this.play=play; this.more=more; this.focused=focused; this.move=move; for(int i=0;i<HomeRecommendations.ROWS;i++) labels.add(I18n.text("Empfehlungen")); labels.addAll(genres);
        for(int i=0;i<labels.size();i++) { rows.add(new ArrayList<>());order.add(i); } setHasStableIds(true);
    }
    @Override public void onAttachedToRecyclerView(RecyclerView recycler) {
        owner=recycler;
        recycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(RecyclerView view,int dx,int dy) {
                updateHeadings();
                if(paired&&pendingRow>=0) {
                    Shelf target=(Shelf)view.findViewHolderForAdapterPosition(position(pendingRow));
                    if(target!=null)focusPending(target);
                }
            }
        });
        recycler.addOnLayoutChangeListener((view,l,t,r,b,ol,ot,or,ob)-> {
            updateHeadings();
            if(pendingRow>=0)recycler.post(()-> {if(owner==recycler&&pendingRow>=0) {Shelf target=(Shelf)recycler.findViewHolderForAdapterPosition(position(pendingRow));if(target!=null)focusPending(target);}});
        });
        recycler.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override public void getItemOffsets(android.graphics.Rect out,View view,RecyclerView parent,RecyclerView.State state) {
                if(parent.getChildAdapterPosition(view)==getItemCount()-1) out.bottom=Ui.dp(parent.getContext(),libraryContinue?12:244);
            }
        });
    }
    void setFocusedShelf(int row) {
        int previous=focusedShelf;boolean nextPair=pairedViewport(row);
        departingShelf=nextPair&&owner!=null&&ScrollMotion.enabled(owner)?feature(previous)?previous:scrollingShelf?departingShelf:-1:-1;
        paired=nextPair;
        focusedShelf=feature(row)&&I18n.preferences().getBoolean("singleShelf",true)?row:-1;
        if(owner!=null&&previous!=focusedShelf&&ScrollMotion.enabled(owner)) scrollingShelf=true;
        updateShelfVisibility();
        if(owner!=null&&previous!=focusedShelf&&!ScrollMotion.enabled(owner)) { View child=owner.getLayoutManager().findViewByPosition(position(focusedShelf));if(child!=null) Motion.enter(child,position(row)>position(previous)); }
    }
    private void updateShelfVisibility() {
        if(owner!=null) for(int i=0;i<owner.getChildCount();i++) { View child=owner.getChildAt(i); int index=logical(owner.getChildAdapterPosition(child)); child.setVisibility(shelfVisibility(index)); shelfHeading((Shelf)owner.getChildViewHolder(child),index); }
    }
    private final android.graphics.Rect headingBounds=new android.graphics.Rect();
    private void updateHeadings() {
        if(owner!=null) for(int i=0;i<owner.getChildCount();i++) {
            View child=owner.getChildAt(i);shelfHeading((Shelf)owner.getChildViewHolder(child),logical(owner.getChildAdapterPosition(child)));
        }
    }
    private void shelfHeading(Shelf shelf,int row) {
        if(shelf.banner!=null) {shelf.banner.syncVisibility();return;}
        View heading=(View)shelf.label.getParent();boolean visible=!feature(row);
        if(!visible&&owner!=null&&shelf.itemView.getParent()==owner&&heading.getHeight()>0) {
            heading.getDrawingRect(headingBounds);owner.offsetDescendantRectToMyCoords(heading,headingBounds);
            visible=headingBounds.top>=owner.getPaddingTop()&&headingBounds.bottom<=owner.getHeight()-owner.getPaddingBottom();
        }
        int visibility=visible?View.VISIBLE:View.INVISIBLE;
        if(heading.getVisibility()!=visibility) heading.setVisibility(visibility);
    }
    void requestRow(int row) {
        requestRow(row,true);
    }
    /** Returning from details restores the viewport before its first visible frame. */
    void restoreRow(int row) {
        requestRow(row,false);
    }
    private void requestRow(int row,boolean animate) {
        if(owner==null||row<0||row>=rows.size()) return;
        // Explicit navigation must win over a continue row which finishes loading later.
        if(row!=firstRow()) {entryPending=false;initialBannerViewport=false;}
        if(hidden(row)) { int target=nextRow(row,1); move.accept(target>=0?target:nextRow(row,-1)); return; }
        pendingRow=row;navigationRow=row;
        for(int i=0;i<owner.getChildCount();i++) {
            Shelf existing=(Shelf)owner.getChildViewHolder(owner.getChildAt(i));
            if(existing.list!=null) {
                boolean active=logical(existing.getBindingAdapterPosition())==row;
                existing.list.setDescendantFocusability(active?ViewGroup.FOCUS_AFTER_DESCENDANTS:ViewGroup.FOCUS_BLOCK_DESCENDANTS);
                if(!active) {((ShelfList)existing.list).cancelEntry();existing.list.clearFocus();}
            }
        }
        pendingColumn=Math.min(selectedColumns.getOrDefault(row,lastColumn),Math.max(0,rows.get(row).size()));
        // Reveal the destination before requesting its card; a previous single shelf may hide it.
        List<JSONObject> items=rows.get(row); focused.accept(items.isEmpty()?null:items.get(Math.min(pendingColumn,items.size()-1)),row);
        int viewport=paired?Math.min(position(0),position(1)):initialBannerViewport&&banner>=0&&position(banner)==0&&row==firstRow()?position(banner):position(row);
        Runnable settled=()-> {scrollingShelf=false;departingShelf=-1;updateShelfVisibility();if(owner!=null) {Shelf shelf=(Shelf)owner.findViewHolderForAdapterPosition(position(row));if(shelf!=null)focusPending(shelf);}};
        // Start only after the destination viewport has its final geometry.
        // Keep focus pending until the single motion completes.
        scrollingShelf=true;
        if(!animate)ScrollMotion.snap(owner,viewport,true,settled);
        else if(owner.isLayoutRequested()&&ScrollMotion.enabled(owner))ScrollMotion.afterLayout(owner,viewport,true,settled);
        else ScrollMotion.position(owner,viewport,true,settled);
        owner.post(()-> { Shelf shelf=(Shelf)owner.findViewHolderForAdapterPosition(position(row)); if(shelf!=null) focusPending(shelf); });
    }
    private void focusPending(Shelf shelf) {
        if(pendingRow<0||logical(shelf.getBindingAdapterPosition())!=pendingRow||owner.hasPendingAdapterUpdates()||owner.isLayoutRequested()) return;
        // The paired shelves keep fixed geometry during the movement, and the home
        // layout manager suppresses focus-induced scrolling. Highlight an available
        // target after layout without waiting for the animation to finish.
        boolean earlyPair=paired&&scrollingShelf&&shelf.list!=null;
        if(scrollingShelf&&!earlyPair)return;
        // Moving focus into a row still passing through the viewport can recycle that
        // very card before vertical motion finishes, losing the pending selection.
        if(!earlyPair&&(owner.getScrollState()!=RecyclerView.SCROLL_STATE_IDLE||owner.getLayoutManager().isSmoothScrolling())) return;
        if(shelf.banner!=null) {pendingRow=-1;shelf.banner.requestFocus();return;}
        if(entryPending&&rows.get(pendingRow).isEmpty()) return;
        int column=pendingColumn; pendingRow=-1;
        ((ShelfList)shelf.list).enterCard(column);
    }
    void metadata(org.json.JSONObject response) {
        Map<String,JSONObject> changed=new HashMap<>(); org.json.JSONArray values=Json.array(response,"changes");
        for(int i=0;i<values.length();i++) { JSONObject item=Json.object(values.optJSONObject(i),"item"); if(!item.optString("Id").isEmpty()) changed.put(item.optString("Id"),item); }
        Set<String> removed=new HashSet<>();org.json.JSONArray deleted=Json.array(response,"removed");for(int i=0;i<deleted.length();i++)removed.add(deleted.optString(i));
        if(changed.isEmpty()&&removed.isEmpty()) return;
        for(int row=0;row<rows.size();row++) {
            if(banner(row)) {
                boolean modified=false;String selected=discovery.current()==null?"":discovery.current().optString("Id");
                if(discovery.items.removeIf(item->removed.contains(item.optString("Id")))){modified=true;discovery.index=Math.min(discovery.index,discovery.items.size()-1);for(int i=0;i<discovery.items.size();i++)if(selected.equals(discovery.items.get(i).optString("Id")))discovery.index=i;discovery.empty=discovery.items.isEmpty();}
                for(int i=0;i<discovery.items.size();i++) {JSONObject fresh=changed.get(discovery.items.get(i).optString("Id"));if(fresh!=null&&"Movie".equals(fresh.optString("Type"))) {discovery.items.set(i,fresh);modified=true;}}
                if(modified&&discovery.observer!=null) discovery.observer.run();continue;
            }
            List<JSONObject> previous=rows.get(row),updated=null;
            for(int i=0;i<previous.size();i++) {
                JSONObject replacement=changed.get(previous.get(i).optString("Id"));
                if(replacement!=null) { if(updated==null) updated=new ArrayList<>(previous);updated.set(i,replacement); }
            }
            if(!removed.isEmpty()){List<JSONObject> kept=updated==null?new ArrayList<>(previous):updated;if(kept.removeIf(item->removed.contains(item.optString("Id"))))updated=kept;}
            if(updated!=null) update(row,updated);
        }
    }
    void recommendations(List<JSONObject> data) {
        for(int i=0;i<HomeRecommendations.ROWS;i++) {
            JSONObject bucket=i<data.size()?data.get(i):null;
            labels.set(2+i,bucket==null?I18n.text("Empfehlungen"):HomeRecommendations.title(bucket));
            List<JSONObject> movies=new ArrayList<>(); appendItems(bucket,movies);
            update(2+i,movies);
        }
    }
    private static void appendItems(JSONObject bucket,List<JSONObject> result) {
        if(bucket==null) return;
        org.json.JSONArray items=Json.array(bucket,"Items");
        for(int i=0;i<items.length();i++) { JSONObject item=items.optJSONObject(i); if(item!=null) result.add(item); }
    }
    private boolean hidden(int row) {
        if(libraryContinue) return false;
        android.content.SharedPreferences prefs=I18n.preferences();
        if(row==0&&!prefs.getBoolean("homeResume",true)||row==1&&!prefs.getBoolean("homeNext",true)) return true;
        if(row>=0&&row<2&&progressLoaded[row]&&rows.get(row).isEmpty())return true;
        return latest(row)&&rows.get(row).isEmpty()||recommendation(row)&&(row-2>=prefs.getInt("recommendationRows",5)||rows.get(row).isEmpty());
    }
    private int nextRow(int current,int direction) {
        int next=position(current)+direction;
        while(next>=0&&next<order.size()&&(hidden(logical(next))||libraryContinue&&rows.get(logical(next)).isEmpty())) next+=direction;
        return next>=0&&next<order.size()?logical(next):-1;
    }
    int firstRow() { if(libraryContinue&&rows.get(0).isEmpty()&&!rows.get(1).isEmpty())return 1;for(int row:order) if(!banner(row)&&!hidden(row)) return row;return banner>=0?banner:0; }
    void moveRow(int current,int direction) { initialBannerViewport=false;int target=nextRow(current,direction); if(target>=0) move.accept(target); }
    void update(int index,List<JSONObject> data) {
        if(position(index)<0) {rows.set(index,data);return;}
        Shelf shelf=owner==null?null:(Shelf)owner.findViewHolderForAdapterPosition(position(index));
        boolean restore=shelf!=null&&shelf.list!=null&&shelf.list.hasFocus()||focusedShelf==index;
        // A restored shelf may exist before its requested card has acquired focus.
        // Its empty selection must not overwrite the remembered/pending column.
        int column=restore&&shelf!=null&&shelf.list.hasFocus()?((ShelfList)shelf.list).selection():selectedColumns.getOrDefault(index,pendingRow==index?pendingColumn:0);
        List<JSONObject> previous=rows.get(index);String previousLabel=publishedLabels.put(index,labels.get(index));
        rows.set(index,data);
        boolean entry=entryPending&&!data.isEmpty()&&!hidden(index)&&index==firstRow();
        if(entry) { entryPending=false; column=0; restore=true; }
        if(!entry&&labels.get(index).equals(previousLabel)&&(owner==null||!owner.hasPendingAdapterUpdates())&&samePresentation(previous,data)) {
            // Keep fresh nonvisual metadata for actions, without rebinding or restarting focus/scroll.
            if(shelf!=null&&shelf.list!=null&&shelf.list.getAdapter() instanceof Cards) {
                Cards cards=(Cards)shelf.list.getAdapter();List<JSONObject> fresh=new ArrayList<>(data);
                if(cards.data.size()>previous.size()) fresh.add(cards.data.get(cards.data.size()-1));
                cards.data=fresh;
            }
            return;
        }
        if(restore&&column>=0) {
            if(column==previous.size()&&!previous.isEmpty()) column=data.size();
            else if(column<previous.size()) {String id=previous.get(column).optString("Id");for(int i=0;i<data.size();i++) if(id.equals(data.get(i).optString("Id"))) {column=i;break;}}
        }
        notifyItemChanged(position(index));
        if(restore&&hidden(index)){selectedColumns.remove(index);move.accept(firstRow());return;}
        if(restore) {
            selectedColumns.put(index,Math.min(Math.max(0,column),data.size()));
            requestRow(index);
        }
    }
    private static boolean samePresentation(List<JSONObject> before,List<JSONObject> after) {
        if(before.size()!=after.size()) return false;
        for(int i=0;i<before.size();i++) if(!before.get(i).optString("Id").equals(after.get(i).optString("Id"))||!MediaDiff.presentationEquals(before.get(i),after.get(i))) return false;
        return true;
    }
    boolean startupReady() {
        if(!banner(firstRow())&&!publishedLabels.containsKey(firstRow())) return false;
        if(owner!=null) for(int i=0;i<owner.getChildCount();i++) {
            View child=owner.getChildAt(i);if(child.getVisibility()!=View.VISIBLE||child.getBottom()<=0||child.getTop()>=owner.getHeight()) continue;
            Shelf shelf=(Shelf)owner.getChildViewHolder(child);int row=logical(shelf.getBindingAdapterPosition());
            if(shelf.banner!=null) {if(!shelf.banner.ready()) return false;}else if(!hidden(row)&&!publishedLabels.containsKey(row)) return false;
        }
        return true;
    }
    @Override public int getItemViewType(int position) {return banner(logical(position))?1:0;}
    @Override public int getItemCount() { return rows.size(); }
    @Override public long getItemId(int position) { return logical(position); }
    @Override public Shelf onCreateViewHolder(ViewGroup parent,int type) {
        if(type==1) {DiscoveryBanner view=new DiscoveryBanner(parent.getContext());RecyclerView.LayoutParams size=new RecyclerView.LayoutParams(-1,Ui.dp(parent.getContext(),220));size.setMargins(0,Ui.dp(parent.getContext(),6),0,Ui.dp(parent.getContext(),48));view.setLayoutParams(size);return new Shelf(view,null,null,null);}
        Context c=parent.getContext(); LinearLayout box=Ui.column(c); box.setPadding(0,Ui.dp(c,8),0,Ui.dp(c,4));
        LinearLayout head=Ui.row(c); TextView label=Ui.title(c,"",18); label.setSingleLine(true); label.setEllipsize(android.text.TextUtils.TruncateAt.END); head.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        box.addView(head); Ui.space(box,3);
        TextView empty=Ui.text(c,I18n.text("Wird geladen …"),14,Ui.MUTED); empty.setPadding(Ui.dp(c,5),Ui.dp(c,12),0,Ui.dp(c,12)); box.addView(empty);
        RecyclerView list=new ShelfList(c); list.setLayoutManager(ScrollMotion.horizontal(c));
        list.setRecycledViewPool(pool); list.setItemAnimator(null); list.setHasFixedSize(true); list.setItemViewCacheSize(2);
        list.setNestedScrollingEnabled(false); list.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        box.addView(list,new LinearLayout.LayoutParams(-1,Ui.dp(c,194)));
        box.setLayoutParams(new RecyclerView.LayoutParams(-1,-2)); Shelf shelf=new Shelf(box,label,empty,list);
        ((ShelfList)list).afterLayout=()->focusPending(shelf); box.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)-> {int row=logical(shelf.getBindingAdapterPosition());shelfHeading(shelf,row);pairMeasured(row,b-t);}); return shelf;
    }
    @Override public void onBindViewHolder(Shelf shelf,int adapterPosition) {
        int index=logical(adapterPosition);shelf.itemView.setVisibility(shelfVisibility(index));
        if(shelf.banner!=null) {
            shelf.banner.bind(discovery,item->{rows.set(index,new ArrayList<>(Collections.singletonList(item)));if(shelf.banner.hasFocus()) focused.accept(item,index);},item->play.accept(item,index),openMenu,()->focused.accept(discovery.current(),index),bannerAllowed);
            shelf.banner.post(()->focusPending(shelf));return;
        }
        if(shelf.key!=null) positions.put(shelf.key,shelf.list.getLayoutManager().onSaveInstanceState());
        shelf.itemView.setVisibility(shelfVisibility(index));
        shelf.list.setDescendantFocusability(navigationRow<0||navigationRow==index?ViewGroup.FOCUS_AFTER_DESCENDANTS:ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        shelf.key="home-row-"+index; Ui.textIfChanged(shelf.label,labels.get(index)); shelfHeading(shelf,index);
        ViewGroup.LayoutParams rowSize=shelf.itemView.getLayoutParams(); int rowHeight=hidden(index)?0:ViewGroup.LayoutParams.WRAP_CONTENT;if(rowSize.height!=rowHeight){rowSize.height=rowHeight;shelf.itemView.setLayoutParams(rowSize);}
        List<JSONObject> data=rows.get(index); shelf.empty.setVisibility(data.isEmpty()&&index<2?View.VISIBLE:View.GONE); Ui.textIfChanged(shelf.empty,libraryContinue?I18n.text("Keine Einträge"):I18n.text("Hier erscheinen deine ")+(index==0?I18n.text("angefangenen Filme und Folgen"):index==1?I18n.text("nächsten Folgen"):index>=2?labels.get(index)+I18n.text("-Filme"):I18n.text("neuen Filme und Serien")));
        shelf.list.setVisibility(View.VISIBLE);
        Cards adapter=(Cards)shelf.list.getAdapter();
        if(adapter==null) {
            adapter=new Cards(images,new ArrayList<>(),item->{ int position=logical(shelf.getBindingAdapterPosition()); if(position!=RecyclerView.NO_POSITION) { if("More".equals(item.optString("Type"))) more.accept(position); else play.accept(item,position); } },(item,column)->{ int position=logical(shelf.getBindingAdapterPosition()); if(position!=RecyclerView.NO_POSITION&&(focusedShelf<0||position==focusedShelf)) { lastColumn=libraryContinue?((ShelfList)shelf.list).selection():column; selectedColumns.put(position,lastColumn); focused.accept("More".equals(item.optString("Type"))?(rows.get(position).isEmpty()?null:rows.get(position).get(rows.get(position).size()-1)):item,position); } },direction->{ int position=logical(shelf.getBindingAdapterPosition()); int target=nextRow(position,direction); if(position!=RecyclerView.NO_POSITION&&target>=0) { move.accept(target); return true; } if(libraryContinue&&direction<0&&position!=RecyclerView.NO_POSITION){leaveTop.run();return true;}return false; }); shelf.list.setAdapter(adapter);
        }
        adapter.actions=actions;
        ((ShelfList)shelf.list).guarded=libraryContinue;
        ((ShelfList)shelf.list).openMenu=openMenu;
        List<JSONObject> cards=new ArrayList<>(data); if(!libraries(index)&&(!data.isEmpty()||index>=2&&!libraryContinue&&!entryPending)) cards.add(Json.obj("Id","more-"+index,"Type","More","Name",I18n.text("Mehr anzeigen"),"Wide",index<2)); adapter.compact=feature(index); adapter.wide=index<2||libraries(index); adapter.update(cards);
        int height=index<2||libraries(index)?180:204; for(JSONObject item:data) { double ratio=index<2||libraries(index)?16.0/9:Artwork.ratio(item,true); height=Math.max(height,(int)Math.ceil((ratio<1?(index>=2?96:106):216)/ratio)+60); }
        ViewGroup.LayoutParams dimensions=shelf.list.getLayoutParams(); int pixels=Ui.dp(shelf.list.getContext(),height);if(dimensions.height!=pixels){dimensions.height=pixels;shelf.list.setLayoutParams(dimensions);}
        if(positions.containsKey(shelf.key)) shelf.list.getLayoutManager().onRestoreInstanceState(positions.get(shelf.key));
        else ((LinearLayoutManager)shelf.list.getLayoutManager()).scrollToPositionWithOffset(0,0);
        shelf.list.post(()->focusPending(shelf));
    }
    @Override public void onViewAttachedToWindow(Shelf shelf) {
        int row=logical(shelf.getBindingAdapterPosition()); shelfHeading(shelf,row);
        if(shelf.list!=null)shelf.list.setDescendantFocusability(navigationRow<0||navigationRow==row?ViewGroup.FOCUS_AFTER_DESCENDANTS:ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        shelf.itemView.setVisibility(shelfVisibility(row));
        if(shelf.banner!=null) shelf.banner.post(()->focusPending(shelf));else shelf.list.post(()->focusPending(shelf));
    }
    @Override public void onViewRecycled(Shelf shelf) { if(shelf.banner!=null) return;if(shelf.key!=null) positions.put(shelf.key,shelf.list.getLayoutManager().onSaveInstanceState()); }
    static final class Shelf extends RecyclerView.ViewHolder {
        final TextView label,empty; final RecyclerView list; final DiscoveryBanner banner;String key;
        Shelf(View v,TextView label,TextView empty,RecyclerView list) { super(v); this.label=label; this.empty=empty; this.list=list;this.banner=v instanceof DiscoveryBanner?(DiscoveryBanner)v:null; }
    }
    /** Android's default focus search can move right into the next vertical row. */
    static final class ShelfList extends RecyclerView {
        Runnable afterLayout,openMenu;
        private boolean guarded;
        private int anchor=NO_POSITION;
        private long anchorId=NO_ID;
        private int pendingCard=-1;
        private boolean recoveryPosted;
        ShelfList(Context context) { super(context);setDefaultFocusHighlightEnabled(false); }
        @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom) { super.onLayout(changed,left,top,right,bottom); focusCard(); post(()-> {focusCard();if(afterLayout!=null)afterLayout.run();}); }
        void cancelEntry() {pendingCard=-1;stopScroll();}
        void enterCard(int position) {
            remember(position);
            pendingCard=position;
            View ready=getLayoutManager()==null?null:getLayoutManager().findViewByPosition(position);
            if(ready!=null&&!isLayoutRequested()&&!hasPendingAdapterUpdates()&&ready.getLeft()>=getPaddingLeft()&&ready.getRight()<=getWidth()-getPaddingRight()) {
                stopScroll();if(ready.requestFocus()){pendingCard=-1;return;}
            }
            // A vertical shelf change restores its horizontal selection directly.
            // Only deliberate Left/Right navigation should animate along this row.
            ScrollMotion.snap(this,position,false,this::focusCard);
            if(pendingCard>=0)post(this::focusCard);
        }
        void requestCard(int position) {
            remember(position);
            pendingCard=position; ScrollMotion.position(this,position,false,this::focusCard); focusCard(); if(pendingCard>=0) post(this::focusCard);
        }
        int selection() {
            if(pendingCard>=0) return pendingCard;
            if(guarded&&anchor>=0&&getAdapter()!=null&&getAdapter().getItemCount()>0) {
                Adapter<?> adapter=getAdapter();
                if(adapter.hasStableIds())for(int i=0;i<adapter.getItemCount();i++)if(adapter.getItemId(i)==anchorId)return i;
                return Math.min(anchor,adapter.getItemCount()-1);
            }
            View focused=findFocus(),card=focused==null?null:findContainingItemView(focused);
            return card==null?0:Math.max(0,getChildAdapterPosition(card));
        }
        private void remember(int position) {
            if(!guarded||getAdapter()==null||position<0||position>=getAdapter().getItemCount())return;
            anchor=position;anchorId=getAdapter().hasStableIds()?getAdapter().getItemId(position):NO_ID;
        }
        private void focusCard() {
            if(pendingCard<0||isLayoutRequested()||hasPendingAdapterUpdates()||getLayoutManager()==null||getAdapter()==null||getAdapter().getItemCount()==0) return;
            pendingCard=Math.min(pendingCard,getAdapter().getItemCount()-1);
            View next=getLayoutManager().findViewByPosition(pendingCard); if(next!=null&&next.requestFocus()) pendingCard=-1;
            // A row can restore its layout after an interrupted/replaced smooth scroll.
            // Keep the explicit target authoritative when the list is idle but it is absent.
            if(next==null&&!recoveryPosted&&isShown()&&getScrollState()==SCROLL_STATE_IDLE&&!getLayoutManager().isSmoothScrolling()) {
                recoveryPosted=true;
                post(()-> { recoveryPosted=false; if(pendingCard>=0&&isAttachedToWindow()&&isShown()&&!hasPendingAdapterUpdates()&&getScrollState()==SCROLL_STATE_IDLE&&!getLayoutManager().isSmoothScrolling()&&getLayoutManager().findViewByPosition(pendingCard)==null) scrollToPosition(pendingCard); });
            }
        }
        void moveCard(View focused,int direction) {
            View card=focused==null?null:findContainingItemView(focused); int current=guarded?selection():pendingCard>=0?pendingCard:card==null?NO_POSITION:getChildAdapterPosition(card);
            if(current==NO_POSITION) return; int target=current+direction;
            if(target<0) { if(openMenu!=null) openMenu.run(); return; }
            if(target>=getAdapter().getItemCount()) return;
            requestCard(target);
        }
        @Override public View focusSearch(View focused,int direction) {
            View card=findContainingItemView(focused); int position=card==null?NO_POSITION:getChildAdapterPosition(card);
            if(position!=NO_POSITION&&(direction==View.FOCUS_RIGHT||direction==View.FOCUS_LEFT)) {
                int target=position+(direction==View.FOCUS_RIGHT?1:-1);
                if(target<0&&openMenu!=null) { post(openMenu); return focused; }
                if(target>=getAdapter().getItemCount()) return focused;
                if(target>=0) {
                    View next=getLayoutManager().findViewByPosition(target); if(next!=null) return next;
                    requestCard(target); return focused;
                }
            }
            return super.focusSearch(focused,direction);
        }
    }
    private static final class Cards extends RecyclerView.Adapter<Card> {
        private Consumer<JSONObject> actions=item->{};
        private final Images images; private boolean compact, wide; private List<JSONObject> data; private final Consumer<JSONObject> open; private final BiConsumer<JSONObject,Integer> focused; private final IntPredicate move;
        Cards(Images images,List<JSONObject> data,Consumer<JSONObject> open,BiConsumer<JSONObject,Integer> focused,IntPredicate move) { this.images=images; this.data=data; this.open=open; this.focused=focused; this.move=move; setHasStableIds(true); }
        @Override public long getItemId(int position) { return stableId(data.get(position)); }
        private long stableId(JSONObject j) { String id=j.optString("Id");long hash=0xcbf29ce484222325L; for(int i=0;i<id.length();i++) { hash^=id.charAt(i); hash*=0x100000001b3L; } return hash; }
        void update(List<JSONObject> next) {
            List<JSONObject> before=data;
            DiffUtil.DiffResult diff=DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override public int getOldListSize() { return before.size(); }
                @Override public int getNewListSize() { return next.size(); }
                @Override public boolean areItemsTheSame(int a,int b) { return before.get(a).optString("Id").equals(next.get(b).optString("Id")); }
                @Override public boolean areContentsTheSame(int a,int b) { return MediaDiff.presentationEquals(before.get(a),next.get(b)); }
            }); data=next; diff.dispatchUpdatesTo(this);
        }
        @Override public int getItemViewType(int position) { return "More".equals(data.get(position).optString("Type"))?(data.get(position).optBoolean("Wide")?3:2):!wide&&Artwork.ratio(data.get(position),true)<1?(compact?4:0):1; }
        @Override public int getItemCount() { return data.size(); }
        @Override public Card onCreateViewHolder(ViewGroup parent,int type) {
            Context c=parent.getContext(); LinearLayout box=Ui.column(c); Ui.cardFocus(box); box.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS); box.setPadding(Ui.dp(c,5),Ui.dp(c,5),Ui.dp(c,5),Ui.dp(c,5));
            RecyclerView.LayoutParams lp=new RecyclerView.LayoutParams(Ui.dp(c,type==1||type==3?226:type==2||type==4?106:116),-2); lp.setMargins(Ui.dp(c,4),Ui.dp(c,4),Ui.dp(c,8),Ui.dp(c,4)); box.setLayoutParams(lp);
            ArtworkView cover=new ArtworkView(c); box.addView(cover,new LinearLayout.LayoutParams(-1,-2));
            ProgressBar progress=new ProgressBar(c,null,0,R.style.ShelfProgress); progress.setMax(1000); progress.setProgressTintList(android.content.res.ColorStateList.valueOf(Accent.color)); Accent.bind(progress,(view,color)->((ProgressBar)view).setProgressTintList(android.content.res.ColorStateList.valueOf(color))); progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff444444));
            box.addView(progress,new LinearLayout.LayoutParams(-1,Ui.dp(c,3))); Ui.space(box,4);
            TextView title=Ui.text(c,"",13,Color.WHITE); title.setMaxLines(1); title.setEllipsize(android.text.TextUtils.TruncateAt.END); box.addView(title);
            TextView episode=Ui.text(c,"",11,Ui.MUTED); episode.setMaxLines(1); episode.setEllipsize(android.text.TextUtils.TruncateAt.END); box.addView(episode);
            return new Card(box,cover,progress,title,episode);
        }
        @Override public void onBindViewHolder(Card h,int index) {
            JSONObject j=data.get(index); h.cover.ratio(wide||j.optBoolean("Wide")?16.0/9:Artwork.ratio(j,true)); h.cover.crop(Artwork.crop(j,true)); boolean episode="Episode".equals(j.optString("Type"));
            Ui.textIfChanged(h.title,episode?j.optString("SeriesName",j.optString("Name")):j.optString("Name"));
            Ui.textIfChanged(h.episode,episode?Json.label(j):j.optString("ProductionYear","")+"  ·  "+j.optLong("RunTimeTicks")/600000000+" min");
            long pos=Json.position(j),duration=j.optLong("RunTimeTicks")/10000;
            h.progress.setProgress(duration>0?(int)Math.min(1000,pos*1000/duration):0); h.progress.setVisibility("LowfinLibrary".equals(j.optString("Type"))?View.GONE:pos>0?View.VISIBLE:View.INVISIBLE);
            h.episode.setVisibility("LowfinLibrary".equals(j.optString("Type"))?View.GONE:View.VISIBLE);
            // Install the styling once per holder; binding must not recursively wrap listeners.
            h.itemView.setOnFocusChangeListener((view,hasFocus)-> { h.focusStyle.onFocusChange(view,hasFocus); if(hasFocus&&h.getBindingAdapterPosition()!=RecyclerView.NO_POSITION) focused.accept(data.get(h.getBindingAdapterPosition()),h.getBindingAdapterPosition()); });
            View.OnKeyListener navigation=(view,key,event)-> {
                if(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN) {
                    if(event.getAction()==KeyEvent.ACTION_DOWN) move.test(key==KeyEvent.KEYCODE_DPAD_UP?-1:1);
                    return true;
                }
                if(key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT) {
                    if(event.getAction()==KeyEvent.ACTION_DOWN&&h.itemView.getParent() instanceof ShelfList) ((ShelfList)h.itemView.getParent()).moveCard(h.itemView,key==KeyEvent.KEYCODE_DPAD_RIGHT?1:-1);
                    return true;
                } return false;
            };
            if("More".equals(j.optString("Type"))||"LowfinLibrary".equals(j.optString("Type"))) { ConfirmPress.cancel(h.itemView); h.itemView.setOnKeyListener(navigation); h.itemView.setOnLongClickListener(null); }
            else ConfirmPress.bind(h.itemView,navigation,()-> { int position=h.getBindingAdapterPosition(); if(position!=RecyclerView.NO_POSITION) actions.accept(data.get(position)); });
            if("More".equals(j.optString("Type"))) { h.cover.badges("",0); h.cover.setTag(null); MoreArtwork arrow=new MoreArtwork(); h.cover.setImageDrawable(arrow); Accent.bind(h.cover,(view,color)-> { if(((android.widget.ImageView)view).getDrawable() instanceof MoreArtwork) ((MoreArtwork)((android.widget.ImageView)view).getDrawable()).color(color); }); Ui.textIfChanged(h.episode,I18n.text("Alle Titel")); } else { h.cover.setTag(R.id.accent_style,null); images.show(h.cover,j,wide||"Episode".equals(j.optString("Type"))); } String accessibility=(episode?j.optString("SeriesName")+" · ":"")+Json.label(j);if(!android.text.TextUtils.equals(h.itemView.getContentDescription(),accessibility))h.itemView.setContentDescription(accessibility); h.itemView.setOnClickListener(v-> { int position=h.getBindingAdapterPosition(); if(position!=RecyclerView.NO_POSITION) open.accept(data.get(position)); });
        }
        @Override public void onViewRecycled(Card h) { ConfirmPress.cancel(h.itemView); h.cover.badges("",0); h.cover.setTag(null); h.cover.setImageDrawable(null); Motion.reset(h.itemView); }
    }
    static final class MoreArtwork extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private int color=Accent.color;
        private final android.graphics.Path head=new android.graphics.Path();
        void color(int color) { this.color=color; invalidateSelf(); }
        @Override public void draw(android.graphics.Canvas canvas) {
            android.graphics.Rect b=getBounds(); paint.setColor(0xff202023); canvas.drawRect(b,paint);
            paint.setColor(color); paint.setStrokeWidth(Math.max(2,b.width()/35f)); paint.setStyle(android.graphics.Paint.Style.STROKE);
            float x=b.exactCenterX(), y=b.exactCenterY(), r=Math.min(b.width(),b.height())*.18f;
            paint.setStrokeCap(android.graphics.Paint.Cap.ROUND); paint.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            canvas.drawCircle(x,y,r*1.7f,paint); canvas.drawLine(x-r,y,x+r,y,paint);
            head.rewind(); head.moveTo(x,y-r); head.lineTo(x+r,y); head.lineTo(x,y+r); canvas.drawPath(head,paint); paint.setStyle(android.graphics.Paint.Style.FILL);
        }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.OPAQUE; }
    }
    private static final class Card extends RecyclerView.ViewHolder {
        final ArtworkView cover; final ProgressBar progress; final TextView title,episode; final View.OnFocusChangeListener focusStyle;
        Card(View v,ArtworkView cover,ProgressBar progress,TextView title,TextView episode) { super(v); this.cover=cover; this.progress=progress; this.title=title; this.episode=episode; this.focusStyle=v.getOnFocusChangeListener(); }
    }
}
