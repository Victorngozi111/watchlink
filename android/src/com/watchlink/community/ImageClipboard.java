package com.watchlink.community;
import android.content.*;
import android.database.*;
import android.net.Uri;
import android.graphics.*;
import android.os.ParcelFileDescriptor;
import android.util.Base64;
import java.io.*;
import java.util.UUID;

public class ImageClipboard extends ContentProvider {
  static final int MAX=6*1024*1024;
  static final String AUTH="com.watchlink.community.images";
  static Uri source(ClipData c){
    if(c==null||c.getItemCount()==0||!c.getDescription().hasMimeType("image/*"))return null;
    Uri uri=c.getItemAt(0).getUri();
    return uri!=null&&"content".equals(uri.getScheme())?uri:null;
  }
  static void check(BitmapFactory.Options o)throws IOException{
    if(o.outWidth<=0||o.outHeight<=0||(long)o.outWidth*o.outHeight>12000000)throw new IOException("Image too large");
  }
  static String encode(Context c,Uri u)throws IOException{
    BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
    try(InputStream in=c.getContentResolver().openInputStream(u)){BitmapFactory.decodeStream(in,null,o);}
    check(o);
    try(InputStream in=c.getContentResolver().openInputStream(u)){
      Bitmap b=BitmapFactory.decodeStream(in);
      if(b==null)throw new IOException("Image unavailable");
      ByteArrayOutputStream out=new ByteArrayOutputStream();
      try{if(!b.compress(Bitmap.CompressFormat.PNG,100,out)||out.size()>MAX)throw new IOException("Image too large");}
      finally{b.recycle();}
      return Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP);
    }
  }
  static Uri store(Context c,String png)throws IOException{
    if(png.length()>MAX*4/3)throw new IOException();
    byte[] raw=Base64.decode(png,Base64.NO_WRAP);
    BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
    BitmapFactory.decodeByteArray(raw,0,raw.length,o);check(o);
    if(!"image/png".equals(o.outMimeType))throw new IOException();
    File f=new File(c.getCacheDir(),UUID.randomUUID()+".png");
    try(FileOutputStream out=new FileOutputStream(f)){out.write(raw);}
    new android.os.Handler(c.getMainLooper()).postDelayed(()->f.delete(),300000);
    return Uri.parse("content://"+AUTH+"/"+f.getName());
  }
  private File resolve(Uri u){
    String n=u.getLastPathSegment();
    if(n==null||!n.matches("[a-f0-9-]{36}\\.png")||!AUTH.equals(u.getAuthority()))return null;
    File f=new File(getContext().getCacheDir(),n);
    return f.isFile()&&System.currentTimeMillis()-f.lastModified()<300000?f:null;
  }
  public boolean onCreate(){
    File[] files=getContext().getCacheDir().listFiles();
    if(files!=null)for(File f:files)if(f.getName().matches("[a-f0-9-]{36}\\.png")&&System.currentTimeMillis()-f.lastModified()>=300000)f.delete();
    return true;
  }
  public String getType(Uri u){return "image/png";}
  public ParcelFileDescriptor openFile(Uri u,String mode)throws FileNotFoundException{
    File f=resolve(u);if(f==null||!"r".equals(mode))throw new FileNotFoundException();
    return ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY);
  }
  public Cursor query(Uri u,String[] p,String s,String[] args,String sort){
    File f=resolve(u);if(f==null)return null;
    MatrixCursor c=new MatrixCursor(p==null?new String[]{"_display_name","_size"}:p);
    MatrixCursor.RowBuilder r=c.newRow();
    for(String key:c.getColumnNames())r.add("_size".equals(key)?(Object)f.length():"_display_name".equals(key)?"WatchLink.png":null);
    return c;
  }
  public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
  public int update(Uri u,ContentValues v,String s,String[] a){return 0;}
  public int delete(Uri u,String s,String[] a){return 0;}
}
