package app.quietfin;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.function.Consumer;
import org.json.JSONArray;

final class Chrome {
    static final int INK = 0xff102049, PEACH = 0xffff8975, PAPER = 0xfff3f5ff;
    private final Context context;
    boolean dark;
    static final int MIDNIGHT=0xff020929, NAVY=0xff071b46, CORAL=0xffff6449;
    int paper(){return dark?MIDNIGHT:PAPER;}
    int card(){return dark?NAVY:Color.WHITE;}
    int foreground(){return dark?0xfff8f8ff:INK;}
    int secondary(){return dark?0xffb1bada:0xff505f83;}
    int highlight(){return dark?PEACH:0xff5931bd;}
    int ripple(){return dark?0x448454ff:0x225931bd;}
    GradientDrawable selectedTab(){
        GradientDrawable selected=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xff5420c6,0xff8d18ca});
        selected.setCornerRadius(dp(18));selected.setStroke(dp(1),0xffab71fa);return selected;
    }
    int dialogTheme(){return dark?android.R.style.Theme_Material_Dialog_Alert:android.R.style.Theme_Material_Light_Dialog_Alert;}
    Chrome(Context context) { this.context = context; }
    int dp(int value) { return Math.round(context.getResources().getDisplayMetrics().density * value); }

    GradientDrawable shape(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color); shape.setCornerRadius(dp(radius));
        return shape;
    }

    TextView text(String value, int size, int color) {
        TextView label = new TextView(context);
        label.setText(value); label.setTextSize(size); label.setTextColor(color);
        label.setGravity(Gravity.CENTER_VERTICAL); label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return label;
    }

    TextView action(String icon, String label, Runnable task) {
        TextView control = text(icon, 24, Color.WHITE);
        control.setContentDescription(label); control.setGravity(Gravity.CENTER);
        control.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(ripple()), null, shape(Color.WHITE, 24)));
        control.setOnClickListener(view -> task.run()); control.setFocusable(true);
        return control;
    }

    void add(LinearLayout row, View control) {
        row.addView(control,new LinearLayout.LayoutParams(0,dp(52),1));
    }

    View siteIcon(Library data, String url,String host) {
        if(url.isEmpty()){
            ImageView logo=new ImageView(context);logo.setImageResource(R.drawable.fin);return logo;
        }
        String encoded=data.field(url,"icon","");
        if(!encoded.isEmpty()){
            byte[] bytes=android.util.Base64.decode(encoded,android.util.Base64.NO_WRAP);
            ImageView image=new ImageView(context);image.setImageBitmap(BitmapFactory.decodeByteArray(bytes,0,bytes.length));return image;
        }
        TextView icon=text(host.isEmpty()?"Q":host.substring(0,1).toUpperCase(java.util.Locale.ROOT),16,INK);
        icon.setBackground(shape(0xffe0e6ff,14)); icon.setGravity(Gravity.CENTER); return icon;
    }
    Bitmap wallpaper(int index,int sample){
        BitmapFactory.Options options=new BitmapFactory.Options();options.inSampleSize=sample;
        try(java.io.InputStream input=context.getAssets().open("wallpapers/"+index+".webp")){
            return BitmapFactory.decodeStream(input,null,options);
        }catch(java.io.IOException error){return null;}
    }

    View home(Library library,String engine,Consumer<String> open,Runnable search,Runnable customize){
        FrameLayout page=new FrameLayout(context);page.setBackgroundColor(INK);
        ImageView scenery=new ImageView(context);scenery.setScaleType(ImageView.ScaleType.CENTER_CROP);
        scenery.setImageBitmap(wallpaper(library.data.optInt("wallpaper",0),1));
        page.addView(scenery,-1,-1);
        ScrollView scroll=new ScrollView(context);scroll.setFillViewport(true);scroll.setBackgroundColor(0x55041528);
        page.addView(scroll,-1,-1);
        LinearLayout column=new LinearLayout(context);column.setOrientation(LinearLayout.VERTICAL);column.setGravity(Gravity.CENTER);
        column.setPadding(dp(18),dp(24),dp(18),dp(72));scroll.addView(column);
        TextView brand=text("Quietfin",44,Color.WHITE);brand.setLetterSpacing(-.045f);brand.setGravity(Gravity.CENTER);
        brand.setShadowLayer(dp(12),0,dp(2),0x88002130);column.addView(brand,-1,dp(88));
        TextView input=action("Search "+engine+" or enter address", "Search with "+engine+" or enter address",search);
        input.setTextSize(15);input.setTextColor(INK);input.setBackground(shape(Color.WHITE,28));column.addView(input,-1,dp(54));
        JSONArray history=library.data.optJSONArray("history");
        java.util.Map<String,String> recent=new java.util.LinkedHashMap<>();
        java.util.Map<String,Integer> frequency=new java.util.HashMap<>();
        for(int index=history.length()-1;index>=0;index--){
            String url=history.optString(index);Uri uri=Uri.parse(url);
            if(!android.webkit.URLUtil.isNetworkUrl(url)||uri.getUserInfo()!=null||uri.getHost()==null)continue;
            String host=uri.getHost().toLowerCase(java.util.Locale.ROOT).replaceFirst("^www[.]","");
            recent.putIfAbsent(host,url);frequency.merge(host,1,Integer::sum);
        }
        java.util.List<String> hosts=new java.util.ArrayList<>(recent.keySet());
        hosts.sort((first,second)->frequency.get(second).compareTo(frequency.get(first)));
        LinearLayout row=null;
        for(int index=0;index<Math.min(8,hosts.size());index++){
            if(index%4==0){row=new LinearLayout(context);row.setGravity(Gravity.CENTER);column.addView(row,-1,dp(96));}
            String host=hosts.get(index),url=recent.get(host);
            LinearLayout tile=new LinearLayout(context);tile.setOrientation(LinearLayout.VERTICAL);tile.setGravity(Gravity.CENTER);
            tile.setFocusable(true);tile.setOnClickListener(view->open.accept(url));tile.setContentDescription(host);
            FrameLayout circle=new FrameLayout(context);circle.setBackground(shape(0xfaffffff,24));
            circle.addView(siteIcon(library,url,host),new FrameLayout.LayoutParams(dp(26),dp(26),Gravity.CENTER));tile.addView(circle,dp(46),dp(46));
            TextView caption=text(host,12,Color.WHITE);caption.setGravity(Gravity.CENTER);caption.setSingleLine();
            caption.setEllipsize(TextUtils.TruncateAt.END);caption.setShadowLayer(4,0,2,Color.BLACK);tile.addView(caption,-1,dp(28));
            row.addView(tile,new LinearLayout.LayoutParams(0,-1,1));
        }
        TextView choose=action("Wallpapers","Choose wallpaper",customize);choose.setTextSize(14);choose.setBackground(shape(0x99041528,24));
        FrameLayout.LayoutParams footer=new FrameLayout.LayoutParams(dp(128),dp(48),Gravity.BOTTOM|Gravity.END);
        footer.setMargins(0,0,dp(12),dp(12));page.addView(choose,footer);return page;
    }
}
