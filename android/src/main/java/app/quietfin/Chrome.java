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
    static final int INK = 0xff092d39, MINT = 0xff57e6c0, PAPER = 0xfff1f7f6;
    private final Context context;
    boolean dark;
    int paper(){return dark?0xff142126:PAPER;}
    int card(){return dark?0xff23373f:Color.WHITE;}
    int foreground(){return dark?0xffedf6f5:INK;}
    int secondary(){return dark?0xffaac0c4:0xff486766;}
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
        control.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x3357e6c0), null, shape(Color.WHITE, 24)));
        control.setOnClickListener(view -> task.run()); control.setFocusable(true);
        return control;
    }

    void add(LinearLayout row, View control) {
        row.addView(control,new LinearLayout.LayoutParams(0,dp(52),1));
    }

    private Library library;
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
        icon.setBackground(shape(0xffd5f6eb,14)); icon.setGravity(Gravity.CENTER); return icon;
    }
    private void section(LinearLayout column, String title, JSONArray urls, Runnable showAll, Consumer<String> open) {
        LinearLayout header = new LinearLayout(context);
        header.addView(text(title,18,foreground()),new LinearLayout.LayoutParams(0,dp(56),1));
        TextView more = action("View all",title,showAll); more.setTextColor(dark?MINT:0xff087865); more.setTextSize(14);
        header.addView(more,dp(76),dp(56)); column.addView(header);
        LinearLayout card = new LinearLayout(context); card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(shape(card(),22)); card.setPadding(dp(16),dp(6),dp(16),dp(6));
        if (urls.length()==0) card.addView(text(title.equals("Bookmarks")?"Save pages with ☆ in the menu.":"Visited pages will appear here.",14,secondary()),-1,dp(60));
        for(int index=urls.length()-1;index>=Math.max(0,urls.length()-3);index--) {
            String url = urls.optString(index), host = Uri.parse(url).getHost();
            if (host==null || host.isEmpty()) continue;
            LinearLayout row = new LinearLayout(context); row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(siteIcon(library,url,host),dp(38),dp(38));
            String heading=library.field(url,"title",host);
            TextView name = text(title.equals("Bookmarks")?library.field(url,"label",heading):heading,15,foreground()); name.setSingleLine(); name.setEllipsize(TextUtils.TruncateAt.END);
            name.setPadding(dp(14),0,dp(8),0); row.addView(name,new LinearLayout.LayoutParams(0,dp(60),1));
            row.addView(text("↗",20,0xff52827e)); row.setContentDescription(url);
            row.setOnClickListener(view -> open.accept(url)); card.addView(row);
        }
        column.addView(card);
    }

    View home(Library source, JSONArray saved, JSONArray history, Runnable bookmarks, Runnable recent, Consumer<String> open, Runnable search) {
        library=source;
        ScrollView scroll = new ScrollView(context); scroll.setBackgroundColor(paper());
        LinearLayout column = new LinearLayout(context); column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(18),dp(20),dp(18),dp(32)); scroll.addView(column);
        LinearLayout hero = new LinearLayout(context); hero.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable ocean = new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{INK,0xff104d56,0xff168574});
        ocean.setCornerRadius(dp(30)); hero.setBackground(ocean); hero.setPadding(dp(20),dp(24),dp(20),dp(20));
        LinearLayout brand = new LinearLayout(context); brand.setGravity(Gravity.CENTER_VERTICAL);
        ImageView fin = new ImageView(context); fin.setImageResource(R.drawable.fin); brand.addView(fin,dp(44),dp(44));
        brand.addView(text("  Quietfin",24,Color.WHITE)); hero.addView(brand);
        TextView prompt = text("Where to next?",28,Color.WHITE); prompt.setLetterSpacing(-.035f);
        hero.addView(prompt,-1,dp(84));
        TextView input = text("Search or enter address   →",15,INK); input.setGravity(Gravity.CENTER);
        input.setBackground(shape(MINT,28)); input.setOnClickListener(view -> search.run());
        hero.addView(input,-1,dp(54)); column.addView(hero);
        section(column,"Bookmarks",saved,bookmarks,open);
        section(column,"Recent",history,recent,open);
        return scroll;
    }
}
