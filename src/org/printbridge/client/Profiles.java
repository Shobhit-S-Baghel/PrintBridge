// SPDX-License-Identifier: GPL-2.0-or-later
package org.printbridge.client;
import android.content.*;
import org.json.*;
import java.util.*;

/** Local device preferences. Never part of the source archive. */
final class Profiles {
    private final SharedPreferences store;
    Profiles(Context c){store=c.getSharedPreferences("printers",Context.MODE_PRIVATE);}
    List<Printer> list(){
        ArrayList<Printer> result=new ArrayList<>();
        try{
            JSONArray data=new JSONArray(store.getString("saved","[]"));
            for(int i=0;i<data.length();i++)try{
                JSONObject p=data.getJSONObject(i);
                Link l=new Link(p.getString("host"),p.getInt("mode"),p.getInt("port"),p.getString("queue"),p.getString("path"));
                result.add(new Printer(p.getString("id"),p.getString("name"),l,Format.valueOf(p.getString("language")),p.getBoolean("letter"),p.getBoolean("color")));
            }catch(JSONException|IllegalArgumentException ignored){}
        }catch(JSONException ignored){}
        return result;
    }
    Printer get(String id){for(Printer p:list())if(p.id.equals(id))return p;return null;}
    Printer active(){return get(store.getString("active",""));}
    void activate(Printer p){store.edit().putString("active",p.id).apply();}
    void save(Printer p){List<Printer> all=list();all.removeIf(q->q.id.equals(p.id));all.add(0,p);write(all,p.id);}
    void delete(Printer p){
        List<Printer> all=list();all.removeIf(q->q.id.equals(p.id));
        String selected=store.getString("active","");
        write(all,p.id.equals(selected)?(all.isEmpty()?"":all.get(0).id):selected);
    }
    private void write(List<Printer> printers,String active){
        JSONArray data=new JSONArray();
        try{for(Printer p:printers){
            Link l=p.link;
            data.put(new JSONObject().put("id",p.id).put("name",p.name).put("mode",l.mode).put("host",l.host)
                    .put("port",l.port).put("queue",l.queue).put("path",l.path).put("letter",p.letter)
                    .put("color",p.color).put("language",p.format.name()));
        }}catch(JSONException e){throw new IllegalArgumentException("Could not save this printer.",e);}
        store.edit().putString("saved",data.toString()).putString("active",active).apply();
    }
}
