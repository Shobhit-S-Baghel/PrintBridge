// SPDX-License-Identifier: GPL-2.0-or-later
package org.printbridge.client;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.*;

/** One explicit LAN destination. Does not discover hosts or send a job twice. */
final class Link {
    static final int RAW=0, IPP=1, IPPS=2, LPR=3;
    static final String[] NAMES={"RAW","IPP","IPPS","LPR"};
    static final int[] PORT={9100,631,631,515};
    final int mode, port;
    final String host, queue, path;
    Link(String h, int m, int p, String q, String resource) {
        if (m < 0 || m > 3 || (p<1 || p>65535 || p==20005)) throw new IllegalArgumentException("Check the printer port.");
        String[] parts=h.split("[.]",-1);
        if (parts.length!=4) throw new IllegalArgumentException("Enter a local IPv4 address.");
        int[] ip = new int[4];
        for (int i=0;i<4;i++) {
            if (!parts[i].matches("0|[1-9][0-9]{0,2}") || (ip[i]=Integer.parseInt(parts[i]))>255)
                throw new IllegalArgumentException("Enter a valid local IPv4 address.");
        }
        if (!(ip[0]==10 || (ip[0]==172 && ip[1]>=16 && ip[1]<=31) || (ip[0]==192 && ip[1]==168)))
            throw new IllegalArgumentException("Use a private home network address.");
        if (!q.matches("[A-Za-z0-9._-]{1,63}")) throw new IllegalArgumentException("Use a short LPR queue name such as lp.");
        if (!resource.matches("/(?:[a-zA-Z0-9_./~-]|%20){0,192}") || resource.contains("..")) throw new IllegalArgumentException("Enter a path such as /ipp/print.");
        host=h; mode=m; port=p; queue=q; path=resource;
    }
    boolean ipp(){return mode==IPP||mode==IPPS;}
    String label(){return NAMES[mode]+" · "+port;}
    String address(){return host+":"+port+(ipp()?path:mode==LPR?" / "+queue:"");}
    static final ScheduledExecutorService timer=Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t=new Thread(r,"print-timeout"); t.setDaemon(true); return t;
    });
    private Socket connect(int ms) throws IOException {
        Socket s=new Socket();
        try {
            s.connect(new InetSocketAddress(host,port),ms);
            s.setSoTimeout(10000);
            return s;
        } catch(IOException ex) { s.close(); throw ex; }
    }
    /** RAW and LPR checks do not carry document bytes. */
    void check() throws IOException {
        if(ipp()){Ipp.query(this);return;}
        try(Socket s=connect(4000)){if(mode==LPR) lpr(s,null);}
    }
    static String shortError(Throwable e) {
        StringBuilder diagnostic=new StringBuilder();
        Throwable cause=e;
        for(int n=0;n<5 && cause!=null;n++,cause=cause.getCause())
            diagnostic.append(' ').append(cause.getMessage());
        String info=diagnostic.toString().toLowerCase(Locale.ROOT);
        if (e instanceof SecurityException || info.contains("eperm") || info.contains("eacces")
                || info.contains("permission denied") || info.contains("operation not permitted"))
            return "access blocked";
        if (info.contains("econnrefused") || info.contains("connection refused")) return "refused";
        if (e instanceof SocketTimeoutException || info.contains("timed out") || info.contains("etimedout")) return "timed out";
        if (e instanceof NoRouteToHostException || info.contains("ehostunreach") || info.contains("enetunreach")
                || info.contains("unreachable") || info.contains("no route")) return "unreachable";
        if (info.contains("econnreset") || info.contains("connection reset")) return "reset";
        if (e instanceof ConnectException) return "connect failed";
        String s=e.getMessage();
        return s!=null && s.length()<70 ? s : "unavailable";
    }
    /** A status read failed after all data was flushed. Never automatically retry. */
    static final class DeliveryUncertain extends IOException {
        private static final long serialVersionUID=1L;
        DeliveryUncertain(IOException cause){
            super("The app sent all the data. The connection reset before delivery could be confirmed. Check the printer before sending another copy.",cause);
        }
    }
    void send(File f, Plan plan) throws IOException {
        if(!f.isFile() || f.length()<1) throw new IOException("No page to send.");
        if(ipp()){Ipp.submit(this,f,plan);return;}
        try(Socket s=connect(5000)) {
            ScheduledFuture<?> deadline=timer.schedule(()->{try{s.close();}catch(IOException ignored){}},240,TimeUnit.SECONDS);
            try {
                if(mode==LPR) lpr(s,f);
                else {
                    OutputStream stream = s.getOutputStream();
                    copy(f,stream);
                    stream.flush();
                    // RAW printing has no mandatory acknowledgment. A server may
                    // close immediately after EOF. Report a reset at this point
                    // differently from a failed write to avoid duplicate jobs.
                    try {
                        InputStream status=s.getInputStream();
                        s.setSoTimeout(700);
                        s.shutdownOutput();
                        byte[] buf=new byte[1024];
                        for(int i=0;i<16 && status.read(buf)>0;i++){}
                    } catch(SocketTimeoutException done) { /* optional status */ }
                    catch(IOException afterFlush) { throw new DeliveryUncertain(afterFlush); }
                }
            } finally { deadline.cancel(false); }
        }
    }
    static void copy(File f,OutputStream out) throws IOException {
        try(InputStream in=new FileInputStream(f)) {
            byte[] b=new byte[32768]; int n;
            while((n=in.read(b))!=-1) {
                if(Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Stopped");
                out.write(b,0,n);
            }
        }
    }
    private static void ack(Socket s) throws IOException {
        int status=s.getInputStream().read();
        if (status!=0) throw new IOException("LPR queue rejected the request ("+status+").");
    }
    private static void command(Socket s,int cmd,String text) throws IOException {
        OutputStream o=s.getOutputStream();
        o.write(cmd); o.write(text.getBytes(StandardCharsets.US_ASCII)); o.write(10);o.flush();
        ack(s);
    }
    private void lpr(Socket s,File f) throws IOException {
        if(f==null) s.setSoTimeout(3000);
        command(s,2,queue);
        OutputStream out=s.getOutputStream();
        if(f==null) { out.write(new byte[]{1,10}); out.flush(); return; }
        String suffix=String.format(Locale.US,"%03dandroid", System.currentTimeMillis()%1000);
        String df="dfA"+suffix;
        byte[] control=("Handroid\nPandroid\nJLocalPrint\nl"+df+"\nU"+df+"\nNdocument\n").getBytes(StandardCharsets.US_ASCII);
        command(s,3,f.length()+" "+df);
        copy(f,out);out.write(0);out.flush();ack(s);
        command(s,2,control.length+" cfA"+suffix);
        out.write(control);out.write(0);out.flush();ack(s);
    }
}
