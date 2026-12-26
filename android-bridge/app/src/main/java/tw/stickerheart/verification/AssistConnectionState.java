package tw.stickerheart.verification;

/** Exact component and a live Android binding are required; never writes system settings. */
enum AssistConnectionState {
    READY("已啟用"),
    CONNECTING("已核准，等待 Android 連線"),
    DISABLED("未啟用"),
    UNKNOWN("系統狀態待確認");
    final String message;
    AssistConnectionState(String message){this.message=message;}
    static boolean contains(String list,String pkg,String cls){
        if(list==null)return false;
        for(String entry:list.split(":")){
            int slash=entry.indexOf('/');
            if(slash<=0 || !pkg.equals(entry.substring(0,slash)))continue;
            String name=entry.substring(slash+1);
            if(name.startsWith("."))name=pkg+name;
            if(cls.equals(name))return true;
        }
        return false;
    }
    static AssistConnectionState resolve(String pkg,String cls,String list,boolean managerMatch,boolean connected){
        // A readable system list is authoritative for revocation. Manager alone is
        // a fallback only when the list is unavailable; connection alone never grants access.
        boolean approved=list!=null?contains(list,pkg,cls):managerMatch;
        if(!approved)return list==null||managerMatch?UNKNOWN:DISABLED;
        return connected?READY:CONNECTING;
    }
}
