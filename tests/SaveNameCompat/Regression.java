package dev.local.savenamecompat;
import java.lang.reflect.*;

// 仅模拟已核对的宿主截断/回调契约，反射和恢复算法来自生产源码。
public class Regression {
    public static class Counter {
        int max=50;
        public void setMaxCount(int v){max=v;}
        public int getMaxCount(){return max;}
    }
    public static class Picker {
        public final Counter b=new Counter();
        public final byte g;
        public Object j;
        String text="";
        Picker(int n){g=(byte)n;}
        void input(String value) throws Exception {
            boolean pass=fix!=null && (boolean)allows.invoke(fix,this,value,1);
            if(!pass && value.length()>g) return;
            text=b.max>0 && value.length()>b.max ? value.substring(0,b.max) : value;
        }
        void open(String raw,String suffix) throws Exception {
            if(fix!=null) enable.invoke(fix,this);
            String base=raw.substring(0,raw.length()-suffix.length());
            input(base.substring(0,Math.min(g,base.length())));
            if(fix!=null){String full=(String)restore.invoke(fix,this,raw,suffix,text);if(full!=null)input(full);}
        }
    }
    static Object fix;static Method enable,allows,restore;
    static int n;
    static void eq(Object a,Object b){if(!java.util.Objects.equals(a,b))throw new AssertionError("expected="+a+" actual="+b);n++;}
    public static void main(String[] args)throws Exception{
        if(args[0].equals("on")){
            Class<?> c=Class.forName("dev.local.savenamecompat.PickerFix");
            fix=c.getDeclaredConstructor(Class.class,Class.class,Class.class).newInstance(Picker.class,Counter.class,Object.class);
            enable=c.getDeclaredMethod("enable",Object.class);
            allows=c.getDeclaredMethod("forward",Object.class,CharSequence.class,int.class);
            restore=c.getDeclaredMethod("restore",Object.class,String.class,String.class,String.class);
        }
        String ix="InstallerX-Revived-backup-20261227-174709.installerx-backup";
        Picker p=new Picker(50);p.open(ix+".json",".json");eq(ix,p.text);
        for(String s:new String[]{"","a","x".repeat(49),"x".repeat(50),"x".repeat(51),"x".repeat(127),"x".repeat(128),"x".repeat(240),"文件".repeat(35),"x".repeat(49)+"😀.backup","a.b.".repeat(40)+"c"}){
            for(int old:new int[]{50,127}){
                p=new Picker(old);p.open(s+".json",".json");eq(s,p.text);
                p.input(s+"z");eq(s+"z",p.text);p.input("ok");eq("ok",p.text);
                p.open(s,"");eq(s,p.text);
            }
        }
        p=new Picker(50);enable.invoke(fix,p);enable.invoke(fix,p);eq(0,p.b.max);
        eq(null,restore.invoke(fix,p,ix+".json",".json","edited"));
        eq(null,restore.invoke(fix,p,"short.txt",".txt","short"));
        eq(ix,restore.invoke(fix,p,"  "+ix+".JSON\n",".json",ix.substring(0,50)));
        eq(ix,restore.invoke(fix,p,ix+".abc",".json",ix.substring(0,50)));
        eq(false,allows.invoke(fix,p,ix,0));eq(false,allows.invoke(fix,p,"short",1));
        eq(false,allows.invoke(fix,new Picker(50),ix,1));
        Picker other=new Picker(32);enable.invoke(fix,other);eq(50,other.b.max);
        p=new Picker(50);p.b.max=40;enable.invoke(fix,p);eq(40,p.b.max);
        eq(null,restore.invoke(fix,p,ix+".json",".json",ix.substring(0,50)));
        String date="InstallerX-Revived-backup-20261230-023130.installerx-backup";
        eq(59,date.length());eq(true,date.substring(0,50).endsWith(".installe"));
        Picker fresh=new Picker(50); fresh.open(date+".json",".json");eq(date,fresh.text);
        eq(null,restore.invoke(fix,fresh,date+".json",".json","z".repeat(50)));
        eq(null,restore.invoke(fix,fresh,date+".json","json",date.substring(0,50)));
        eq(null,restore.invoke(fix,fresh,date+".json",".json",date.substring(0,49)));
        Object listener=new Object(); fresh.j=listener;
        eq(listener,PickerFix.class.getDeclaredMethod("watcher",Object.class).invoke(fix,fresh));
        eq(false,allows.invoke(fix,fresh,date,-1));
        System.out.println("PASS checks="+n+" prefill, edit, suffix, Unicode, foreign limits");
    }
}
