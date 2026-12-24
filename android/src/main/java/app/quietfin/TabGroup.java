package app.quietfin;

import android.webkit.WebView;
import android.widget.FrameLayout;
import java.util.*;
import org.json.*;

final class TabGroup {
    TabGroup first,second;
    boolean stacked,folded;
    float ratio=.5f;
    String name;
    WebView shown;
    FrameLayout frame;
    SplitPane divider;
    final Set<WebView> pages=new LinkedHashSet<>();

    TabGroup(WebView page,String name){this.name=name;shown=page;pages.add(page);}
    TabGroup(TabGroup first,TabGroup second,boolean stacked){this.first=first;this.second=second;this.stacked=stacked;}

    List<TabGroup> groups(){
        List<TabGroup> result=new ArrayList<>();
        if(first==null)result.add(this);
        else{result.addAll(first.groups());result.addAll(second.groups());}
        return result;
    }
    TabGroup owner(WebView page){
        for(TabGroup group:groups())if(group.pages.contains(page))return group;
        return null;
    }
    TabGroup parent(TabGroup group){
        if(first==null)return null;
        if(first==group||second==group)return this;
        TabGroup found=first.parent(group);return found!=null?found:second.parent(group);
    }
    TabGroup replace(TabGroup target,TabGroup next){
        if(this==target)return next;
        if(first==null)return this;
        first=first.replace(target,next);second=second.replace(target,next);
        return first==null?second:second==null?first:this;
    }
    void applyTheme(Chrome chrome){
        if(divider==null)return;
        divider.applyTheme(chrome);first.applyTheme(chrome);second.applyTheme(chrome);
    }
    void release(){
        if(first==null){if(frame!=null)frame.removeAllViews();frame=null;return;}
        if(divider!=null){ratio=divider.ratio;divider.layout.removeAllViews();divider=null;}
        first.release();second.release();
    }
    JSONObject encode(List<WebView> tabs)throws JSONException{
        JSONObject data=new JSONObject();
        if(first!=null)return data.put("first",first.encode(tabs)).put("second",second.encode(tabs))
            .put("stacked",stacked).put("ratio",divider==null?ratio:divider.ratio);
        JSONArray indices=new JSONArray();
        for(WebView page:pages)indices.put(tabs.indexOf(page));
        return data.put("name",name).put("folded",folded).put("shown",tabs.indexOf(shown)).put("pages",indices);
    }
    static TabGroup restore(JSONObject data,List<WebView> tabs,WebView selected){
        if(data==null)return null;
        try{
            Set<WebView> seen=new HashSet<>();
            TabGroup root=decode(data,tabs,seen,0);
            if(root.first==null||root.groups().size()>4||seen.size()!=tabs.size()||root.owner(selected).shown!=selected)return null;
            return root;
        }catch(JSONException|IndexOutOfBoundsException invalid){return null;}
    }
    private static TabGroup decode(JSONObject data,List<WebView> tabs,Set<WebView> seen,int depth)throws JSONException{
        if(depth>3)throw new JSONException("Too many levels");
        if(data.has("first")){
            TabGroup node=new TabGroup(decode(data.getJSONObject("first"),tabs,seen,depth+1),
                decode(data.getJSONObject("second"),tabs,seen,depth+1),data.getBoolean("stacked"));
            node.ratio=(float)data.getDouble("ratio");return node;
        }
        WebView page=tabs.get(data.getInt("shown"));
        TabGroup group=new TabGroup(page,data.getString("name"));group.folded=data.optBoolean("folded");
        JSONArray indices=data.getJSONArray("pages");group.pages.clear();
        for(int index=0;index<indices.length();index++){
            WebView member=tabs.get(indices.getInt(index));
            if(!seen.add(member))throw new JSONException("Duplicate tab");
            group.pages.add(member);
        }
        if(!group.pages.contains(page))throw new JSONException("Missing selected tab");
        return group;
    }
}
