package cool.ibukifuuko.nagisafetch;

import android.os.*;

/** Shizuku instantiates this Binder; not an exported Android service. No path or command input. */
public final class ProbeService extends Binder {
    static final String ID="cool.ibukifuuko.nagisafetch.IProbe";
    static final int SNAPSHOT=IBinder.FIRST_CALL_TRANSACTION;
    public ProbeService(){attachInterface(null,ID);}
    @Override protected boolean onTransact(int code,Parcel in,Parcel out,int flags)throws RemoteException {
        if(code==16777115){System.exit(0);return true;} // Shizuku destroy transaction
        if(code!=SNAPSHOT)return super.onTransact(code,in,out,flags);
        in.enforceInterface(ID);
        if(out==null || in.dataAvail()!=0)return false;
        String s=LocalProbe.read();
        String mode=BootReader.node();
        if("1".equals(mode)||"0".equals(mode))s+="enforce="+mode+"\n";
        out.writeNoException();out.writeString(s);return true;
    }
    static String sample(IBinder binder)throws RemoteException {
        Parcel data=Parcel.obtain(),reply=Parcel.obtain();
        try {
            data.writeInterfaceToken(ID);
            if(!binder.transact(SNAPSHOT,data,reply,0))throw new RemoteException("No sampler");
            reply.readException();return reply.readString();
        }finally{data.recycle();reply.recycle();}
    }
}
