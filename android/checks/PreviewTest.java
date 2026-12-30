package cool.ibukifuuko.nagisafetch;
import java.util.*;
public class PreviewTest {
 public static void main(String[] args){
  Readings r=new Readings();
  assert r.sample(100,50).startsWith("采样");assert r.sample(200,200).startsWith("150.0%");
  assert r.sample(300,200).startsWith("0.0%");assert r.sample(300,201).startsWith("采样");
  assert r.sample(299,205).startsWith("采样");assert r.sample(400,0).startsWith("采样");
  Map<String,Integer> m=new LinkedHashMap<>();m.put("LTE",Integer.MAX_VALUE);m.put("NR",0);
  assert Readings.signal(0,m).equals(Live.NA);assert !Readings.signal(2,m).contains("LTE");
  m.put("LTE",-99);m.put("NR",-105);assert Readings.signal(4,m).equals("系统 4/4\nLTE -99 dBm\nNR -105 dBm");
  assert Readings.signal(5,m).equals(Live.NA);
  String u="content://documents/1"; Map<String,Object> p=new HashMap<>();p.put("portrait",u);p.put("atelier.x.wall","content://other/2");
  assert Portraits.library(p).equals(Collections.singleton(u));p.put(Portraits.LIB,Portraits.library(p));p.remove("portrait");
  assert IdentityStyle.referenced(p,u);p.put(Portraits.LIB,Collections.emptySet());assert !IdentityStyle.referenced(p,u);
  assert Portraits.builtin(Portraits.SCARF)&&Portraits.builtin(Portraits.TIDE)&&!Portraits.local(Portraits.TIDE)&&!Portraits.builtin(Portraits.TIDE+"/1");
  assert !Portraits.writable(true,false,false)&&!Portraits.writable(false,true,true)&&Portraits.writable(false,false,true);
  System.out.println("PREVIEW_OK");
 }
}
