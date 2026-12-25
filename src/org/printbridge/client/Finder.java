// SPDX-License-Identifier: GPL-2.0-or-later
package org.printbridge.client;

import android.content.Context;
import android.net.*;
import android.net.nsd.*;
import android.os.Build;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** One user-initiated search. Resolves one printer at a time for older Android releases. */
final class Finder {
    private static final class Found {
        final String type;final NsdServiceInfo info;
        Found(String type,NsdServiceInfo i){this.type=type;info=i;}
    }
    static final class Result {
        final ArrayList<Advert> choices=new ArrayList<>();
        String report;

    }
    private final NsdManager nsd;
    private final ConnectivityManager cm;

    private final BlockingQueue<Found> pending=new LinkedBlockingQueue<>(24);
    private final List<NsdManager.DiscoveryListener> listeners=new ArrayList<>();
    private final Set<String> names=new HashSet<>();
    private final Set<String> summaries=new HashSet<>();
    private final Result result=new Result();
    private volatile boolean failed;
    private int unresolved;
    Finder(Context c){
        nsd=(NsdManager)c.getSystemService(Context.NSD_SERVICE);
        cm=(ConnectivityManager)c.getSystemService(Context.CONNECTIVITY_SERVICE);

    }
    private String network() {
        try {
            Network active=cm.getActiveNetwork();
            NetworkCapabilities caps=cm.getNetworkCapabilities(active);
            if(caps==null)return "No default network";
            if(caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))return "VPN active · local access may be limited";
            if(caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))return "Wi-Fi";
            if(caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))return "Ethernet";
            if(caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR))return "Mobile data · check home Wi-Fi";
        }catch(RuntimeException ignored){}
        return "Network unknown";
    }
    private void browse(final String type){
        NsdManager.DiscoveryListener listener=new NsdManager.DiscoveryListener(){
            public void onDiscoveryStarted(String s){}
            public void onStartDiscoveryFailed(String s,int code){failed=true;}
            public void onStopDiscoveryFailed(String s,int code){}
            public void onDiscoveryStopped(String s){}
            public void onServiceLost(NsdServiceInfo info){}
            public void onServiceFound(NsdServiceInfo info){
                if(info!=null)pending.offer(new Found(type,info));
            }
        };
        try{
            nsd.discoverServices(type+".",NsdManager.PROTOCOL_DNS_SD,listener);
            listeners.add(listener);
        }catch(RuntimeException e){failed=true;}
    }
    private static String field(NsdServiceInfo info,String key){
        for(Map.Entry<String,byte[]> e:info.getAttributes().entrySet()){
            if(key.equalsIgnoreCase(e.getKey()) && e.getValue()!=null)
                return new String(e.getValue(),StandardCharsets.UTF_8);
        }
        return "";
    }
    private void resolve(Found found,long ms)throws InterruptedException{
        if(!names.add(found.type+" "+found.info.getServiceName()))return;
        final CountDownLatch latch=new CountDownLatch(1);
        final NsdServiceInfo[] reply={null};
        NsdManager.ResolveListener listener=new NsdManager.ResolveListener(){
            public void onResolveFailed(NsdServiceInfo s,int error){latch.countDown();}
            public void onServiceResolved(NsdServiceInfo s){reply[0]=s;latch.countDown();}
        };
        try{
            nsd.resolveService(found.info,listener);
            boolean done=false;
            try{done=latch.await(ms,TimeUnit.MILLISECONDS);}
            finally{
                if(!done && Build.VERSION.SDK_INT>=34)
                    try{nsd.stopServiceResolution(listener);}catch(RuntimeException ignored){}
            }
            if(!done||reply[0]==null){unresolved++;return;}
            NsdServiceInfo info=reply[0];
            List<InetAddress> hosts=Build.VERSION.SDK_INT>=34?info.getHostAddresses():Collections.singletonList(info.getHost());
            boolean ipv4=false;
            for(InetAddress addr:hosts) {
                if(!(addr instanceof Inet4Address))continue;
                ipv4=true;
                Advert entry=Advert.make(found.type,addr.getHostAddress(),info.getPort(),
                        info.getServiceName(),field(info,"ty"),field(info,"rp"));
                if(entry!=null && summaries.add(entry.details))result.choices.add(entry);
            }
            if(!ipv4)unresolved++;
        }catch(RuntimeException ignored){unresolved++;}
    }
    Result run() throws InterruptedException {
        long start=android.os.SystemClock.elapsedRealtime();
        String net=network();
        StringBuilder status=new StringBuilder(net);
        try {
            for(String type:Advert.TYPES)browse(type);
            long until=Math.max(start+5200,android.os.SystemClock.elapsedRealtime()+1200);
            for(int i=0;i<24;i++){
                long left=until-android.os.SystemClock.elapsedRealtime();
                if(left<1)break;
                Found next=pending.poll(left,TimeUnit.MILLISECONDS);
                if(next==null)break;
                resolve(next,Math.min(2700,Math.max(900,left)));
            }
            if(result.choices.isEmpty()) status.append("\n\nNo printers advertised. For OpenWrt or a USB print server, add its LAN address manually.");
            else status.append("\nChoose a printer to review its settings.");
            if(failed||unresolved>0)status.append("\nSome discovery checks were incomplete.");
            result.report=status.toString();
            return result;
        } finally {
            for(NsdManager.DiscoveryListener listener:listeners)
                try{nsd.stopServiceDiscovery(listener);}catch(RuntimeException ignored){}
        }
    }
}
