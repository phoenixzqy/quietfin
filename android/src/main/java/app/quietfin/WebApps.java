package app.quietfin;

import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.Icon;
import android.webkit.WebView;
import java.net.URI;
import java.util.Collections;
import java.util.UUID;
import java.util.function.Consumer;
import org.json.*;

final class WebApps {
    static final String ACTION="app.quietfin.OPEN_WEB_APP";

    static boolean secure(String url){
        if(url==null)return false;
        try{
            URI uri=URI.create(url);
            return "https".equalsIgnoreCase(uri.getScheme())&&uri.getHost()!=null&&uri.getRawUserInfo()==null;
        }catch(IllegalArgumentException error){return false;}
    }

    static boolean sameOrigin(String first,String second){
        if(!secure(first)||!secure(second))return false;
        URI source=URI.create(first),target=URI.create(second);
        return source.getHost().equalsIgnoreCase(target.getHost())&&
            (source.getPort()==-1?443:source.getPort())==(target.getPort()==-1?443:target.getPort());
    }

    static void inspect(WebView page,Consumer<JSONObject> result){
        String slot=JSONObject.quote("quietfin"+UUID.randomUUID());
        String script="(()=>{const link=document.querySelector('link[rel~=manifest][href]');"+
            "if(!link||new URL(link.href).protocol!=='https:')return false;"+
            "fetch(link.href,{mode:'cors',credentials:'same-origin',signal:AbortSignal.timeout(4500)})"+
            ".then(async response=>{if(!response.ok||!response.url.startsWith('https:'))throw Error();"+
            "const reader=response.body.getReader(),decoder=new TextDecoder();let body='';"+
            "for(;;){const part=await reader.read();if(part.done)break;body+=decoder.decode(part.value,{stream:true});"+
            "if(body.length>65536){reader.cancel();throw Error()}}"+
            "const app=JSON.parse(body+decoder.decode());const start=new URL(app.start_url||location.href,response.url);"+
            "window["+slot+"]={name:String(app.name||app.short_name||'').slice(0,80),start:start.href.slice(0,4096)}"+
            "}).catch(()=>{window["+slot+"]={}});return true})()";
        page.evaluateJavascript(script,value->{
            if("true".equals(value))poll(page,slot,result,25);else result.accept(new JSONObject());
        });
    }

    private static void poll(WebView page,String slot,Consumer<JSONObject> result,int attempts){
        page.postDelayed(()->{
            if(!page.isAttachedToWindow())return;
            page.evaluateJavascript("(()=>{const value=window["+slot+"];delete window["+slot+"];return value||null})()",raw->{
                if("null".equals(raw)&&attempts>0){poll(page,slot,result,attempts-1);return;}
                try{result.accept(new JSONObject(raw==null?"{}":raw));}
                catch(JSONException error){result.accept(new JSONObject());}
            });
        },200);
    }

    static boolean pin(Browser activity,String id,String title){
        ShortcutManager manager=activity.getSystemService(ShortcutManager.class);
        if(manager==null||!manager.isRequestPinShortcutSupported())return false;
        Intent intent=new Intent(activity,Browser.class).setAction(ACTION).putExtra("appId",id);
        ShortcutInfo shortcut=new ShortcutInfo.Builder(activity,id).setShortLabel(title)
            .setIcon(Icon.createWithResource(activity,R.drawable.fin)).setIntent(intent).build();
        try{return manager.requestPinShortcut(shortcut,null);}
        catch(IllegalStateException|SecurityException error){return false;}
    }

    static void disable(Browser activity,String id){
        ShortcutManager manager=activity.getSystemService(ShortcutManager.class);
        if(manager!=null)manager.disableShortcuts(Collections.singletonList(id));
    }
}
