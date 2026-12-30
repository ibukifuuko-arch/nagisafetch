package cool.ibukifuuko.nagisafetch;

/** Independent observations, not a verdict about the device or its owner. */
final class BootStatus {
    static final String UNKNOWN="未知";
    final String loader,verified,selinux,su;

    BootStatus(String flash,String vbmeta,String boot,String enforce,Boolean executable){
        loader=bootloader(flash,vbmeta);
        verified=verifiedBoot(boot);
        selinux=policy(enforce);
        su=executable==null?UNKNOWN:executable?"可见且可执行":"未见可执行文件";
    }
    private static String clean(String raw){return raw==null?"":raw.trim();}
    static String bootloader(String flash,String vbmeta){
        String f=clean(flash),v=clean(vbmeta);
        boolean locked="1".equals(f)||"locked".equals(v);
        boolean unlocked="0".equals(f)||"unlocked".equals(v);
        if(locked&&unlocked)return "未知（信息冲突）";
        return locked?"已锁定":unlocked?"已解锁":UNKNOWN;
    }
    static String verifiedBoot(String raw){
        String value=clean(raw);
        switch(value){
            case "green":case "yellow":case "orange":case "red":return value;
            default:return UNKNOWN;
        }
    }
    static String enforce(String raw){
        switch(clean(raw)){
            case "1":return "Enforcing";
            case "0":return "Permissive";
            default:return UNKNOWN;
        }
    }
    static String fromFrame(String text){
        for(String row:text.split("\n"))if(row.startsWith("enforce="))return enforce(row.substring(8));
        return UNKNOWN;
    }
    static String resolve(String local,String enhanced){
        String value=policy(local);
        return UNKNOWN.equals(value)?policy(enhanced):value;
    }
    static String policy(String raw){
        String value=clean(raw);
        switch(value){
            case "Enforcing":case "Permissive":case "Disabled":return value;
            default:return UNKNOWN;
        }
    }
    static String rootSession(int effective){return effective==2?"已连接":"未连接";}
    static String shizuku(Boolean binder,Boolean granted){
        if(binder==null)return "连接未知 · 授权未知";
        if(!binder)return "未连接 · 授权未知";
        return "已连接 · "+(granted==null?"授权未知":granted?"已授权":"未授权");
    }
}
