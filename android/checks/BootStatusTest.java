package cool.ibukifuuko.nagisafetch;

/** Pure JVM fixtures only: no properties, filesystem probes, Binder or permission requests. */
public final class BootStatusTest {
    private static int checks;
    private static void eq(String expected,String actual){
        if(!expected.equals(actual))throw new AssertionError(expected+" != "+actual);
        checks++;
    }
    public static void main(String[] args){
        eq("已锁定",BootStatus.bootloader("1\n",null));
        eq("已解锁",BootStatus.bootloader("0",""));
        eq("已锁定",BootStatus.bootloader(null,"locked"));
        eq("已解锁",BootStatus.bootloader(" "," unlocked\n"));
        eq("已锁定",BootStatus.bootloader("1","locked"));
        eq("已解锁",BootStatus.bootloader("0","unlocked"));
        eq("未知（信息冲突）",BootStatus.bootloader("1","unlocked"));
        eq("未知（信息冲突）",BootStatus.bootloader("0","locked"));
        for(String bad:new String[]{null,""," ","true","01","2","denied","1\n0","green","unlocked?"}){
            eq("未知",BootStatus.bootloader(bad,bad));
            eq("未知",BootStatus.policy(bad));
        }
        for(String color:new String[]{"green","yellow","orange","red"}){
            BootStatus status=new BootStatus(null,null,color+"\n",null,null);
            eq(color,status.verified);eq("未知",status.loader);
        }
        for(String invalid:new String[]{null,"","locked","blue","orange error","red\ngreen"})eq("未知",BootStatus.verifiedBoot(invalid));
        for(String mode:new String[]{"Enforcing","Permissive","Disabled"})eq(mode,BootStatus.policy(mode+"\n"));
        eq("未知",BootStatus.policy("not Enforcing"));
        BootStatus missing=new BootStatus(null,null,null,null,null);
        eq("未知",missing.loader);eq("未知",missing.verified);eq("未知",missing.selinux);eq("未知",missing.su);
        BootStatus visible=new BootStatus("1",null,"orange","Permissive",true);
        eq("已锁定",visible.loader);eq("可见且可执行",visible.su);eq("未连接",BootStatus.rootSession(0));
        eq("未见可执行文件",new BootStatus("0",null,"green","Enforcing",false).su);
        eq("已连接",BootStatus.rootSession(2));eq("未连接",BootStatus.rootSession(1));eq("未连接",BootStatus.rootSession(-1));
        eq("已连接 · 已授权",BootStatus.shizuku(true,true));
        eq("已连接 · 未授权",BootStatus.shizuku(true,false));
        eq("已连接 · 授权未知",BootStatus.shizuku(true,null));
        eq("未连接 · 授权未知",BootStatus.shizuku(false,true));
        eq("未连接 · 授权未知",BootStatus.shizuku(false,null));
        eq("连接未知 · 授权未知",BootStatus.shizuku(null,null));
        System.out.println("BootStatus: "+checks+" checks passed");
    }
}
