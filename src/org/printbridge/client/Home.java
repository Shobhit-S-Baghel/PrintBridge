// SPDX-License-Identifier: GPL-2.0-or-later
package org.printbridge.client;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.*;
import java.util.ArrayList;
import java.util.UUID;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;

public final class Home extends Activity {
    private static final int BG=0xfff5f7f6, INK=0xff112e2b, MUTED=0xff536c68,
            BLUE=0xff00685d, LIGHT=0xffe3f4ed, GREEN=0xff066b56, WHITE=Color.WHITE;
    private final ExecutorService pool=Executors.newSingleThreadExecutor();
    private TextView destination, status, fileName, fileMeta, linkBtn, printBtn, checkBtn, findBtn, chooseBtn, count, options;
    private ImageView preview;
    private TextView system,hint;
    private ProgressBar spinner;
    private LinearLayout root;
    private File input;
    private int pages=1, from=1,to=1,copies=1;
    private boolean busy;
    private Printer printer;
    private Profiles printers;
    private TextView title,edit,quick;
    private int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}
    private LinearLayout box(boolean row){
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(row?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        if(row) l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    private LinearLayout.LayoutParams lp(int w,int h,int t){
        LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h));
        l.topMargin=dp(t);return l;
    }
    private void put(LinearLayout parent,View v,int top){parent.addView(v,lp(-1,-2,top));}
    private void flex(LinearLayout l,View v,int left){
        LinearLayout.LayoutParams a=lp(0,-2,0);a.weight=1;a.leftMargin=dp(left);l.addView(v,a);
    }
    private GradientDrawable rect(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private TextView txt(String s,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextColor(color);t.setTextSize(size);
        t.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",0));
        t.setLineSpacing(dp(1),1f);
        return t;
    }
    private TextView action(String s,boolean solid,View.OnClickListener tap){
        TextView t=txt(s,solid?16:14,solid?WHITE:BLUE,true);t.setGravity(Gravity.CENTER);
        t.setPadding(dp(12),dp(8),dp(12),dp(8));t.setMinHeight(dp(solid?52:46));
        t.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x24006b60),
                rect(solid?BLUE:LIGHT,14),null));
        t.setOnClickListener(tap);t.setFocusable(true);
        return t;
    }
    private LinearLayout panel(){
        LinearLayout l=box(false);l.setPadding(dp(17),dp(16),dp(17),dp(16));
        GradientDrawable g=rect(WHITE,20);g.setStroke(dp(1),0xffdde7e1);l.setBackground(g);
        put(root,l,12);return l;
    }
    private void tag(String label,LinearLayout into,int top){
        TextView t=txt(label,11,MUTED,true);t.setLetterSpacing(.13f);
        put(into,t,top);
    }
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        printers=new Profiles(this);
        ScrollView scroll=new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFitsSystemWindows(true);
        if(Build.VERSION.SDK_INT>=35)scroll.setOnApplyWindowInsetsListener((v,i)->{
            android.graphics.Insets a=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            v.setPadding(a.left,a.top,a.right,a.bottom);return i;
        });
        scroll.setFillViewport(true);
        root=box(false);root.setPadding(dp(17),dp(19),dp(17),dp(25));
        scroll.addView(root,new ScrollView.LayoutParams(-1,-2));
        setContentView(scroll);
        LinearLayout banner=box(true);
        ImageView mark=new ImageView(this);mark.setImageResource(R.drawable.mark);
        banner.addView(mark,lp(42,42,0));flex(banner,txt("PrintBridge",23,INK,true),12);
        TextView info=action("Help",false,v->help());info.setBackgroundColor(Color.TRANSPARENT);
        banner.addView(info);put(root,banner,0);

        LinearLayout card=panel();
        tag("DESTINATION",card,0);
        LinearLayout row=box(true);
        title=txt("",19,INK,true);
        flex(row,title,0);
        edit=action("Edit",false,v->configure(printer,null,false));
        edit.setBackgroundColor(Color.TRANSPARENT);row.addView(edit);
        put(card,row,4);
        destination=txt("",14,MUTED,false);
        put(card,destination,3);
        LinearLayout tools=box(true);
        findBtn=action("Find printers",false,v->findPrinters());
        linkBtn=action("Enter address",false,v->configure(null,null,false));
        flex(tools,findBtn,0);flex(tools,linkBtn,8);put(card,tools,13);
        quick=action("HP M1005 on OpenWrt",false,v->configure(null,null,true));
        quick.setBackgroundColor(Color.TRANSPARENT);put(card,quick,3);
        checkBtn=action("Check connection",false,v->check());
        put(card,checkBtn,8);
        LinearLayout line=box(true);
        spinner=new ProgressBar(this);spinner.setVisibility(View.GONE);line.addView(spinner,lp(19,19,0));
        status=txt("",13,MUTED,false);flex(line,status,0);put(card,line,9);
        LinearLayout doc=panel();
        LinearLayout fileRow=box(true);
        preview=new ImageView(this);preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setBackground(rect(0xffe8eeec,9));preview.setPadding(dp(7),dp(6),dp(7),dp(6));
        preview.setContentDescription("View first selected page");preview.setOnClickListener(v->showPreview());
        fileRow.addView(preview,lp(77,100,0));
        LinearLayout desc=box(false);
        tag("DOCUMENT",desc,0);
        fileName=txt("Test page",18,INK,true);fileName.setMaxLines(2);fileName.setEllipsize(TextUtils.TruncateAt.END);
        put(desc,fileName,4);fileMeta=txt("",13,MUTED,false);put(desc,fileMeta,4);
        flex(fileRow,desc,14);put(doc,fileRow,0);
        chooseBtn=action("Choose a PDF or photo",false,v->pick());put(doc,chooseBtn,14);
        LinearLayout details=box(true);count=txt("",14,INK,true); flex(details,count,0);
        options=action("Options",false,v->range());options.setBackgroundColor(Color.TRANSPARENT);
        details.addView(options);put(doc,details,9);
        printBtn=action("Print test page",true,v->confirmPrint());put(root,printBtn,15);
        system=action("Android print settings",false,v->{
            try {startActivity(new Intent(Settings.ACTION_PRINT_SETTINGS));}
            catch(Exception ignored){alert("System printing","In Android Settings, search for Printing and enable PrintBridge.");}
        });system.setBackgroundColor(Color.TRANSPARENT);put(root,system,7);
        hint=txt("Local network   ·   No account required",13,MUTED,false);
        hint.setGravity(Gravity.CENTER);put(root,hint,4);
        try(Document sample=new Document(null)){preview.setImageBitmap(sample.preview(0));}
        catch(Exception ignored){}
        updateLink();
        if(Intent.ACTION_SEND.equals(getIntent().getAction())) {
            Uri shared=getIntent().getParcelableExtra(Intent.EXTRA_STREAM);
            if(shared!=null)load(shared);
        }
    }
    private void updateLink(){
        printer=printers.active();
        boolean saved=printer!=null;
        title.setText(saved?printer.name:"Add your first printer");
        edit.setVisibility(saved?View.VISIBLE:View.GONE);
        checkBtn.setVisibility(saved?View.VISIBLE:View.GONE);
        quick.setVisibility(saved?View.GONE:View.VISIBLE);
        linkBtn.setText(saved?"Printers":"Enter address");
        linkBtn.setOnClickListener(v->{if(printer==null)configure(null,null,false);else manage();});
        destination.setText(saved?printer.link.label()+"  ·  "+printer.link.host+"\n"+printer.format.label:
            "Find a Wi-Fi printer or enter the address of a USB print server.");
        status.setTextColor(MUTED);
        status.setText(saved?media(printer):"Connect to the same network as the printer.");
        refresh();
    }
    private static String media(Printer p){
        return (p.format.receipt()?"Receipt":p.letter?"US Letter":"A4")+(p.color?"  ·  Color when supported":"  ·  Black and white");
    }
    private void refresh(){
        fileMeta.setText(pages+(pages==1?" page":" pages")+" · Tap to preview");
        String range=from==to?"Page "+from:"Pages "+from+"–"+to;
        count.setText(range+"  ·  "+copies+(copies==1?" copy":" copies"));
        int total=(to-from+1)*copies;
        printBtn.setText(printer==null?"Set up printer":input==null&&total==1?"Print test page":"Print "+total+(total==1?" sheet":" sheets"));
    }
    private void lock(boolean working,String msg){
        busy=working;
        if(working)getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        for(TextView t:new TextView[]{linkBtn,checkBtn,findBtn,printBtn,chooseBtn,options,edit,quick,system}){
            t.setEnabled(!busy);t.setAlpha(busy?.52f:1);
        }
        spinner.setVisibility(busy?View.VISIBLE:View.GONE);
        status.setPadding(dp(busy?9:0),0,0,0);
        status.setTextColor(MUTED);status.setText(msg);
    }
    private void feedback(String msg,boolean good){
        if(isDestroyed())return;
        lock(false,msg);
        status.setTextColor(good?GREEN:0xffab391f);
        if(!good)alert("Check before retrying",msg);
    }
    private void alert(String title,String body) {
        if(isDestroyed()||isFinishing())return;
        new AlertDialog.Builder(this).setTitle(title).setMessage(body).setPositiveButton("OK",null).show();
    }
    private void pick() {
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");i.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/pdf","image/*"});
        try{startActivityForResult(i,10);}catch(ActivityNotFoundException ex){alert("Open file","Share a PDF or photo from another app to PrintBridge.");}
    }
    @Override public void onActivityResult(int c,int result,Intent data) {
        super.onActivityResult(c,result,data);
        if(result!=RESULT_OK || data==null || data.getData()==null)return;
        if(c==10)load(data.getData());
        if(c==11)copySource(data.getData());
    }
    private void load(Uri uri){
        if(!"content".equals(uri.getScheme())){alert("Open file","Choose the file using the system file picker.");return;}
        lock(true,"Opening document…");
        pool.execute(()->{
            File temp=null;
            try{
                String name="Your document";
                try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
                    if(c!=null && c.moveToFirst() && !c.isNull(0))name=c.getString(0);
                }catch(Exception ignored){}
                temp=File.createTempFile("chosen_",".doc",getCacheDir());
                Document.stage(getContentResolver().openInputStream(uri),temp);
                final File source=temp;final String label=name;
                try(Document doc=new Document(source)){
                    Bitmap page=doc.preview(0);int num=doc.pages;
                    runOnUiThread(()->{
                        if(isDestroyed()){source.delete();return;}
                        if(input!=null)input.delete();
                        input=source;pages=to=num;from=copies=1;preview.setImageBitmap(page);
                        fileName.setText(label);refresh();lock(false,"Document loaded. Review the page range.");
                    });
                }
            } catch(Exception|OutOfMemoryError e){
                if(temp!=null)temp.delete();
                runOnUiThread(()->feedback(Jobs.message(e),false));
            }
        });
    }
    private void showPreview(){
        if(busy)return;
        ImageView full=new ImageView(this);
        full.setAdjustViewBounds(true);full.setImageDrawable(preview.getDrawable());
        AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle("Page "+from+" of "+pages).setView(full).setPositiveButton("Close",null);
        if(input!=null)b.setNeutralButton("Use test page",(d,w)->reset());
        b.show();
    }
    private void reset(){
        if(input!=null)input.delete();
        input=null;pages=from=to=copies=1;fileName.setText("Test page");refresh();
        try(Document doc=new Document(null)){preview.setImageBitmap(doc.preview(0));}catch(IOException ignored){}
    }
    private EditText field(LinearLayout form,String label,String s,int type){
        put(form,txt(label,13,MUTED,true),9);
        EditText edit=new EditText(this);edit.setSingleLine(true);edit.setInputType(type);
        edit.setTextSize(17);edit.setText(s);edit.setSelectAllOnFocus(true);put(form,edit,1);
        return edit;
    }
    private ScrollView wrap(LinearLayout form){
        ScrollView scroll=new ScrollView(this);
        form.setPadding(dp(22),dp(6),dp(22),dp(8));scroll.addView(form);return scroll;
    }
    private void range(){
        LinearLayout fields=box(false);
        int num=InputType.TYPE_CLASS_NUMBER;
        EditText first=field(fields,"First page",String.valueOf(from),num);
        EditText last=field(fields,"Last page (max "+pages+")",String.valueOf(to),num);
        EditText n=field(fields,"Copies per page (1–25)",String.valueOf(copies),num);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Print options").setView(wrap(fields))
                .setNegativeButton("Cancel",null).setPositiveButton("Apply",null).create();
        d.show();
        d.getButton(-1).setOnClickListener(v->{
            try{
                int a=Integer.parseInt(first.getText().toString()),b=Integer.parseInt(last.getText().toString()),c=Integer.parseInt(n.getText().toString());
                if(a<1||b<a||b>pages){last.setError("Choose pages 1 to "+pages);return;}
                if(c<1||c>25){n.setError("Use 1 to 25");return;}
                int prev=from;from=a;to=b;copies=c;refresh();d.dismiss();
                if(prev!=from){
                    lock(true,"Loading preview…");
                    pool.execute(()->{
                        try(Document doc=new Document(input)){
                            Bitmap bmap=doc.preview(from-1);
                            runOnUiThread(()->{if(!isDestroyed()){preview.setImageBitmap(bmap);lock(false,"Page range updated.");}});
                        } catch(Exception|OutOfMemoryError ex){runOnUiThread(()->feedback(Jobs.message(ex),false));}
                    });
                }
            }catch(NumberFormatException e){first.setError("Fill all three fields with numbers");}
        });
    }
    private void findPrinters(){
        lock(true,"Looking for printer announcements…");
        pool.execute(()->{
            try{
                Finder.Result r=new Finder(this).run();
                runOnUiThread(()->{
                    if(isDestroyed()||isFinishing())return;
                    lock(false,"Search complete. No document sent.");
                    LinearLayout f=box(false);
                    put(f,txt(r.report,15,MUTED,false),6);
                    AlertDialog d=new AlertDialog.Builder(this).setTitle("Nearby printers").setView(wrap(f))
                         .setNegativeButton("Close",null).setPositiveButton("Enter address",(dialog,id)->configure(null,null,false)).create();
                    for(Advert ad:r.choices){
                        if(ad.link==null)continue;
                        put(f,action(ad.title+"\n"+ad.details,false,v->{d.dismiss();configure(null,ad,false);}),10);
                    }
                    d.show();
                });
            }catch(Exception e){runOnUiThread(()->feedback(Jobs.message(e),false));}
        });
    }
    private void manage(){
        LinearLayout f=box(false);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Your printers").setView(wrap(f)).setNegativeButton("Close",null).create();
        for(Printer p:printers.list()){
            put(f,action(p.name+"\n"+p.link.host+" · "+Link.NAMES[p.link.mode],p.id.equals(printer.id),v->{
                printers.activate(p);updateLink();d.dismiss();
            }),9);
        }
        put(f,action("+  Add by address",false,v->{d.dismiss();configure(null,null,false);}),17);
        put(f,action("HP M1005 on OpenWrt",false,v->{d.dismiss();configure(null,null,true);}),8);
        d.show();
    }
    private Spinner select(LinearLayout f,String label,String[] options,int index){
        put(f,txt(label,13,MUTED,true),10);
        Spinner s=new Spinner(this,Spinner.MODE_DIALOG);
        s.setPrompt(label);
        s.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,options));
        s.setSelection(index);f.addView(s,lp(-1,48,0));return s;
    }
    private void onChoice(Spinner s,Runnable callback){
        s.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> parent,View v,int index,long id){callback.run();}
            public void onNothingSelected(AdapterView<?> parent){}
        });
    }
    private void configure(Printer old,Advert found,boolean hp){
        Link l=old!=null?old.link:found!=null?found.link:null;
        int init=l!=null?l.mode:hp?Link.RAW:Link.IPP;
        LinearLayout f=box(false);
        int st=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        String def=old!=null?old.name:found!=null?found.title:hp?"HP LaserJet M1005":"";
        EditText name=field(f,"Printer name",def,st);name.setHint("Optional");
        EditText host=field(f,"Printer or print server IP",l==null?"":l.host,st);
        host.setHint("Private IPv4 address");
        Spinner type=select(f,"Connection",new String[]{"RAW · JetDirect / OpenWrt","IPP · Network printer","IPPS · Secure IPP","LPR · Print queue"},init);
        EditText port=field(f,"Port",String.valueOf(l==null?Link.PORT[init]:l.port),InputType.TYPE_CLASS_NUMBER);
        LinearLayout pathBox=box(false),queueBox=box(false);
        EditText path=field(pathBox,"IPP resource",l==null?"/ipp/print":l.path,st);
        EditText queue=field(queueBox,"LPR queue",l==null?"lp":l.queue,st);
        put(f,pathBox,0);put(f,queueBox,0);
        Spinner driver=select(f,"Printer language",new String[]{""},0);
        TextView note=txt("",14,MUTED,false);put(f,note,3);
        Spinner paper=select(f,"Paper",new String[]{"A4","US Letter"},old!=null&&old.letter?1:0);
        CheckBox color=new CheckBox(this);color.setText("Use color when supported");color.setChecked(old==null||old.color);
        put(f,color,7);
        final ArrayList<Format> formats=new ArrayList<>();
        Runnable updateNote=()->{
            int i=driver.getSelectedItemPosition();
            Format language=i<0||i>=formats.size()?null:formats.get(i);
            note.setText(language==null?"Use the language in the printer manual. A port alone cannot identify it.":language.note);
            boolean sheet=language==null||(!language.laser()&&!language.receipt());
            if(!sheet)paper.setSelection(0);
            paper.setEnabled(sheet);
            color.setVisibility(language!=null&&language.mono()?View.GONE:View.VISIBLE);
        };
        int[] prior={-1};
        Runnable updateType=()->{
            int m=type.getSelectedItemPosition();
            if(m==prior[0])return;
            boolean first=prior[0]<0;prior[0]=m;
            boolean ipp=m==Link.IPP||m==Link.IPPS;
            if(!first)port.setText(String.valueOf(Link.PORT[m]));
            pathBox.setVisibility(ipp?View.VISIBLE:View.GONE);
            queueBox.setVisibility(m==Link.LPR?View.VISIBLE:View.GONE);
            Format choice=first&&old!=null?old.format:ipp?Format.AUTO:hp?Format.XQX:Format.suggest(name.getText().toString());
            formats.clear();
            if(!ipp)formats.add(null);
            for(Format fmt:Format.values()){
                if(ipp?(!fmt.laser()&&!fmt.receipt()):!fmt.ippOnly())formats.add(fmt);
            }
            ArrayList<String> labels=new ArrayList<>();
            for(Format fmt:formats)labels.add(fmt==null?"Select a language":fmt.label);
            driver.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,labels));
            driver.setSelection(Math.max(0,formats.indexOf(choice)));
            updateNote.run();
        };
        onChoice(driver,updateNote);onChoice(type,updateType);updateType.run();
        TextView error=txt("",14,0xffa13523,false);
        put(f,error,5);
        AlertDialog d=new AlertDialog.Builder(this).setTitle(old==null?"Add printer":"Edit printer")
              .setView(wrap(f)).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create();
        if(old!=null)put(f,action("Remove printer",false,v->new AlertDialog.Builder(this)
            .setTitle("Remove "+old.name+"?").setMessage("This removes the saved settings from PrintBridge.")
            .setNegativeButton("Cancel",null).setPositiveButton("Remove",(x,y)->{printers.delete(old);d.dismiss();updateLink();}).show()),8);
        d.show();
        d.getButton(-1).setOnClickListener(v->{
            String ip=host.getText().toString().trim();
            if(ip.isEmpty()){host.requestFocus();host.setError("Enter the printer IP address");return;}
            int m=type.getSelectedItemPosition(),i=driver.getSelectedItemPosition();
            Format fmt=i<0?null:formats.get(i);
            if(fmt==null){driver.performClick();return;}
            try{
                Link dest=new Link(ip,m,Integer.parseInt(port.getText().toString().trim()),
                    m==Link.LPR?queue.getText().toString().trim():"lp",
                    m==Link.IPP||m==Link.IPPS?path.getText().toString().trim():"/ipp/print");
                String label=name.getText().toString().trim();
                if(label.isEmpty())label=fmt==Format.XQX?"HP XQX":Link.NAMES[m]+" · "+ip;
                printers.save(new Printer(old==null?UUID.randomUUID().toString():old.id,label,dest,fmt,
                    paper.getSelectedItemPosition()==1,color.isChecked()));
                d.dismiss();updateLink();
            }catch(IllegalArgumentException e){
                String reason=e instanceof NumberFormatException?"Use a port from 1 to 65535.":e.getMessage();
                error.setText(reason);Toast.makeText(this,reason,Toast.LENGTH_LONG).show();
            }
        });
    }
    private void check(){
        Printer p=printer;if(p==null)return;
        lock(true,"Checking "+p.name+"…");
        pool.execute(()->{
            try{String reply=p.diagnostic();runOnUiThread(()->feedback(reply,true));}
            catch(Exception e){runOnUiThread(()->feedback(Jobs.message(e),false));}
        });
    }
    private void confirmPrint(){
        if(printer==null){configure(null,null,false);return;}
        Printer p=printer;
        String notice=p.link.mode==Link.IPPS?"Secure IPP · verifies the server certificate.":
             "This connection is unencrypted. Use a trusted network.";
        new AlertDialog.Builder(this).setTitle(printBtn.getText()+"?")
            .setMessage(fileName.getText()+"\n"+count.getText()+"\n\n"+p.name+"\n"+Link.NAMES[p.link.mode]+" · "+p.link.address()+
                "\n"+p.format.label+"\n"+media(p)+"\n\n"+notice)
            .setNegativeButton("Cancel",null).setPositiveButton("Print",(d,i)->send(p)).show();
    }
    private void send(Printer p){
        lock(true,"Preparing…");
        final File doc=input;
        final int a=from,b=to,n=copies;
        pool.execute(()->{
            try{
                String message=Jobs.send(p,getCacheDir(),doc,a,b,n,
                    m->runOnUiThread(()->{if(!isDestroyed())status.setText(m);}));
                runOnUiThread(()->feedback(message,true));
            }catch(Link.DeliveryUncertain uncertain){
                runOnUiThread(()->{
                    if(isDestroyed()||isFinishing())return;
                    lock(false,uncertain.getMessage());status.setTextColor(0xff865205);
                    alert("Check the printed page",uncertain.getMessage());
                });
            }catch(Exception|OutOfMemoryError e){runOnUiThread(()->feedback(Jobs.message(e),false));}
        });
    }
    private void help(){
        new AlertDialog.Builder(this).setTitle("PrintBridge  ·  0.1.0")
            .setMessage("Join the printer’s Wi-Fi network. Choose Find printers or add a private address. Settings stay on this phone.\n\n"+
                "For an HP M1005 on OpenWrt, choose HP M1005 on OpenWrt, enter the router address and save. For other USB print servers, select RAW and the actual printer language. An open port does not prove compatibility.\n\n"+
                "For modern printers use IPP and Automatic. IPPS requires a trusted certificate valid for the selected IP. Other modes are unencrypted.\n\n"+
                "Start with one test page. Choose a PDF or photo, or use Share. Options selects pages and copies. Tap the preview to return to the test page.\n\n"+
                "To use the Android Print menu, save a printer here and enable PrintBridge in Android print settings.")
            .setPositiveButton("Close",null).setNeutralButton("Licences",(d,i)->licences()).show();
    }
    private void copySource(Uri uri){
        if(!"content".equals(uri.getScheme()))return;
        pool.execute(()->{
            try(InputStream in=getAssets().open("source.zip");
                OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
                if(out==null)throw new IOException("Choose a writable location.");
                byte[] buffer=new byte[8192];
                int n;
                while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
            }catch(IOException|RuntimeException e){
                runOnUiThread(()->{if(!isDestroyed())alert("Could not save source",Jobs.message(e));});
                return;
            }
            runOnUiThread(()->{if(!isDestroyed())Toast.makeText(this,"Source ZIP saved",Toast.LENGTH_SHORT).show();});
        });
    }
    private void licences(){
        StringBuilder s=new StringBuilder();
        for(String file:new String[]{"NOTICE","COPYING"})try(BufferedReader br=new BufferedReader(new InputStreamReader(getAssets().open(file)))){
            String line;while((line=br.readLine())!=null)s.append(line).append('\n');
        }catch(IOException ignored){}
        new AlertDialog.Builder(this).setTitle("Open-source licences")
                .setMessage("The source ZIP excludes your saved printers.\n\n"+s)
                .setPositiveButton("Close",null)
                .setNeutralButton("Save source",(d,i)->{
                    Intent request=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("application/zip").putExtra(Intent.EXTRA_TITLE,"PrintBridge-source.zip");
                    try{startActivityForResult(request,11);}
                    catch(ActivityNotFoundException e){alert("Source ZIP","The APK also contains assets/source.zip.");}
                }).show();
    }
    @Override public void onDestroy(){
        pool.shutdownNow();
        if(input!=null)input.delete();
        super.onDestroy();
    }
}
