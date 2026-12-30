package cool.ibukifuuko.nagisafetch;

import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.widget.Toast;
import java.io.*;
import java.util.function.Consumer;

/** One temporary SAF grant per operation. No document IDs or filenames become theme keys. */
final class ThemeDocuments {
    private static final int OPEN=761,CREATE=762;
    private final Activity a;
    private final Consumer<ThemeFile> preview;
    private int pending;
    private boolean busy;
    ThemeDocuments(Activity a,Consumer<ThemeFile> preview){this.a=a;this.preview=preview;}
    void save(Bundle state){state.putInt("atelier.document",pending);}
    void restore(Bundle state){pending=state.getInt("atelier.document");}
    private void toast(String text){Toast.makeText(a,text,Toast.LENGTH_SHORT).show();}
    void choose(boolean export){
        if(busy||pending!=0){toast("请等待文件操作完成");return;}
        Intent it=new Intent(export?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_LOCAL_ONLY,true)
            .setType(export?"application/octet-stream":"*/*");
        if(export)it.putExtra(Intent.EXTRA_TITLE,"NagisaFetch.nftheme");
        pending=export?CREATE:OPEN;
        try{a.startActivityForResult(it,pending);}catch(RuntimeException e){pending=0;toast("无法打开系统文档选择器");}
    }
    boolean picked(int request,int result,Intent data,ThemeWorkshop.Draft draft){
        if(request!=OPEN&&request!=CREATE)return false;
        if(request!=pending)return true;
        pending=0;
        if(result!=Activity.RESULT_OK||data==null)return true;
        boolean export=request==CREATE;
        if(export&&draft==null)return true;
        Uri uri=data.getData();int grant=export?Intent.FLAG_GRANT_WRITE_URI_PERMISSION:Intent.FLAG_GRANT_READ_URI_PERMISSION;
        if(uri==null||!"content".equals(uri.getScheme())||uri.getAuthority()==null||uri.toString().length()>4096||
            uri.getFragment()!=null||uri.getQuery()!=null||(data.getFlags()&grant)==0){toast("请通过系统选择本地文档");return true;}
        byte[] bytes=export?ThemeFile.encode(draft.style,draft.pane,draft.strength):null;
        busy=true;
        new Thread(()->{
            try{
                if(!DocumentsContract.isDocumentUri(a,uri))throw new IOException();
                ContentResolver resolver=a.getContentResolver();
                ThemeFile file;
                if(export){
                    try(OutputStream out=resolver.openOutputStream(uri,"wt")){out.write(bytes);}
                    file=null;
                }else{
                    try(InputStream in=resolver.openInputStream(uri)){file=ThemeFile.read(in);}
                }
                finish(file,export?"已导出样式，不含图片和名称":null);
            }catch(IOException|RuntimeException e){finish(null,export?"导出失败，请检查文件写入权限":"无法导入，请选择有效的 .nftheme v1 文件（最多 4 KiB）");}
        },"theme-document").start();
        return true;
    }
    private void finish(ThemeFile file,String message){
        a.runOnUiThread(()->{
            busy=false;
            if(a.isDestroyed()||a.isFinishing())return;
            if(file!=null)preview.accept(file);else toast(message);
        });
    }
}
