package app.quietfin;

import android.app.Activity;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.*;
import android.webkit.*;
import android.widget.*;

public final class Guest extends Activity {
    private static boolean initialized;
    private WebView page;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!initialized) {
            WebView.setDataDirectorySuffix("guest");
            WebView.setWebContentsDebuggingEnabled(false);
            initialized=true;
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        CookieManager.getInstance().setAcceptCookie(false);
        WebStorage.getInstance().deleteAllData();
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Chrome.INK); root.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        root.setOnApplyWindowInsetsListener((view,insets)->{
            view.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets;
        });
        Chrome chrome=new Chrome(this);LinearLayout bar=new LinearLayout(this);
        EditText address=new EditText(this);address.setSingleLine();address.setSelectAllOnFocus(true);address.setSaveEnabled(false);
        address.setHint("Guest · Search or enter URL");address.setTextColor(Color.WHITE);address.setHintTextColor(Color.LTGRAY);
        address.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        address.setImeOptions(EditorInfo.IME_ACTION_GO|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        bar.addView(address,new LinearLayout.LayoutParams(0,chrome.dp(56),1));
        bar.addView(chrome.action("×","Exit guest",this::finish),chrome.dp(52),chrome.dp(56));root.addView(bar);
        page=new WebView(this);page.setSaveEnabled(false);page.setOnLongClickListener(view->true);
        page.setDownloadListener((url,agent,disposition,type,size)->Toast.makeText(this,"Downloads disabled in guest mode",Toast.LENGTH_SHORT).show());
        WebSettings settings=page.getSettings();settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(false);
        settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        page.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){return !URLUtil.isNetworkUrl(request.getUrl().toString());}
            @Override public void doUpdateVisitedHistory(WebView view,String url,boolean reload){address.setText(url);view.clearHistory();}
        });
        address.setOnEditorActionListener((field,action,event)->{
            String value=field.getText().toString().trim();if(value.isEmpty())return true;
            if(!URLUtil.isNetworkUrl(value))value=android.util.Patterns.WEB_URL.matcher(value).matches()?"https://"+value:"https://duckduckgo.com/?q="+Uri.encode(value);
            page.loadUrl(value);page.requestFocus();getSystemService(InputMethodManager.class).hideSoftInputFromWindow(field.getWindowToken(),0);return true;
        });
        root.addView(page,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
        String target=getIntent().getDataString();if(target!=null&&URLUtil.isNetworkUrl(target))page.loadUrl(target);
    }

    @Override protected void onPause(){
        if(page!=null){
            page.stopLoading();page.clearHistory();page.clearCache(true);
            ((ViewGroup)page.getParent()).removeView(page);page.destroy();page=null;
            WebStorage.getInstance().deleteAllData();CookieManager.getInstance().removeAllCookies(null);
        }
        finish();super.onPause();
    }
}
