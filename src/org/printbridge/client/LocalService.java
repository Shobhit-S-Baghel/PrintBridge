// SPDX-License-Identifier: GPL-2.0-or-later
package org.printbridge.client;

import android.os.ParcelFileDescriptor;
import android.print.*;
import android.printservice.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Publishes each saved profile as a distinct Android print destination. */
public final class LocalService extends PrintService {
    private final ExecutorService pool=Executors.newSingleThreadExecutor();
    private final Map<android.printservice.PrintJob,Future<?>> jobs=new HashMap<>();
    private final android.os.Handler main=new android.os.Handler(android.os.Looper.getMainLooper());
    @Override protected PrinterDiscoverySession onCreatePrinterDiscoverySession(){
        return new PrinterDiscoverySession(){
            void publish(){
                List<PrinterId> obsolete=new ArrayList<>();
                for(PrinterInfo item:getPrinters())obsolete.add(item.getId());
                ArrayList<PrinterInfo> visible=new ArrayList<>();
                for(Printer p:new Profiles(LocalService.this).list()){
                    PrinterId id=generatePrinterId(p.id);
                    obsolete.remove(id);
                    int dpi=p.format.laser()?600:300;
                    int mono=PrintAttributes.COLOR_MODE_MONOCHROME, rgb=PrintAttributes.COLOR_MODE_COLOR;
                    PrintAttributes.MediaSize paper=p.letter?PrintAttributes.MediaSize.NA_LETTER:PrintAttributes.MediaSize.ISO_A4;
                    PrinterCapabilitiesInfo cap=new PrinterCapabilitiesInfo.Builder(id)
                        .addMediaSize(paper,true)
                        .addResolution(new PrintAttributes.Resolution("printer",dpi+" dpi",dpi,dpi),true)
                        .setMinMargins(new PrintAttributes.Margins(150,150,150,150))
                        .setColorModes(p.color?mono|rgb:mono,p.color?rgb:mono)
                        .setDuplexModes(PrintAttributes.DUPLEX_MODE_NONE,PrintAttributes.DUPLEX_MODE_NONE).build();
                    visible.add(new PrinterInfo.Builder(id,p.name,PrinterInfo.STATUS_IDLE)
                        .setDescription(p.link.host+" · "+p.format.label).setCapabilities(cap).build());
                }
                if(!obsolete.isEmpty())removePrinters(obsolete);
                if(!visible.isEmpty())addPrinters(visible);
            }
            @Override public void onStartPrinterDiscovery(List<PrinterId> ids){publish();}
            @Override public void onStopPrinterDiscovery(){}
            @Override public void onValidatePrinters(List<PrinterId> ids){publish();}
            @Override public void onStartPrinterStateTracking(PrinterId id){publish();}
            @Override public void onStopPrinterStateTracking(PrinterId id){}
            @Override public void onDestroy(){}
        };
    }
    @Override protected void onPrintJobQueued(android.printservice.PrintJob job){
        if(!job.start())return;
        PrintJobInfo info=job.getInfo();
        Printer p=new Profiles(this).get(info.getPrinterId().getLocalId());
        if(p==null){job.fail("Printer removed. Select a saved printer in PrintBridge.");return;}
        final Printer target=new Printer(p.id,p.name,p.link,p.format,p.letter,p.color
                && info.getAttributes().getColorMode()!=PrintAttributes.COLOR_MODE_MONOCHROME);
        int copies=info.getCopies();
        ParcelFileDescriptor fd=job.getDocument().getData();
        if(fd==null){job.fail("Android could not provide the document.");return;}
        Future<?> future=pool.submit(()->{
            File input=null;
            try(InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd)){
                input=File.createTempFile("pb_system_",".pdf",getCacheDir());
                Document.stage(in,input);
                Jobs.send(target,getCacheDir(),input,1,0,copies,s->main.post(()->{if(job.isStarted())job.setStatus(s);}));
                main.post(()->{if(job.isStarted())job.complete();});
            }catch(Exception|OutOfMemoryError e){
                main.post(()->{if(job.isStarted())job.fail(Jobs.message(e));});
            }finally{
                if(input!=null)input.delete();
                main.post(()->jobs.remove(job));
            }
        });
        jobs.put(job,future);
    }
    @Override protected void onRequestCancelPrintJob(android.printservice.PrintJob j){
        Future<?> task=jobs.remove(j);
        if(task!=null)task.cancel(true);
        j.cancel();
    }
    @Override public void onDestroy(){pool.shutdownNow();super.onDestroy();}
}
