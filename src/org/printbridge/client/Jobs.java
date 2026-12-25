// SPDX-License-Identifier: GPL-2.0-or-later
package org.printbridge.client;
import java.io.*;
import javax.net.ssl.SSLException;

final class Jobs {
    static String send(Printer printer,File cache,File input,int first,int last,int copies,Document.Observer report)throws IOException{
        File job=File.createTempFile("pb_",".spool",cache);
        try{
            report.status("Checking "+printer.name+"…");
            Plan plan;
            try(Document doc=new Document(input)){
                if(last==0)last=doc.pages;
                plan=printer.negotiate((last-first+1)*copies);
                if(!printer.link.ipp())printer.link.check();
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                doc.prepare(job,plan,first,last,copies,report);
            }
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            report.status("Sending · "+plan.format.label);
            try{printer.link.send(job,plan);}
            catch(Link.DeliveryUncertain uncertain){throw uncertain;}
            catch(IOException ex){throw new IOException("Transfer interrupted. Check the printer before retrying. "+message(ex),ex);}
            return "Sent · "+plan.description()+". Check the printed page.";
        }finally{job.delete();}
    }
    static String message(Throwable e){
        if(e instanceof OutOfMemoryError)return "This file needs more memory. Try a smaller document.";
        if(e instanceof SSLException)return "Secure connection failed. Check the printer’s certificate and IP address.";
        if(e instanceof InterruptedIOException && Thread.currentThread().isInterrupted())return "Stopped.";
        if(e instanceof java.net.SocketException || e instanceof java.net.SocketTimeoutException)
            return "Printer "+Link.shortError(e)+". Check Wi-Fi, address and port.";
        String msg=e.getMessage();
        return msg==null||msg.trim().isEmpty()?"Unable to complete this operation. Check your document and printer.":msg;
    }
}
